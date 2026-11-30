package ir.vaznyar.app

import android.icu.util.Calendar
import android.icu.util.TimeZone
import android.icu.util.ULocale
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs
import kotlin.math.roundToInt

internal val goalLabels = listOf("کاهش وزن", "افزایش وزن", "تثبیت وزن")
internal val sexLabels = listOf("زن", "مرد")
internal val activityLabels = listOf("کم‌تحرک", "کمی فعال", "فعال", "بسیار فعال")
internal val foodTags = listOf("breakfast", "main", "snack")
internal val weekdayLabels = listOf("شنبه", "یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه")
internal val allergyLabels = linkedMapOf(
    "milk" to "شیر و لبنیات", "egg" to "تخم‌مرغ", "wheat" to "گندم",
    "nuts" to "مغزهای درختی", "peanut" to "بادام‌زمینی", "sesame" to "کنجد",
    "fish" to "ماهی", "soy" to "سویا", "shellfish" to "آبزیان صدف‌دار", "other" to "حساسیت دیگر"
)

internal data class Profile(
    val age: Int, val height: Double, val initialWeight: Double, val sex: Int,
    val activity: Int, val goal: Int, val goalWeight: Double, val meals: Int,
    val allergies: Set<String>, val dislikes: String, val manualOnly: Boolean,
    val calorie: Int?, val targetMethod: String
)

internal data class Nutrition(val kcal: Double, val protein: Double?, val carbs: Double?, val fat: Double?) {
    fun scaled(factor: Double) = Nutrition(kcal * factor, protein?.times(factor), carbs?.times(factor), fat?.times(factor))
    fun rounded() = Nutrition(milli(kcal), protein?.let(::milli), carbs?.let(::milli), fat?.let(::milli))

    private fun milli(value: Double) = kotlin.math.round(value * 1000) / 1000
}

internal data class Food(
    val id: String, val name: String, val aliases: List<String>, val nutrition: Nutrition,
    val units: Map<String, Double>, val allergens: Set<String>, val compositionKnown: Boolean,
    val tags: Set<String>, val ingredients: String, val source: String, val derived: Boolean = false,
    val referenceUnit: String = "گرم"
)

internal data class Meal(
    val id: Long = 0, val date: LocalDate, val label: String, val name: String, val amount: Double,
    val unit: String, val foodId: String?, val nutrition: Nutrition, val source: String, val slotId: Long? = null
)
internal data class Slot(
    val id: Long, val date: LocalDate, val position: Int, val label: String, val tag: String,
    val foodId: String?, val grams: Double?, val reason: String?, val mealId: Long? = null
)
internal data class Weight(val date: LocalDate, val kg: Double)
internal data class Choice(val food: Food, val grams: Double, val score: Double)

internal fun normalize(value: String): String = value.lowercase().replace('ي', 'ی').replace('ك', 'ک')
    .replace('ۀ', 'ه').replace('ة', 'ه').replace('أ', 'ا').replace('إ', 'ا')
    .replace(Regex("[\\u064B-\\u065F\\u0640]"), "").replace(Regex("[\\s\\u200c\\u200d]+"), " ").trim()

internal fun inputNumber(text: String): Double? {
    val converted = buildString {
        text.trim().forEach { char ->
            append(when (char) {
                in '۰'..'۹' -> '0' + (char - '۰')
                in '٠'..'٩' -> '0' + (char - '٠')
                '٫', ',' -> '.'
                else -> char
            })
        }
    }
    return converted.toDoubleOrNull()?.takeIf { it.isFinite() }
}

internal fun displayNumber(value: Double, digits: Int = 1): String {
    val decimal = java.math.BigDecimal.valueOf(value).setScale(digits, java.math.RoundingMode.HALF_UP)
        .stripTrailingZeros().toPlainString()
    return fa(decimal).replace('.', '٫')
}
internal fun plain(value: Double) = java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
internal fun fa(value: String) = value.map { if (it in '0'..'9') '۰' + (it - '0') else it }.joinToString("")

