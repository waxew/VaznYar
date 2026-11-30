package ir.vaznyar.app

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

@Entity internal data class ProfileRow(@PrimaryKey val id: Int = 1, val json: String)
@Entity internal data class TargetRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val date: String, val json: String)
@Entity internal data class FoodRow(@PrimaryKey val id: String, val json: String)
@Entity internal data class WeightRow(@PrimaryKey val date: String, val kg: Double)

@Entity(indices = [Index("date"), Index(value = ["slotId"], unique = true)])
internal data class MealRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String, val label: String, val name: String, val amount: Double, val unit: String,
    val foodId: String?, val kcal: Double, val protein: Double?, val carbs: Double?, val fat: Double?,
    val source: String, val slotId: Long?
)

@Entity(indices = [Index(value = ["date", "position"], unique = true)])
internal data class SlotRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String, val position: Int, val label: String,
    val tag: String, val foodId: String?, val grams: Double?, val reason: String?
)

@Dao internal interface JournalDao {
    @Query("SELECT * FROM ProfileRow WHERE id = 1") suspend fun profile(): ProfileRow?
    @Query("SELECT * FROM FoodRow ORDER BY json") suspend fun foods(): List<FoodRow>
    @Query("SELECT * FROM WeightRow ORDER BY date") suspend fun weights(): List<WeightRow>
    @Query("SELECT * FROM MealRow ORDER BY date DESC, id DESC") suspend fun meals(): List<MealRow>
    @Query("SELECT * FROM SlotRow ORDER BY date, position") suspend fun slots(): List<SlotRow>
    @Upsert suspend fun save(row: ProfileRow)
    @Insert suspend fun insert(row: TargetRow)
    @Upsert suspend fun save(row: FoodRow)
    @Upsert suspend fun save(row: WeightRow)
    @Upsert suspend fun save(row: MealRow)
    @Upsert suspend fun save(row: SlotRow)
    @Query("DELETE FROM WeightRow WHERE date = :date") suspend fun deleteWeight(date: String)
    @Query("DELETE FROM MealRow WHERE id = :id") suspend fun deleteMeal(id: Long)
    @Query("DELETE FROM SlotRow WHERE id = :id") suspend fun deleteSlot(id: Long)
}

@Database(entities = [ProfileRow::class, TargetRow::class, FoodRow::class, WeightRow::class, MealRow::class, SlotRow::class],
    version = 1, exportSchema = false)
internal abstract class JournalDatabase : RoomDatabase() {
    abstract fun journal(): JournalDao
}

internal data class JournalState(
    val profile: Profile? = null, val foods: List<Food> = emptyList(), val weights: List<Weight> = emptyList(),
    val meals: List<Meal> = emptyList(), val slots: List<Slot> = emptyList()
) {
    val latestWeight: Double? get() = weights.lastOrNull()?.kg ?: profile?.initialWeight
}

internal class Journal(private val context: Context, private val db: JournalDatabase) {
    private val dao = db.journal()
    private val mutableState = MutableStateFlow(JournalState())
    val state = mutableState.asStateFlow()
    private val lock = kotlinx.coroutines.sync.Mutex()
    private val catalog by lazy {
        val text = context.assets.open("foods.json").bufferedReader().use { it.readText() }
        JSONArray(text).objects().map(::decodeFood)
    }

    suspend fun load() = execute {}
    suspend fun saveProfile(profile: Profile, today: LocalDate) = execute { current ->
        val json = encodeProfile(profile).toString()
        dao.save(ProfileRow(json = json))
        if (profile.calorie != null &&
            (current.profile?.calorie != profile.calorie || current.profile.targetMethod != profile.targetMethod)) {
            dao.insert(TargetRow(date = today.toString(), json = json))
        }
        for (slot in current.slots) {
            if (slot.date < today || slot.mealId != null) continue
            val food = current.foods.firstOrNull { it.id == slot.foodId } ?: continue
            if ("other" in profile.allergies || !food.compositionKnown || food.allergens.any(profile.allergies::contains)) {
                dao.save(slot.row(null, null, "با حساسیت ثبت‌شده سازگار نیست."))
            }
        }
    }

