package ir.vaznyar.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.room.Room
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class MainActivity : ComponentActivity() {
    private val model by viewModels<VaznYarViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { VaznYar(model.journal) }
    }
}

class VaznYarViewModel(application: android.app.Application) : AndroidViewModel(application) {
    private val database = Room.databaseBuilder(application, JournalDatabase::class.java, "journal.db").build()
    internal val journal = Journal(application, database)

    override fun onCleared() = database.close()
}

private val scheme = lightColorScheme(
    primary = Pine, onPrimary = Color.White,
    primaryContainer = Mint, onPrimaryContainer = Pine,
    secondaryContainer = SoftApricot, onSecondaryContainer = Color(0xFF603722),
    background = Color(0xFFF7F4EC), surface = Color(0xFFFFFDF8), onSurface = Ink,
    surfaceVariant = Color(0xFFE4ECE1), onSurfaceVariant = Color(0xFF485950),
    outline = Color(0xFF748176), outlineVariant = Color(0xFFE5DED1),
    surfaceContainer = Color(0xFFF3ECE0)
)
private val journalShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(17.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

internal typealias Submit = (suspend () -> Unit, () -> Unit) -> Unit
internal data class FoodEditorRequest(val date: LocalDate, val slot: Slot? = null, val meal: Meal? = null)
internal data class WeightEditorRequest(val date: LocalDate, val weight: Weight? = null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun VaznYar(journal: Journal) {
    val data by journal.state.collectAsState()
    val scope = rememberCoroutineScope()
    val messages = remember { SnackbarHostState() }
    var loaded by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf(false) }
    var loadAttempt by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var profileOpen by rememberSaveable { mutableStateOf(false) }
    var mealEditor by remember { mutableStateOf<FoodEditorRequest?>(null) }
    var weightEditor by remember { mutableStateOf<WeightEditorRequest?>(null) }
    val today = LocalDate.now()
    val submit: Submit = { action, done ->
        if (!busy) {
            busy = true
            scope.launch {
                try {
                    action()
                    done()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: IllegalStateException) {
                    launch { messages.showSnackbar(error.message ?: "عملیات انجام نشد.") }
                } catch (_: Exception) {
                    launch { messages.showSnackbar("ذخیره انجام نشد. دوباره تلاش کنید.") }
                } finally {
                    busy = false
                }
            }
        }
    }
    LaunchedEffect(journal, loadAttempt) {
        loadError = false
        try {
            journal.load()
            loaded = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            loadError = true
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = scheme, shapes = journalShapes) {
            val onBoarding = loaded && data.profile == null
            val title = when {
                onBoarding || profileOpen -> "پروفایل و هدف"
                mealEditor != null -> if (mealEditor?.meal != null) "ویرایش وعده" else "ثبت غذا"
                weightEditor != null -> "ثبت وزن"
                else -> "وزن‌یار"
            }
            val editorOpen = profileOpen || mealEditor != null || weightEditor != null
            androidx.activity.compose.BackHandler(enabled = !onBoarding && editorOpen && !busy) {
                profileOpen = false
                mealEditor = null
                weightEditor = null
            }
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(messages) },
                topBar = {
                    TopAppBar(
                        title = {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (!editorOpen) BrandMark()
                                Text(title, fontWeight = FontWeight.Bold)
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                        navigationIcon = {
                            if (editorOpen && !onBoarding) TextButton(enabled = !busy, onClick = {
                                profileOpen = false; mealEditor = null; weightEditor = null
                            }) { Text("بازگشت") }
                        },
                        actions = {
                            if (loaded && !onBoarding && !editorOpen) TextButton(onClick = { profileOpen = true }) {
                                Glyph(JournalGlyph.PROFILE, dimension = 19.dp)
                                Spacer(Modifier.width(5.dp))
                                Text("پروفایل")
                            }
                        }
                    )
                },
                bottomBar = {
                    if (loaded && !onBoarding && !editorOpen) NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp
                    ) {
                        val labels = listOf("امروز", "برنامهٔ هفتگی", "روند وزن")
                        val icons = listOf(JournalGlyph.PLATE, JournalGlyph.CALENDAR, JournalGlyph.SCALE)
                        labels.forEachIndexed { index, label ->
                            NavigationBarItem(selected = index == tab, onClick = { tab = index },
                                colors = NavigationBarItemDefaults.colors(indicatorColor = Mint, selectedIconColor = Pine),
                                icon = { Glyph(icons[index], if (tab == index) Pine else MaterialTheme.colorScheme.onSurfaceVariant) },
                                label = { Text(label) })
                        }
                    }
                }
            ) { inset ->
                Box(Modifier.fillMaxSize().padding(inset)) {
                    when {
                        loadError -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("داده‌های محلی باز نشدند.")
                            Button(onClick = { loadAttempt++ }) { Text("تلاش دوباره") }
                        }
                        !loaded -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        onBoarding || profileOpen -> ProfileEditor(data, busy) { profile ->
                            submit({ journal.saveProfile(profile, today) }, { profileOpen = false })
                        }
                        mealEditor != null -> {
                            val request = checkNotNull(mealEditor)
                            FoodEditor(data, request, today, busy,
                                onSave = { meal, food -> submit({ journal.saveMeal(meal, food) }, { mealEditor = null }) },
                                onDelete = { id -> submit({ journal.deleteMeal(id) }, { mealEditor = null }) })
                        }
                        weightEditor != null -> {
                            val request = checkNotNull(weightEditor)
                            WeightEditor(request, today, data.weights, busy,
                                onSave = { date, kg -> submit({ journal.saveWeight(date, kg) }, { weightEditor = null }) },
                                onDelete = { date -> submit({ journal.deleteWeight(date) }, { weightEditor = null }) })
                        }
                        tab == 0 -> TodayScreen(data, today) { mealEditor = it }
                        tab == 1 -> WeekScreen(data, today, busy,
                            generate = { date -> submit({ journal.generate(date, today) }, {}) },
                            replace = { id, choice -> submit({ journal.replace(id, choice, today) }, {}) },
                            edit = { mealEditor = it })
                        else -> WeightScreen(data, today) { weightEditor = it }
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
                }
            }
        }
    }
}

