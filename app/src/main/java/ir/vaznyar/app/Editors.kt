package ir.vaznyar.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.UUID
import kotlin.math.abs

private val freeMealLabels = listOf("صبحانه", "ناهار", "شام", "میان‌وعده", "وعدهٔ اول", "وعدهٔ دوم", "میان‌وعدهٔ اول", "میان‌وعدهٔ دوم")

@Composable internal fun ProfileEditor(data: JournalState, busy: Boolean, save: (Profile) -> Unit) {
    val existing = data.profile
    var age by rememberSaveable { mutableStateOf(existing?.age?.toString().orEmpty()) }
    var height by rememberSaveable { mutableStateOf(existing?.height?.let(::plain).orEmpty()) }
    var initialWeight by rememberSaveable { mutableStateOf(existing?.initialWeight?.let(::plain).orEmpty()) }
    var sex by rememberSaveable { mutableIntStateOf(existing?.sex ?: 0) }
    var activity by rememberSaveable { mutableIntStateOf(existing?.activity ?: 0) }
    var goal by rememberSaveable { mutableIntStateOf(existing?.goal ?: 2) }
    var goalWeight by rememberSaveable { mutableStateOf(existing?.goalWeight?.let(::plain).orEmpty()) }
    var meals by rememberSaveable { mutableIntStateOf(existing?.meals ?: 3) }
    var dislikes by rememberSaveable { mutableStateOf(existing?.dislikes.orEmpty()) }
    var allergyText by rememberSaveable { mutableStateOf(existing?.allergies?.joinToString(",").orEmpty()) }
    var manualOnly by rememberSaveable { mutableStateOf(existing?.manualOnly ?: false) }
    var calorie by rememberSaveable { mutableStateOf(existing?.calorie?.toString().orEmpty()) }
    var calculated by rememberSaveable { mutableStateOf<String?>(null) }
    var calculationDetail by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }

    fun fields(): Profile? {
        val ageNumber = inputNumber(age)?.takeIf { it in 18.0..120.0 && it % 1 == 0.0 }?.toInt()
        val heightNumber = inputNumber(height)?.takeIf { it in 80.0..260.0 }
        val startingWeight = inputNumber(initialWeight)?.takeIf { it in 20.0..500.0 }
        val currentWeight = data.weights.lastOrNull()?.kg ?: startingWeight
        val weightGoal = if (goal == 2 && goalWeight.isBlank()) currentWeight else inputNumber(goalWeight)
        error = when {
            ageNumber == null -> "سن را به‌صورت عدد صحیح بین ۱۸ تا ۱۲۰ وارد کنید."
            heightNumber == null -> "قد را بر حسب سانتی‌متر وارد کنید."
            startingWeight == null -> "وزن اولیه را بر حسب کیلوگرم وارد کنید."
            weightGoal == null || weightGoal !in 20.0..500.0 -> "وزن هدف معتبر وارد کنید."
            // An already achieved goal remains valid when a user edits preferences later.
            existing?.goal != goal || abs(existing.goalWeight - weightGoal) > .0001 -> when {
                goal == 0 && currentWeight != null && weightGoal >= currentWeight -> "وزن هدف کاهش باید کمتر از وزن فعلی باشد."
                goal == 1 && currentWeight != null && weightGoal <= currentWeight -> "وزن هدف افزایش باید بیشتر از وزن فعلی باشد."
                else -> ""
            }
            else -> ""
        }
        if (error.isNotEmpty()) return null
        val target = inputNumber(calorie)?.takeIf { it in 1200.0..6000.0 && it % 1 == 0.0 }?.toInt()
        val method = when {
            calculated != null && calculated == calorie -> AUTOMATIC_TARGET
            target != null && target == existing?.calorie -> existing.targetMethod
            else -> "manual"
        }
        return Profile(checkNotNull(ageNumber), checkNotNull(heightNumber), checkNotNull(startingWeight), sex,
            activity, goal, checkNotNull(weightGoal), meals, allergyText.split(',').filter { it.isNotBlank() }.toSet(),
            dislikes, manualOnly, target, method)
    }

    Page {
        Panel {
            PanelHeading("مشخصات فردی", JournalGlyph.PROFILE)
            Field(age, { age = it }, "سن", decimal = false)
            Field(height, { height = it }, "قد (سانتی‌متر)")
            Field(initialWeight, { initialWeight = it }, "وزن اولیه (کیلوگرم)")
            val latest = data.weights.lastOrNull()
            if (latest != null) Detail("وزن اخیر برای محاسبهٔ مجدد · ${displayNumber(latest.kg)} کیلوگرم")
            MenuField("جنس مورد استفاده در محاسبه", sexLabels, sex) { sex = it }
            MenuField("سطح فعالیت", activityLabels, activity) { activity = it }
            CheckLine("فقط ثبت شخصی، از جمله در دوران بارداری یا شیردهی", manualOnly) { manualOnly = it }
            if (manualOnly) Detail("ثبت غذا و وزن در دسترس است. محاسبه و برنامهٔ خودکار برای این حالت فعال نیست.")
        }
        Panel {
            PanelHeading("هدف", JournalGlyph.SCALE, SoftApricot)
            MenuField("نوع هدف", goalLabels, goal) {
                goal = it
                if (calculated != null) calorie = ""
                calculated = null
                calculationDetail = ""
            }
            Field(goalWeight, { goalWeight = it }, "وزن هدف (کیلوگرم)")
            if (goal == 2) Detail("اگر وزن هدف خالی باشد، وزن فعلی ذخیره می‌شود.")
            val savedLabel = when (existing?.targetMethod) {
                "eer-2023", AUTOMATIC_TARGET -> " · آخرین عدد از محاسبه"
                "manual" -> " · آخرین عدد دستی"
                else -> ""
            }
            Field(calorie, { calorie = it; calculated = null; calculationDetail = "" }, "هدف کالری روزانه$savedLabel", decimal = false)
            OutlinedButton(enabled = !busy && !manualOnly, onClick = {
                val profile = fields()
                if (profile != null) {
                    val current = data.weights.lastOrNull()?.kg ?: profile.initialWeight
                    calculationDetail = when (val result = proposeCalories(profile, current)) {
                        is CalorieEstimate.Suggested -> {
                            calorie = result.target.toString()
                            calculated = calorie
                            val base = fa(result.maintenance.toString())
                            val delta = fa(abs(result.target - result.maintenance).toString())
                            when {
                                result.goalReached -> "به وزن هدف رسیده‌اید. برآورد نگهدارنده: $base کیلوکالری."
                                result.target < result.maintenance -> "برآورد نگهدارنده: $base · کاهش: $delta کیلوکالری."
                                result.target > result.maintenance -> "برآورد نگهدارنده: $base · افزایش: $delta کیلوکالری."
                                else -> "برآورد نگهدارنده: $base کیلوکالری."
                            }
                        }
                        CalorieEstimate.Unavailable.ADJUSTMENT_AGE -> "تعدیل خودکار وزن در اپ برای ۲۰ سال به بالا در دسترس است."
                        CalorieEstimate.Unavailable.LOSS_RANGE -> "وزن فعلی یا هدف خارج از دامنهٔ پیشنهاد خودکار کاهش است."
                        CalorieEstimate.Unavailable.GAIN_RANGE -> "وزن هدف خارج از دامنهٔ پیشنهاد خودکار افزایش است."
                        CalorieEstimate.Unavailable.WEIGHT_RANGE -> "برای این بازهٔ وزنی، تعیین هدف با متخصص تغذیه انجام شود."
                        CalorieEstimate.Unavailable.CALORIE_RANGE -> "برآورد خارج از بازهٔ پشتیبانی‌شدهٔ اپ است."
                        CalorieEstimate.Unavailable.PROFILE -> "برای این پروفایل می‌توانید هدف را دستی وارد کنید."
                    }
                }
            }) { Text("محاسبهٔ کالری") }
            if (calculationDetail.isNotBlank()) Detail(calculationDetail)
            Detail("با ذخیرهٔ پروفایل، عدد نمایش‌داده‌شده تأیید می‌شود. برنامهٔ جاری با درخواست شما تعویض می‌شود.")
        }
        Panel {
            PanelHeading("ترجیحات برنامه", JournalGlyph.CALENDAR)
            MenuField("تعداد وعده در روز", (2..5).map { fa(it.toString()) }, meals - 2) { meals = it + 2 }
            Field(dislikes, { dislikes = it }, "غذاها یا موادی که دوست ندارید، با ویرگول", numeric = false)
            Text("حساسیت غذایی", style = MaterialTheme.typography.titleMedium)
            val selected = allergyText.split(',').filter { it.isNotBlank() }.toSet()
            allergyLabels.forEach { (id, label) ->
                CheckLine(label, id in selected) { checked ->
                    allergyText = (if (checked) selected + id else selected - id).joinToString(",")
                }
            }
            Detail("ترکیبات برنامه بر اساس دستور ثبت‌شده بررسی می‌شوند. هنگام خرید یا سفارش، ترکیبات واقعی را بررسی کنید.")
        }
        if (error.isNotEmpty()) ErrorLine(error)
        Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
            val profile = fields()
            if (profile != null) {
                if (calorie.isNotBlank() && profile.calorie == null) error = "هدف کالری را به‌صورت عدد صحیح بین ۱۲۰۰ تا ۶۰۰۰ وارد کنید."
                else save(profile)
            }
        }) { Text("ذخیرهٔ پروفایل") }
        Detail("اطلاعات روی همین گوشی ذخیره می‌شوند. پاک‌کردن داده‌ها یا حذف برنامه، تاریخچه را پاک می‌کند.")
    }
}