    suspend fun saveMeal(meal: Meal, customFood: Food?) = execute { current ->
        if (meal.slotId != null && meal.id == 0L && current.meals.any { it.slotId == meal.slotId }) {
            error("این وعده قبلاً ثبت شده است.")
        }
        if (customFood != null) dao.save(FoodRow(customFood.id, encodeFood(customFood).toString()))
        val n = meal.nutrition.rounded()
        dao.save(MealRow(meal.id, meal.date.toString(), meal.label, meal.name, meal.amount, meal.unit,
            meal.foodId, n.kcal, n.protein, n.carbs, n.fat, meal.source, meal.slotId))
    }
    suspend fun deleteMeal(id: Long) = execute { dao.deleteMeal(id) }
    suspend fun saveWeight(date: LocalDate, kg: Double) = execute { dao.save(WeightRow(date.toString(), kg)) }
    suspend fun deleteWeight(date: LocalDate) = execute { dao.deleteWeight(date.toString()) }

    suspend fun generate(week: LocalDate, today: LocalDate) = execute { current ->
        val profile = current.profile ?: error("ابتدا پروفایل را ذخیره کنید.")
        val calorie = profile.calorie ?: error("ابتدا هدف کالری روزانه را تعیین کنید.")
        check(!profile.manualOnly && profile.age >= 19) { "برای این پروفایل ساخت برنامهٔ خودکار فعال نیست." }
        check(week.plusDays(6) >= today) { "این هفته به پایان رسیده است." }
        val kinds = mealKinds(profile.meals)
        val pools = kinds.map { it.second }.distinct().associateWith { tag ->
            choices(current.foods, profile, tag, planMacro(calorie * calorieShare(tag, kinds)))
        }
        val currentWeek = current.slots.filter { it.date >= week && it.date <= week.plusDays(6) }
        val usage = mutableMapOf<String, Int>()
        currentWeek.filter { it.date < today || it.mealId != null }.forEach { slot ->
            slot.foodId?.let { usage[it] = (usage[it] ?: 0) + 1 }
        }
        val existing = currentWeek.associateBy { it.date to it.position }
        for (slot in currentWeek) {
            if (slot.date >= today && slot.mealId == null && slot.position >= kinds.size) dao.deleteSlot(slot.id)
        }
        for (offset in 0L..6L) {
            val date = week.plusDays(offset)
            if (date < today) continue
            val sameDay = mutableSetOf<String>()
            currentWeek.filter { it.date == date && it.mealId != null }.mapNotNullTo(sameDay) { it.foodId }
            kinds.forEachIndexed { position, (label, tag) ->
                val old = existing[date to position]
                if (old?.mealId != null) return@forEachIndexed
                val pool = pools.getValue(tag)
                val alternatives = pool.filter { it.food.id != old?.foodId }
                val available = alternatives.ifEmpty { pool }
                val picked = available.minByOrNull {
                    it.score + (usage[it.food.id] ?: 0) * .75 + if (it.food.id in sameDay) 3.0 else 0.0
                }
                if (picked != null) {
                    usage[picked.food.id] = (usage[picked.food.id] ?: 0) + 1
                    sameDay += picked.food.id
                }
                val reason = if (picked == null) "غذای سازگار با تنظیمات و مقدار این وعده پیدا نشد." else null
                dao.save(SlotRow(old?.id ?: 0, date.toString(), position, label, tag, picked?.food?.id, picked?.grams, reason))
            }
        }
    }

    suspend fun replace(slotId: Long, choice: Choice, today: LocalDate) = execute { current ->
        val slot = current.slots.firstOrNull { it.id == slotId } ?: error("وعده پیدا نشد.")
        val profile = current.profile ?: error("پروفایل پیدا نشد.")
        check(!profile.manualOnly && profile.age >= 19) { "تعویض خودکار برای این پروفایل فعال نیست." }
        check(slot.date >= today && slot.mealId == null) { "این وعده دیگر قابل تعویض نیست." }
        check(choice.food.compositionKnown && "other" !in profile.allergies &&
            choice.food.allergens.none(profile.allergies::contains)) { "این گزینه با تنظیمات فعلی سازگار نیست." }
        dao.save(slot.row(choice.food.id, choice.grams, null))
    }