internal fun weekStart(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.SATURDAY))
internal fun persianDate(date: LocalDate, full: Boolean = true): String {
    val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"), ULocale("fa_IR@calendar=persian"))
    calendar.timeInMillis = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    val screenDate = "${calendar.get(Calendar.MONTH) + 1}/${calendar.get(Calendar.DAY_OF_MONTH)}"
    return fa(if (full) "${calendar.get(Calendar.YEAR)}/$screenDate" else screenDate)
}

internal fun persianInput(text: String): LocalDate? {
    val parts = text.split('/')
    if (parts.size != 3) return null
    val values = parts.map { inputNumber(it)?.takeIf { x -> x in 1.0..2000.0 && x % 1 == 0.0 }?.toInt() }
    val year = values[0] ?: return null
    val month = values[1] ?: return null
    val day = values[2] ?: return null
    if (year !in 1300..1600) return null
    val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"), ULocale("fa_IR@calendar=persian"))
    return runCatching {
        calendar.clear()
        calendar.isLenient = false
        calendar.set(year, month - 1, day)
        java.time.Instant.ofEpochMilli(calendar.timeInMillis).atOffset(ZoneOffset.UTC).toLocalDate()
    }.getOrNull()
}

internal fun maintenance(profile: Profile, weight: Double): Double? {
    if (profile.age < 19 || profile.manualOnly) return null
    val coefficients = if (profile.sex == 0) {
        arrayOf(
            doubleArrayOf(584.90, -7.01, 5.72, 11.71),
            doubleArrayOf(575.77, -7.01, 6.60, 12.14),
            doubleArrayOf(710.25, -7.01, 6.54, 12.34),
            doubleArrayOf(511.83, -7.01, 9.07, 12.56)
        )
    } else {
        arrayOf(
            doubleArrayOf(753.07, -10.83, 6.50, 14.10),
            doubleArrayOf(581.47, -10.83, 8.30, 14.94),
            doubleArrayOf(1004.82, -10.83, 6.52, 15.91),
            doubleArrayOf(-517.88, -10.83, 15.61, 19.11)
        )
    }
    val (constant, age, height, kg) = coefficients[profile.activity]
    return constant + age * profile.age + height * profile.height + kg * weight
}

internal const val AUTOMATIC_TARGET = "eer-2023-policy-2"

internal sealed interface CalorieEstimate {
    data class Suggested(val maintenance: Int, val target: Int, val goalReached: Boolean) : CalorieEstimate
    enum class Unavailable : CalorieEstimate { PROFILE, ADJUSTMENT_AGE, WEIGHT_RANGE, LOSS_RANGE, GAIN_RANGE, CALORIE_RANGE }
}

internal fun proposeCalories(profile: Profile, weight: Double): CalorieEstimate {
    val baseline = maintenance(profile, weight) ?: return CalorieEstimate.Unavailable.PROFILE
    val heightMeters = profile.height / 100
    val heightSquared = heightMeters * heightMeters
    val currentBmi = weight / heightSquared
    val targetBmi = profile.goalWeight / heightSquared
    val minimum = if (profile.sex == 0) 1200 else 1500
    if (currentBmi < 16) return CalorieEstimate.Unavailable.WEIGHT_RANGE
    if (baseline !in minimum.toDouble()..6000.0) return CalorieEstimate.Unavailable.CALORIE_RANGE

    val reached = when (profile.goal) {
        0 -> weight <= profile.goalWeight
        1 -> weight >= profile.goalWeight
        else -> false
    }
    val adjustment = if (reached || profile.goal == 2) 0.0 else {
        if (profile.age < 20) return CalorieEstimate.Unavailable.ADJUSTMENT_AGE
        when (profile.goal) {
            0 -> {
                if (currentBmi < 25 || targetBmi < 18.5) return CalorieEstimate.Unavailable.LOSS_RANGE
                -minOf(500.0, baseline * .15)
            }
            else -> {
                if (targetBmi >= 25) return CalorieEstimate.Unavailable.GAIN_RANGE
                300.0
            }
        }
    }
    val target = (baseline + adjustment).roundToInt().coerceAtLeast(minimum)
    if (target > 6000 || (adjustment < 0 && target >= baseline.roundToInt())) {
        return CalorieEstimate.Unavailable.CALORIE_RANGE
    }
    return CalorieEstimate.Suggested(baseline.roundToInt(), target, reached)
}