@Composable internal fun FoodEditor(
    data: JournalState, request: FoodEditorRequest, today: LocalDate, busy: Boolean,
    onSave: (Meal, Food?) -> Unit, onDelete: (Long) -> Unit
) {
    val old = request.meal
    val planned = request.slot
    val startingFood = data.foods.firstOrNull { it.id == (old?.foodId ?: planned?.foodId) }
    var dayKey by rememberSaveable { mutableStateOf(request.date.toString()) }
    val day = LocalDate.parse(dayKey)
    var label by rememberSaveable { mutableStateOf(old?.label ?: planned?.label ?: "صبحانه") }
    var query by rememberSaveable { mutableStateOf(old?.name ?: startingFood?.name.orEmpty()) }
    var foodId by rememberSaveable { mutableStateOf(startingFood?.id) }
    var amount by rememberSaveable { mutableStateOf((old?.amount ?: planned?.grams)?.let(::plain).orEmpty()) }
    var unit by rememberSaveable { mutableStateOf(old?.unit ?: "گرم") }
    var kcal by rememberSaveable { mutableStateOf(old?.nutrition?.kcal?.let(::plain).orEmpty()) }
    var protein by rememberSaveable { mutableStateOf(old?.nutrition?.protein?.let(::plain).orEmpty()) }
    var carbs by rememberSaveable { mutableStateOf(old?.nutrition?.carbs?.let(::plain).orEmpty()) }
    var fat by rememberSaveable { mutableStateOf(old?.nutrition?.fat?.let(::plain).orEmpty()) }
    var editMacros by rememberSaveable { mutableStateOf(old != null) }
    var keep by rememberSaveable { mutableStateOf(false) }
    var pickingDate by remember { mutableStateOf(false) }
    var showEstimate by rememberSaveable { mutableStateOf(false) }
    var manual by rememberSaveable { mutableStateOf(old != null && startingFood == null) }
    var estimateFromOther by rememberSaveable { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf("") }
    val selected = data.foods.firstOrNull { it.id == foodId }
    val count = inputNumber(amount)
    val referenceAmount = count?.times(when (unit) {
        selected?.referenceUnit -> 1.0
        else -> selected?.units?.get(unit) ?: 0.0
    })
    val auto = selected?.takeIf { !manual }?.let { food ->
        referenceAmount?.takeIf { it > 0 }?.let { food.nutrition.scaled(it / 100).rounded() }
    }

    fun resetEdits() {
        editMacros = false
        kcal = ""; protein = ""; carbs = ""; fat = ""
    }
    fun choose(food: Food, estimate: Boolean) {
        if (!estimate) query = food.name
        foodId = food.id
        if (unit !in food.units && unit != food.referenceUnit) unit = food.referenceUnit
        manual = false
        showEstimate = false
        estimateFromOther = estimate
        resetEdits()
    }
    fun manualEntry() {
        foodId = null
        manual = true
        editMacros = true
        showEstimate = false
    }

    Page {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("تاریخ")
                TextButton(enabled = planned == null && old?.slotId == null, onClick = { pickingDate = true }) { Text(persianDate(day)) }
            }
            if (planned == null && old?.slotId == null)
                MenuField("وعده", freeMealLabels, freeMealLabels.indexOf(label).coerceAtLeast(0)) { label = freeMealLabels[it] }
            else Detail("وعدهٔ برنامه · $label")
            Field(query, {
                query = it
                foodId = null
                manual = false
                showEstimate = false
                estimateFromOther = false
                resetEdits()
            }, "نام غذا", numeric = false)
            if (selected != null) {
                Detail("مبنای داده · ${selected.name} · ${selected.source}")
                if (selected.derived || estimateFromOther) Detail("مقادیر تخمینی‌اند و می‌توانید آن‌ها را ویرایش کنید.")
                if (selected.ingredients.isNotEmpty()) Detail("ترکیبات · ${selected.ingredients}")
            } else if (!manual) {
                val matches = remember(data.foods, query) { foodMatches(data.foods, query).take(8) }
                matches.forEach { food ->
                    TextButton(onClick = { choose(food, false) }, modifier = Modifier.fillMaxWidth()) { Text(food.name) }
                }
                if (query.isNotBlank()) {
                    OutlinedButton(onClick = { showEstimate = true }) { Text("تخمین آفلاین از غذای مشابه") }
                    TextButton(onClick = ::manualEntry) { Text("ورود دستی کالری و ماکرو") }
                }
            }
            Field(amount, {
                val prior = inputNumber(amount)
                val next = inputNumber(it)
                if (editMacros && prior != null && next != null && prior > 0 && next > 0) {
                    val factor = next / prior
                    fun scaledText(text: String) = inputNumber(text)?.let { value ->
                        plain(kotlin.math.round(value * factor * 1000) / 1000)
                    } ?: text
                    kcal = scaledText(kcal); protein = scaledText(protein); carbs = scaledText(carbs); fat = scaledText(fat)
                }
                amount = it
            }, "مقدار")
            val units = if (selected != null) listOf(selected.referenceUnit) + selected.units.keys
                        else listOf("گرم", "قاشق غذاخوری", "لیوان", "عدد", "کف دست", "وعده", "پیمانه")
            val supportedUnits = (units + unit).distinct()
            MenuField("واحد", supportedUnits, supportedUnits.indexOf(unit)) {
                val nextUnit = supportedUnits[it]
                val priorGrams = if (unit == selected?.referenceUnit) 1.0 else selected?.units?.get(unit)
                val nextGrams = if (nextUnit == selected?.referenceUnit) 1.0 else selected?.units?.get(nextUnit)
                if (editMacros && priorGrams != null && nextGrams != null) {
                    val factor = nextGrams / priorGrams
                    fun scaledText(text: String) = inputNumber(text)?.let { value ->
                        plain(kotlin.math.round(value * factor * 1000) / 1000)
                    } ?: text
                    kcal = scaledText(kcal); protein = scaledText(protein); carbs = scaledText(carbs); fat = scaledText(fat)
                }
                unit = nextUnit
            }
        }
        if (auto != null || editMacros || manual) Panel {
            PanelHeading("ارزش غذایی مقدار واردشده", JournalGlyph.PLATE, SoftApricot)
            if (auto != null && !editMacros) {
                Detail("${displayNumber(auto.kcal)} کیلوکالری")
                MacroLine(auto)
                OutlinedButton(onClick = {
                    kcal = plain(auto.kcal); protein = auto.protein?.let(::plain).orEmpty()
                    carbs = auto.carbs?.let(::plain).orEmpty(); fat = auto.fat?.let(::plain).orEmpty()
                    editMacros = true
                }) { Text("ویرایش مقادیر") }
            } else {
                Field(kcal, { kcal = it }, "کالری")
                Field(protein, { protein = it }, "پروتئین (گرم)")
                Field(carbs, { carbs = it }, "کربوهیدرات (گرم)")
                Field(fat, { fat = it }, "چربی (گرم)")
                Detail("ماکروی نامعلوم را خالی بگذارید.")
                if (auto != null) TextButton(onClick = ::resetEdits) { Text("بازگشت به مقدار برآوردشده") }
            }
            if (manual || estimateFromOther || editMacros) {
                CheckLine("ذخیره در غذاهای من", keep) { keep = it }
            }
        }
        if (error.isNotEmpty()) ErrorLine(error)
        Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
            val manualN = if (editMacros) inputNumber(kcal)?.let {
                Nutrition(it, inputNumber(protein), inputNumber(carbs), inputNumber(fat))
            } else null
            val nutrition = if (editMacros) manualN else auto
            val invalidMacros = editMacros && listOf(protein, carbs, fat).any { it.isNotBlank() &&
                inputNumber(it)?.let { n -> n !in 0.0..10000.0 } != false }
            error = when {
                query.isBlank() -> "نام غذا را وارد کنید."
                count == null || count !in .001..100000.0 -> "مقدار معتبر وارد کنید."
                nutrition == null || nutrition.kcal !in 0.0..100000.0 || invalidMacros -> "مقدار کالری و ماکروها را بررسی کنید."
                day > today -> "تاریخ آینده قابل ثبت نیست."
                else -> ""
            }
            if (error.isEmpty() && nutrition != null && count != null) {
                val source = if (editMacros) if (old != null && selected != null &&
                    nutrition.rounded() == old.nutrition.rounded()) old.source else "ورود یا ویرایش دستی"
                    else if (estimateFromOther) "تخمین با ${selected?.name.orEmpty()}" else selected?.source.orEmpty()
                val custom = if (keep && (manual || estimateFromOther || editMacros)) {
                    Food("personal-${UUID.randomUUID()}", query.trim(), emptyList(),
                        nutrition.scaled(100 / count).rounded(), emptyMap(),
                        emptySet(), false, emptySet(), "", "غذای شخصی", manual.not(), unit)
                } else null
                onSave(Meal(old?.id ?: 0, day, label, query.trim(), count, unit,
                    custom?.id ?: selected?.id, nutrition, source, old?.slotId ?: planned?.id), custom)
            }
        }) { Text("ذخیرهٔ وعده") }
        if (old != null) TextButton(enabled = !busy, onClick = { delete = true }) { Text("حذف وعده", color = MaterialTheme.colorScheme.error) }
    }
    if (pickingDate) DateDialog(day, today, { pickingDate = false }) { dayKey = it.toString(); pickingDate = false }
    if (delete && old != null) ConfirmDialog("حذف وعده", "این ثبت از تاریخچه حذف می‌شود.", "حذف", { delete = false }) {
        delete = false; onDelete(old.id)
    }
    if (showEstimate) {
        val matches = suggestedMatches(data.foods, query)
        AlertDialog(
            onDismissRequest = { showEstimate = false }, title = { Text("مبنای تخمین آفلاین") },
            text = {
                Column {
                    if (matches.isEmpty()) Detail("غذای مشابهی در بانک پیدا نشد. مقدارها را می‌توانید دستی وارد کنید.")
                    else Detail("اگر ترکیبات و روش پخت نزدیک‌اند، یک مورد را انتخاب کنید.")
                    matches.forEach { food -> TextButton(onClick = { choose(food, true) }) { Text(food.name) } }
                }
            },
            confirmButton = { TextButton(onClick = ::manualEntry) { Text("ورود دستی") } },
            dismissButton = { TextButton(onClick = { showEstimate = false }) { Text("بستن") } }
        )
    }
}