    private suspend fun execute(operation: suspend (JournalState) -> Unit) = withContext(Dispatchers.IO) {
        lock.lock()
        try {
            db.withTransaction { operation(mutableState.value) }
            val profile = dao.profile()?.let { decodeProfile(JSONObject(it.json)) }
            val meals = dao.meals().map { row ->
                Meal(row.id, LocalDate.parse(row.date), row.label, row.name, row.amount, row.unit, row.foodId,
                    Nutrition(row.kcal, row.protein, row.carbs, row.fat), row.source, row.slotId)
            }
            val bySlot = meals.filter { it.slotId != null }.associateBy { it.slotId }
            mutableState.value = JournalState(profile,
                dao.foods().map { decodeFood(JSONObject(it.json)) } + catalog,
                dao.weights().map { Weight(LocalDate.parse(it.date), it.kg) }, meals,
                dao.slots().map { Slot(it.id, LocalDate.parse(it.date), it.position, it.label, it.tag,
                    it.foodId, it.grams, it.reason, bySlot[it.id]?.id) })
        } finally {
            lock.unlock()
        }
    }

    private fun Slot.row(foodId: String?, grams: Double?, reason: String?) =
        SlotRow(id, date.toString(), position, label, tag, foodId, grams, reason)
}

private fun encodeProfile(p: Profile) = JSONObject().apply {
    put("age", p.age); put("height", p.height); put("weight", p.initialWeight); put("sex", p.sex)
    put("activity", p.activity); put("goal", p.goal); put("goalWeight", p.goalWeight); put("meals", p.meals)
    put("allergies", JSONArray(p.allergies.toList())); put("dislikes", p.dislikes); put("manualOnly", p.manualOnly)
    put("calorie", p.calorie ?: JSONObject.NULL); put("method", p.targetMethod)
}

private fun decodeProfile(j: JSONObject) = Profile(
    j.getInt("age"), j.getDouble("height"), j.getDouble("weight"), j.getInt("sex"),
    j.getInt("activity"), j.getInt("goal"), j.getDouble("goalWeight"), j.getInt("meals"),
    j.getJSONArray("allergies").strings().toSet(), j.getString("dislikes"),
    j.optBoolean("manualOnly"), j.optInt("calorie").takeIf { !j.isNull("calorie") }, j.getString("method")
)

private fun encodeFood(food: Food) = JSONObject().apply {
    put("id", food.id); put("name", food.name); put("aliases", JSONArray(food.aliases))
    put("nutrition", JSONArray(listOf(food.nutrition.kcal, food.nutrition.protein, food.nutrition.carbs, food.nutrition.fat)))
    put("units", JSONObject(food.units)); put("allergens", JSONArray(food.allergens.toList()))
    put("known", food.compositionKnown); put("tags", JSONArray(food.tags.toList()))
    put("ingredients", food.ingredients); put("source", food.source); put("derived", food.derived)
    put("referenceUnit", food.referenceUnit)
}

internal fun decodeFood(j: JSONObject): Food {
    val n = j.getJSONArray("nutrition")
    val units = j.getJSONObject("units")
    fun value(index: Int) = n.optDouble(index).takeIf { it.isFinite() }
    return Food(j.getString("id"), j.getString("name"), j.getJSONArray("aliases").strings(),
        Nutrition(n.getDouble(0), value(1), value(2), value(3)),
        units.keys().asSequence().associateWith(units::getDouble),
        j.getJSONArray("allergens").strings().toSet(), j.getBoolean("known"), j.getJSONArray("tags").strings().toSet(),
        j.getString("ingredients"), j.getString("source"), j.optBoolean("derived"), j.optString("referenceUnit", "گرم"))
}

private fun JSONArray.strings() = (0 until length()).map(::getString)
private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)