internal fun mealKinds(count: Int): List<Pair<String, String>> = when (count) {
    2 -> listOf("وعدهٔ اول" to "breakfast", "وعدهٔ دوم" to "main")
    3 -> listOf("صبحانه" to "breakfast", "ناهار" to "main", "شام" to "main")
    4 -> listOf("صبحانه" to "breakfast", "ناهار" to "main", "میان‌وعده" to "snack", "شام" to "main")
    else -> listOf("صبحانه" to "breakfast", "میان‌وعدهٔ اول" to "snack", "ناهار" to "main", "میان‌وعدهٔ دوم" to "snack", "شام" to "main")
}

internal fun calorieShare(tag: String, kinds: List<Pair<String, String>>): Double {
    val scores = mapOf("breakfast" to 0.8, "main" to 1.0, "snack" to 0.35)
    return scores.getValue(tag) / kinds.sumOf { scores.getValue(it.second) }
}

internal fun nutritionDistance(actual: Nutrition, target: Nutrition): Double {
    fun difference(a: Double?, b: Double?): Double = if (a != null && b != null) abs(a - b) / maxOf(5.0, b) else 1.0
    return 2 * difference(actual.kcal, target.kcal) + difference(actual.protein, target.protein) +
        difference(actual.carbs, target.carbs) + difference(actual.fat, target.fat)
}

internal fun planMacro(kcal: Double): Nutrition = Nutrition(kcal, kcal * .20 / 4, kcal * .50 / 4, kcal * .30 / 9)

internal fun choices(foods: List<Food>, profile: Profile, tag: String, target: Nutrition): List<Choice> {
    val disliked = profile.dislikes.split(',', '،', '\n').map(::normalize).filter { it.isNotBlank() }
    return foods.asSequence().filter { food ->
        food.compositionKnown && tag in food.tags && food.nutrition.kcal > 5 &&
            "other" !in profile.allergies && food.allergens.none(profile.allergies::contains)
    }.mapNotNull { food ->
        val rawGrams = target.kcal / food.nutrition.kcal * 100
        val maxGrams = if (tag == "snack") 300 else 650
        if (rawGrams !in 20.0..maxGrams.toDouble()) return@mapNotNull null
        val grams = (rawGrams / 5).roundToInt() * 5.0
        val description = normalize("${food.name} ${food.ingredients}")
        val preference = if (disliked.any(description::contains)) 2.0 else 0.0
        Choice(food, grams, nutritionDistance(food.nutrition.scaled(grams / 100), target) + preference)
    }.sortedWith(compareBy<Choice> { it.score }.thenBy { it.food.id }).toList()
}

internal fun foodMatches(foods: List<Food>, query: String): List<Food> {
    val q = normalize(query)
    if (q.isBlank()) return foods
    val compact = q.replace(" ", "")
    fun rank(food: Food): Int {
        val names = (listOf(food.name) + food.aliases).map(::normalize)
        return when {
            names.any { it == q || it.replace(" ", "") == compact } -> 0
            names.any { it.startsWith(q) } -> 1
            q.length > 1 && names.any { name -> q.split(' ').all(name::contains) } -> 2
            else -> 3
        }
    }
    return foods.map { it to rank(it) }.filter { it.second < 3 }.sortedBy { it.second }.map { it.first }
}

internal fun suggestedMatches(foods: List<Food>, query: String): List<Food> {
    val q = normalize(query)
    if (q.length < 3) return emptyList()
    val exact = foodMatches(foods, q)
    if (exact.isNotEmpty()) return exact.take(8)
    val terms = q.split(' ').filter { it.length >= 3 }
    return foods.mapNotNull { food ->
        val score = (listOf(food.name) + food.aliases).maxOf { name ->
            val tokens = normalize(name).split(' ')
            terms.count { it in tokens }
        }
        if (score == 0) null else food to score
    }.sortedByDescending { it.second }.take(6).map { it.first }
}
