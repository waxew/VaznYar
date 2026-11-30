package ir.vaznyar.app

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class JournalAcceptanceTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val monday = LocalDate.of(2026, 11, 30)
    private val saturday = LocalDate.of(2026, 11, 28)
    private val active = Profile(
        34, 170.0, 73.0, 0, 1, 2, 73.0, 4, setOf("milk"), "سوپ", false, 2000, "manual"
    )

    @Test fun weekCalendarAndEnergy() {
        assertEquals(saturday, weekStart(monday))
        assertEquals("۱۴۰۵/۹/۹", persianDate(monday))
        assertEquals(monday, persianInput("۱۴۰۵/۹/۹"))
        assertNull(persianInput("۱۴۰۵/۱۲/۳۰"))
        assertEquals(LocalDate.of(2027, 3, 21), persianInput("۱۴۰۶/۱/۱"))
        val baseline = maintenance(active, 73.0)!!
        assertEquals(2345.65, baseline, .01)
        assertEquals(CalorieEstimate.Suggested(2346, 2346, false), proposeCalories(active, 73.0))
        assertEquals(20.5, inputNumber("۲۰٫۵")!!, .01)
    }

    @Test fun automaticCalorieAdjustmentsAndBoundaries() {
        val loss = active.copy(goal = 0, goalWeight = 73.0)
        assertEquals(CalorieEstimate.Suggested(2552, 2169, false), proposeCalories(loss, 90.0))
        val highBaseline = loss.copy(sex = 1, activity = 3)
        val highResult = proposeCalories(highBaseline, 110.0) as CalorieEstimate.Suggested
        assertEquals(500, highResult.maintenance - highResult.target)
        assertEquals(CalorieEstimate.Suggested(2188, 2488, false),
            proposeCalories(active.copy(goal = 1, goalWeight = 70.0), 60.0))
        assertEquals(CalorieEstimate.Suggested(2346, 2346, true), proposeCalories(loss, 73.0))
        assertEquals(CalorieEstimate.Unavailable.LOSS_RANGE, proposeCalories(loss.copy(goalWeight = 65.0), 70.0))
        assertEquals(CalorieEstimate.Unavailable.LOSS_RANGE, proposeCalories(loss.copy(goalWeight = 48.0), 90.0))
        assertEquals(CalorieEstimate.Unavailable.GAIN_RANGE, proposeCalories(loss.copy(goal = 1, goalWeight = 90.0), 60.0))
        assertEquals(CalorieEstimate.Unavailable.WEIGHT_RANGE, proposeCalories(loss.copy(goal = 1), 40.0))
        assertEquals(CalorieEstimate.Unavailable.ADJUSTMENT_AGE, proposeCalories(loss.copy(age = 19), 80.0))
        assertEquals(CalorieEstimate.Unavailable.PROFILE, proposeCalories(loss.copy(age = 18), 90.0))
        assertEquals(CalorieEstimate.Unavailable.PROFILE, proposeCalories(loss.copy(manualOnly = true), 90.0))
        val lowBaseline = loss.copy(age = 92, height = 145.0, activity = 0, goalWeight = 50.0)
        val floor = proposeCalories(lowBaseline, 54.0) as CalorieEstimate.Suggested
        assertEquals(1200, floor.target)
    }

    @Test fun expandedFoodBankKeepsSourcesAndAllergies() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, JournalDatabase::class.java).build()
        try {
            val journal = Journal(context, database)
            journal.load()
            val foods = journal.state.value.foods
            assertEquals(181, foods.size)
            assertEquals(103, foods.count { it.source.startsWith("USDA SR Legacy") })
            assertEquals(78, foods.count(Food::derived))
            assertEquals(foods.size, foods.map(Food::id).toSet().size)
            val sangak = foodMatches(foods, "نان سنگک").first()
            assertEquals("recipe-bread-sangak", sangak.id)
            assertEquals(60.0, sangak.units.getValue("وعده"), .01)
            assertTrue("wheat" in sangak.allergens)
            assertTrue("nuts" in foodMatches(foods, "فسنجون").first().allergens)
            assertTrue("shellfish" in foodMatches(foods, "میگوپلو").first().allergens)
            assertTrue("milk" in foodMatches(foods, "ته چین مرغ").first().allergens)
            assertTrue(foods.all { food -> food.source.isNotBlank() && food.nutrition.kcal in 0.0..900.0 &&
                listOf(food.nutrition.protein, food.nutrition.carbs, food.nutrition.fat)
                    .all { it != null && it in 0.0..100.0 } })
            val breakfast = choices(foods, active.copy(allergies = setOf("wheat")), "breakfast", planMacro(400.0))
            assertTrue(breakfast.isNotEmpty() && breakfast.none { "wheat" in it.food.allergens })
        } finally {
            database.close()
        }
    }

    @Test fun localJournalPreservesHistoryAcrossReplacement() = runBlocking {
        val filename = "acceptance-${java.util.UUID.randomUUID()}.db"
        var database = Room.databaseBuilder(context, JournalDatabase::class.java, filename).build()
        try {
            var journal = Journal(context, database)
            journal.load()
            assertTrue(journal.state.value.foods.size >= 80)
            assertTrue(suggestedMatches(journal.state.value.foods, "عدس پلو خانگی").any { it.id == "recipe-adaspolo" })
            assertTrue(suggestedMatches(journal.state.value.foods, "xyzunknown").isEmpty())
            journal.saveProfile(active, monday)
            journal.generate(saturday, saturday)
            val before = journal.state.value
            val slot = before.slots.first { it.date == monday && it.foodId != null }
            val food = before.foods.first { it.id == slot.foodId }
            assertTrue(before.slots.mapNotNull { row -> before.foods.firstOrNull { it.id == row.foodId } }
                .all { it.compositionKnown && "milk" !in it.allergens })
            val oldSlots = before.slots.filter { it.date < monday }
            val base = Meal(date = monday, label = slot.label, name = food.name, amount = 135.0,
                unit = "گرم", foodId = food.id, nutrition = food.nutrition.scaled(1.35), source = food.source, slotId = slot.id)
            journal.saveMeal(base, null)
            val savedFromPlan = journal.state.value.meals.single()
            assertTrue(runCatching { journal.saveMeal(base, null) }.isFailure)
            val manual = Nutrition(320.0, 16.0, null, 7.0)
            val custom = Food("personal-test", "خوراک شخصی آزمایشی", emptyList(), manual,
                emptyMap(), emptySet(), false, emptySet(), "", "ورود دستی", referenceUnit = "وعده")
            journal.saveMeal(Meal(date = monday.minusDays(1), label = "ناهار", name = custom.name, amount = 1.0,
                unit = "وعده", foodId = custom.id, nutrition = manual, source = "ورود دستی"), custom)
            val savedManual = journal.state.value.meals.first { it.foodId == custom.id }
            assertNull(savedManual.nutrition.carbs)

            val replaceable = journal.state.value.slots.first { it.date == monday && it.mealId == null && it.foodId != null }
            val selected = journal.state.value.foods.first { it.id == replaceable.foodId }
            val target = selected.nutrition.scaled(replaceable.grams!! / 100)
            val replacement = choices(journal.state.value.foods, active, replaceable.tag, target)
                .first { it.food.id != selected.id }
            journal.replace(replaceable.id, replacement, monday)
            assertEquals(replacement.food.id, journal.state.value.slots.first { it.id == replaceable.id }.foodId)
            journal.generate(saturday, monday)
            val after = journal.state.value
            assertEquals(listOf(savedFromPlan, savedManual), after.meals)
            assertEquals(slot.copy(mealId = savedFromPlan.id), after.slots.first { it.id == slot.id })
            assertEquals(oldSlots, after.slots.filter { it.date < monday })
            assertTrue(after.slots.any { candidate -> candidate.date >= monday && candidate.mealId == null &&
                before.slots.any { it.id == candidate.id && it.foodId != candidate.foodId } })

            journal.saveWeight(monday.minusDays(1), 73.0)
            journal.saveWeight(monday, 72.4)
            journal.saveWeight(monday, 72.3)
            assertEquals(2, journal.state.value.weights.size)
            assertEquals(72.3, journal.state.value.latestWeight!!, .01)
            assertEquals(2000, journal.state.value.profile?.calorie)
            database.close()

            database = Room.databaseBuilder(context, JournalDatabase::class.java, filename).build()
            journal = Journal(context, database)
            journal.load()
            assertEquals(after.meals, journal.state.value.meals)
            assertEquals(after.slots, journal.state.value.slots)
            assertEquals(72.3, journal.state.value.latestWeight!!, .01)
            assertTrue(journal.state.value.foods.any { it.id == custom.id })
            journal.deleteWeight(monday)
            assertEquals(73.0, journal.state.value.latestWeight!!, .01)
            journal.saveMeal(savedManual.copy(nutrition = manual.copy(kcal = 300.0)), null)
            assertEquals(300.0, journal.state.value.meals.first { it.id == savedManual.id }.nutrition.kcal, .01)
            journal.deleteMeal(savedManual.id)
            assertEquals(listOf(savedFromPlan), journal.state.value.meals)
        } finally {
            database.close()
            context.deleteDatabase(filename)
        }
        Unit
    }

    @Test fun unknownAllergyProducesPartialPlan() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, JournalDatabase::class.java).build()
        try {
            val journal = Journal(context, database)
            journal.load()
            journal.saveProfile(active.copy(allergies = setOf("other")), monday)
            journal.generate(saturday, monday)
            assertTrue(journal.state.value.slots.isNotEmpty())
            assertTrue(journal.state.value.slots.all { it.foodId == null && it.reason?.isNotBlank() == true })
        } finally {
            database.close()
        }
    }
}