@Composable internal fun WeightEditor(
    request: WeightEditorRequest, today: LocalDate, weights: List<Weight>, busy: Boolean,
    onSave: (LocalDate, Double) -> Unit, onDelete: (LocalDate) -> Unit
) {
    var dayKey by rememberSaveable { mutableStateOf(request.date.toString()) }
    val day = LocalDate.parse(dayKey)
    val old = weights.firstOrNull { it.date == day }
    var weight by rememberSaveable { mutableStateOf(request.weight?.kg?.let(::plain).orEmpty()) }
    var picking by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    Page {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("تاریخ اندازه‌گیری")
                TextButton(onClick = { picking = true }) { Text(persianDate(day)) }
            }
            if (old != null) Detail("برای این تاریخ وزن ثبت شده است. ذخیره، همان ثبت را ویرایش می‌کند.")
            Field(weight, { weight = it }, "وزن (کیلوگرم)")
            Detail("ثبت وزن، هدف کالری را تغییر نمی‌دهد.")
        }
        if (error.isNotEmpty()) ErrorLine(error)
        Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
            val kg = inputNumber(weight)?.takeIf { it in 20.0..500.0 }
            if (kg == null) error = "وزن معتبر وارد کنید." else onSave(day, kg)
        }) { Text("ذخیرهٔ وزن") }
        if (old != null) TextButton(enabled = !busy, onClick = { deleting = true }) {
            Text("حذف وزن", color = MaterialTheme.colorScheme.error)
        }
    }
    if (picking) DateDialog(day, today, { picking = false }) { date ->
        dayKey = date.toString()
        weight = weights.firstOrNull { it.date == date }?.kg?.let(::plain).orEmpty()
        picking = false
    }
    if (deleting) ConfirmDialog("حذف وزن", "وزن این تاریخ از نمودار و تاریخچه حذف می‌شود.", "حذف", { deleting = false }) {
        deleting = false; onDelete(day)
    }
}