@Composable internal fun Page(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content
    )
}

@Composable internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp), content = content)
    }
}

@Composable internal fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

@Composable internal fun Detail(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable private fun TodayScreen(data: JournalState, today: LocalDate, edit: (FoodEditorRequest) -> Unit) {
    var dayKey by rememberSaveable { mutableStateOf(today.toString()) }
    val day = LocalDate.parse(dayKey)
    val meals = data.meals.filter { it.date == day }
    val total = meals.sumOf { it.nutrition.kcal }
    val target = data.profile?.calorie
    Page {
        DateNavigator(day, today, { dayKey = it.toString() })
        HighlightCard {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("کالری مصرف‌شده", color = Mint, style = MaterialTheme.typography.labelLarge)
                Text("${displayNumber(total, 0)} کیلوکالری", color = Color.White,
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                if (target != null) {
                    val remain = target - total
                    val variance = if (remain >= 0) "${displayNumber(remain, 0)} باقی‌مانده" else
                        "${displayNumber(-remain, 0)} بیشتر از هدف"
                    Text("هدف روزانه ${fa(target.toString())} · $variance", color = Mint, style = MaterialTheme.typography.bodyMedium)
                } else Text("هدف کالری از بخش پروفایل قابل تنظیم است.", color = Mint, style = MaterialTheme.typography.bodyMedium)
            }
            CalorieGauge(total, target)
        }
        Panel {
            MacroLine(
                Nutrition(total, meals.mapNotNull { it.nutrition.protein }.sum(),
                    meals.mapNotNull { it.nutrition.carbs }.sum(), meals.mapNotNull { it.nutrition.fat }.sum()),
                incomplete = meals.any { it.nutrition.protein == null || it.nutrition.carbs == null || it.nutrition.fat == null }
            )
        }
        ActionButton("ثبت وعده", JournalGlyph.ADD) { edit(FoodEditorRequest(day)) }
        Heading("وعده‌های ثبت‌شده")
        if (meals.isEmpty()) EmptyCard(JournalGlyph.PLATE, "برای این روز هنوز غذایی ثبت نشده است.")
        meals.groupBy(Meal::label).forEach { (label, items) ->
            Panel {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlyphTile(JournalGlyph.PLATE, dimension = 36.dp)
                    Text(label, fontWeight = FontWeight.SemiBold)
                }
                items.forEach { meal ->
                    Row(Modifier.fillMaxWidth().clickable { edit(FoodEditorRequest(day, meal = meal)) }
                        .padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(meal.name)
                            Detail("${displayNumber(meal.amount)} ${meal.unit} · ${displayNumber(meal.nutrition.kcal, 0)} کیلوکالری")
                        }
                        Text("ویرایش", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable internal fun MacroLine(nutrition: Nutrition, incomplete: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf("پروتئین" to nutrition.protein, "کربوهیدرات" to nutrition.carbs, "چربی" to nutrition.fat).forEachIndexed { index, (label, value) ->
            val shades = listOf(Mint, SoftApricot, Color(0xFFF0E3BC))
            val tone = shades[index]
            Column(Modifier.weight(1f).background(tone, RoundedCornerShape(13.dp))
                .padding(horizontal = 8.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(value?.let { "${displayNumber(it)} گرم" } ?: "نامشخص", fontWeight = FontWeight.SemiBold)
                Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    if (incomplete) Detail("جمع ماکروها ناقص است.")
}

@Composable private fun DateNavigator(date: LocalDate, today: LocalDate, onDate: (LocalDate) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { onDate(date.minusDays(1)) }) { Text("روز قبل") }
        FilledTonalButton(onClick = { picking = true },
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = Mint, contentColor = Pine)) {
            Glyph(JournalGlyph.CALENDAR, dimension = 17.dp)
            Spacer(Modifier.width(5.dp))
            Text(if (date == today) "امروز · ${persianDate(date, false)}" else persianDate(date))
        }
        TextButton(onClick = { onDate(date.plusDays(1)) }, enabled = date < today) { Text("روز بعد") }
    }
    if (picking) DateDialog(date, today, { picking = false }) { onDate(it); picking = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun WeekScreen(
    data: JournalState, today: LocalDate, busy: Boolean, generate: (LocalDate) -> Unit,
    replace: (Long, Choice) -> Unit, edit: (FoodEditorRequest) -> Unit
) {
    val currentWeek = weekStart(today)
    var weekKey by rememberSaveable { mutableStateOf(currentWeek.toString()) }
    var dayOffset by rememberSaveable { mutableIntStateOf(ChronoUnit.DAYS.between(currentWeek, today).toInt()) }
    val week = LocalDate.parse(weekKey)
    val day = week.plusDays(dayOffset.toLong())
    val rows = data.slots.filter { it.date in week..week.plusDays(6) }
    val shown = rows.filter { it.date == day }
    val profile = data.profile ?: return
    val editable = week >= currentWeek && !profile.manualOnly && profile.age >= 19 && profile.calorie != null
    var replacing by remember { mutableStateOf<Slot?>(null) }
    var confirming by remember { mutableStateOf(false) }

    Page {
        HighlightCard {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(if (week == currentWeek) "این هفته" else "برنامهٔ هفتگی", color = Mint,
                    style = MaterialTheme.typography.labelLarge)
                Text("${persianDate(week, false)} تا ${persianDate(week.plusDays(6), false)}",
                    color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                if (rows.isNotEmpty()) {
                    Text("${fa(rows.count { it.mealId != null }.toString())} از ${fa(rows.size.toString())} وعده ثبت شده",
                        color = Mint, style = MaterialTheme.typography.bodyMedium)
                }
            }
            GlyphTile(JournalGlyph.CALENDAR, SoftApricot, Pine, 58.dp)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { weekKey = week.minusWeeks(1).toString() }) { Text("هفتهٔ قبل") }
            Detail(persianDate(day))
            TextButton(onClick = { weekKey = week.plusWeeks(1).toString() }, enabled = week <= currentWeek) { Text("هفتهٔ بعد") }
        }
        PrimaryScrollableTabRow(selectedTabIndex = dayOffset, edgePadding = 0.dp, containerColor = MaterialTheme.colorScheme.surface) {
            weekdayLabels.forEachIndexed { index, name ->
                Tab(selected = index == dayOffset, onClick = { dayOffset = index }, text = { Text(name) })
            }
        }
        if (editable) {
            ActionButton(if (rows.isEmpty()) "ساخت برنامهٔ این هفته" else "تعویض برنامهٔ باقی‌مانده",
                JournalGlyph.CALENDAR, enabled = !busy) {
                if (rows.isEmpty()) generate(week) else confirming = true
            }
        } else if (week >= currentWeek) Detail(
            if (profile.calorie == null) "برای ساخت برنامه، ابتدا هدف کالری را در پروفایل ثبت کنید."
            else "ساخت خودکار برنامه برای این پروفایل فعال نیست."
        )
        if (rows.any { it.foodId == null }) Detail("برنامه ناقص است. علت در کنار هر وعدهٔ خالی آمده است.")
        if (shown.isEmpty()) EmptyCard(JournalGlyph.CALENDAR, "برای این روز برنامه‌ای ثبت نشده است.")
        shown.forEach { slot ->
            val food = data.foods.firstOrNull { it.id == slot.foodId }
            val meal = data.meals.firstOrNull { it.id == slot.mealId }
            val n = if (food != null && slot.grams != null) food.nutrition.scaled(slot.grams / 100) else null
            Panel {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlyphTile(if (meal == null) JournalGlyph.PLATE else JournalGlyph.CHECK,
                        if (slot.tag == "snack") SoftApricot else Mint)
                    Column(Modifier.weight(1f)) {
                        Detail(slot.label)
                        Heading(food?.name ?: "وعدهٔ خالی")
                    }
                }
                if (n != null) {
                    Detail("${displayNumber(slot.grams ?: 0.0)} گرم · ${displayNumber(n.kcal, 0)} کیلوکالری")
                    MacroLine(n)
                }
                slot.reason?.let { Detail(it) }
                if (meal != null) {
                    OutlinedButton(onClick = { edit(FoodEditorRequest(day, slot, meal)) }) { Text("مصرف ثبت‌شده · ویرایش") }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (food != null && day <= today) Button(onClick = { edit(FoodEditorRequest(day, slot)) }) { Text("ثبت مصرف") }
                        if (editable && day >= today) OutlinedButton(onClick = { replacing = slot }) { Text("تعویض غذا") }
                    }
                }
            }
        }
    }
    if (confirming) ConfirmDialog("تعویض ادامهٔ برنامه",
        "فقط وعده‌های ثبت‌نشدهٔ امروز و روزهای بعد تعویض می‌شوند.", "تعویض برنامه", { confirming = false }) {
        confirming = false
        generate(week)
    }
    replacing?.let { slot ->
        val current = data.foods.firstOrNull { it.id == slot.foodId }
        val target = if (current != null && slot.grams != null) current.nutrition.scaled(slot.grams / 100)
        else planMacro((profile.calorie ?: 0) * calorieShare(slot.tag, mealKinds(profile.meals)))
        val options = remember(data.foods, profile, target, slot.tag) {
            choices(data.foods, profile, slot.tag, target).filterNot { it.food.id == slot.foodId }.take(12)
        }
        var choice by remember(slot.id) { mutableStateOf<Choice?>(null) }
        AlertDialog(
            onDismissRequest = { replacing = null }, title = { Text("جایگزین‌های این وعده") },
            text = {
                Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                    if (options.isEmpty()) Detail("جایگزین سازگاری پیدا نشد.")
                    options.forEach { option ->
                        val n = option.food.nutrition.scaled(option.grams / 100)
                        Row(Modifier.fillMaxWidth().clickable { choice = option }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = choice == option, onClick = { choice = option })
                            Column {
                                Text(option.food.name)
                                Detail("${displayNumber(option.grams, 0)} گرم · ${displayNumber(n.kcal, 0)} کیلوکالری")
                                Detail("پ ${displayNumber(n.protein ?: 0.0)} · ک ${displayNumber(n.carbs ?: 0.0)} · چ ${displayNumber(n.fat ?: 0.0)} گرم")
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(enabled = choice != null && !busy, onClick = {
                choice?.let { replace(slot.id, it) }; replacing = null
            }) { Text("تأیید جایگزین") } },
            dismissButton = { TextButton(onClick = { replacing = null }) { Text("انصراف") } }
        )
    }
}

@Composable private fun WeightScreen(data: JournalState, today: LocalDate, edit: (WeightEditorRequest) -> Unit) {
    val profile = data.profile ?: return
    Page {
        HighlightWeight(data.latestWeight ?: profile.initialWeight, profile.goalWeight)
        ActionButton("ثبت وزن", JournalGlyph.ADD) { edit(WeightEditorRequest(today, data.weights.firstOrNull { it.date == today })) }
        Panel {
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(JournalGlyph.TREND)
                Heading("روند وزن")
            }
            WeightChart(data.weights, profile.goalWeight)
        }
        Heading("تاریخچهٔ وزن")
        if (data.weights.isEmpty()) EmptyCard(JournalGlyph.SCALE, "هنوز وزنی در تاریخچه ثبت نشده است.")
        data.weights.asReversed().forEach { weight ->
            Panel {
                Row(Modifier.fillMaxWidth().clickable { edit(WeightEditorRequest(weight.date, weight)) },
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Detail(persianDate(weight.date))
                    Text("${displayNumber(weight.kg)} کیلوگرم")
                    Text("ویرایش", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable private fun WeightChart(weights: List<Weight>, goal: Double) {
    if (weights.isEmpty()) {
        Detail("با اولین ثبت، نمودار نمایش داده می‌شود.")
        return
    }
    val low = minOf(goal, weights.minOf(Weight::kg)) - 1
    val high = maxOf(goal, weights.maxOf(Weight::kg)) + 1
    val first = weights.first().date
    val last = weights.last().date
    val days = ChronoUnit.DAYS.between(first, last).coerceAtLeast(1)
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outline.copy(alpha = .25f)
    val summary = "نمودار ${fa(weights.size.toString())} ثبت وزن. وزن اخیر ${displayNumber(weights.last().kg)} کیلوگرم."
    Canvas(Modifier.fillMaxWidth().height(176.dp).background(Color(0xFFF4F7F0), RoundedCornerShape(18.dp))
        .semantics { contentDescription = summary }) {
        val margin = 15.dp.toPx()
        fun y(kg: Double) = (size.height - margin - (kg - low) / (high - low) * (size.height - 2 * margin)).toFloat()
        fun point(weight: Weight): Offset {
            val x = if (weights.size == 1) size.width / 2 else
                size.width - margin - ChronoUnit.DAYS.between(first, weight.date).toFloat() / days * (size.width - 2 * margin)
            return Offset(x, y(weight.kg))
        }
        repeat(4) { index ->
            val y = margin + index * (size.height - 2 * margin) / 3
            drawLine(grid, Offset(margin, y), Offset(size.width - margin, y))
        }
        if (weights.size > 1) {
            val points = weights.map(::point)
            val area = Path().apply {
                moveTo(points.first().x, size.height - margin)
                points.forEach { lineTo(it.x, it.y) }
                lineTo(points.last().x, size.height - margin)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(line.copy(alpha = .25f), line.copy(alpha = .04f))))
        }
        val goalY = y(goal)
        val dash = 9.dp.toPx()
        val interval = dash + 6.dp.toPx()
        val rightEdge = size.width - margin
        repeat(kotlin.math.ceil((rightEdge - margin) / interval).toInt().coerceAtLeast(0)) { index ->
            val start = margin + index * interval
            drawLine(Color(0xFF9A6239), Offset(start, goalY), Offset(minOf(start + dash, rightEdge), goalY),
                strokeWidth = 2.dp.toPx())
        }
        weights.zipWithNext().forEach { (a, b) -> drawLine(line, point(a), point(b), 3.dp.toPx(), StrokeCap.Round) }
        weights.forEach { weight ->
            drawCircle(Color.White, 5.dp.toPx(), point(weight))
            drawCircle(line, 3.5.dp.toPx(), point(weight))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Detail(persianDate(first, false))
        if (last != first) Detail(persianDate(last, false))
    }
    Detail("خط‌چین · وزن هدف ${displayNumber(goal)} کیلوگرم")
}