@Composable internal fun DateDialog(date: LocalDate, today: LocalDate, dismiss: () -> Unit, confirm: (LocalDate) -> Unit) {
    var text by remember { mutableStateOf(persianDate(date)) }
    val target = persianInput(text)?.takeIf { it <= today }
    AlertDialog(onDismissRequest = dismiss, title = { Text("انتخاب تاریخ شمسی") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(text, { text = it }, "سال/ماه/روز", numeric = false)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { text = persianDate(today) }) { Text("امروز") }
                TextButton(onClick = { text = persianDate((target ?: date).minusDays(1)) }) { Text("روز قبل") }
                TextButton(enabled = (target ?: date) < today, onClick = { text = persianDate((target ?: date).plusDays(1)) }) { Text("روز بعد") }
            }
            if (target == null) ErrorLine("تاریخ معتبر و حداکثر امروز وارد کنید.")
        }
    }, confirmButton = { TextButton(enabled = target != null, onClick = { target?.let(confirm) }) { Text("تأیید تاریخ") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("انصراف") } })
}

@Composable internal fun ConfirmDialog(title: String, text: String, action: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = confirm) { Text(action) } },
        dismissButton = { TextButton(onClick = dismiss) { Text("انصراف") } })
}

@Composable private fun Field(
    value: String, change: (String) -> Unit, label: String, numeric: Boolean = true, decimal: Boolean = true
) {
    OutlinedTextField(value, change, modifier = Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = when {
            !numeric -> KeyboardType.Text
            decimal -> KeyboardType.Decimal
            else -> KeyboardType.Number
        }))
}

@Composable private fun MenuField(label: String, items: List<String>, selected: Int, select: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Detail(label)
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(items.getOrElse(selected) { "" }, modifier = Modifier.weight(1f))
                Text("⌄")
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                items.forEachIndexed { index, item ->
                    DropdownMenuItem(text = { Text(item) }, onClick = { select(index); expanded = false })
                }
            }
        }
    }
}

@Composable private fun CheckLine(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { change(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange = change)
        Text(label)
    }
}

@Composable private fun ErrorLine(text: String) = Text(text, color = MaterialTheme.colorScheme.error)
