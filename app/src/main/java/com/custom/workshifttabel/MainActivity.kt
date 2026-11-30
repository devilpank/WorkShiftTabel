package com.custom.workshifttabel

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.*

// --- ЦВЕТА В СТИЛЕ ОРИГИНАЛА ---
val BgDark = Color(0xFF141414)
val CardDark = Color(0xFF242424)
val CellDark = Color(0xFF1E1E1E)
val TealAccent = Color(0xFF26A69A)
val RedHours = Color(0xFFE55353)
val GreenMoney = Color(0xFF4CAF50)
val OrangePeriod = Color(0xFFFF7043)
val BluePeriod = Color(0xFF42A5F5)
val BtnRed = Color(0xFFC64643)

val EventColors = listOf(
    Color(0xFF9575CD), // Фиолетовый
    Color(0xFF4DD0E1), // Голубой
    Color(0xFFF06292), // Розовый
    Color(0xFFFF8A65), // Оранжевый
    Color(0xFFFFD54F)  // Желтый
)

// --- МОДЕЛИ ДАННЫХ ---
data class TariffShift(
    val tariffIndex: Int = 0, // 0=Основной, 1=Тариф 2, 2=Тариф 3, 3=Тариф 4
    val hours: Int = 0,
    val minutes: Int = 0,
    val rate: Double = 700.0
) {
    fun totalHours(): Double = hours + minutes / 60.0
    fun earnings(): Double = totalHours() * rate
}

data class DayRecord(
    val dateStr: String,
    val shifts: List<TariffShift> = emptyList(),
    val comment: String = "",
    val colorIndex: Int = -1,
    val extras: Map<String, Double> = emptyMap() // Аванс, Премия и т.д.
) {
    fun totalHours(): Double = shifts.sumOf { it.totalHours() }
    fun shiftEarnings(): Double = shifts.sumOf { it.earnings() }
    fun netExtras(): Double {
        var sum = 0.0
        extras.forEach { (k, v) ->
            if (k == "Штраф" || k == "Налог" || k == "Аванс") sum -= v else sum += v
        }
        return sum
    }
    fun totalMoney(): Double = shiftEarnings() + netExtras()
    fun hasWork(): Boolean = totalHours() > 0 || extras.values.any { it > 0 }
}

data class AppSettings(
    val startOnMonday: Boolean = true,
    val calcMode: Int = 3, // 0=Месяц, 1=Неделя, 2=Год, 3=Половина месяца (1-15, 16-31)
    val defaultRate: Double = 700.0,
    val fio: String = "",
    val position: String = "",
    val tariffNames: List<String> = listOf("Основной тариф", "Тариф 2", "Тариф 3", "Тариф 4"),
    val enabledExtras: List<String> = emptyList(),
    val showDaysWorked: Boolean = true,
    val showYearIncome: Boolean = true,
    val reportFields: List<String> = listOf(
        "Часы", "Ставка", "Заработок", "Основной тариф", "Тариф 2", "Тариф 3", "Тариф 4",
        "Всего часов", "Всего доход", "Аванс", "Командировочные", "Премия", "Штраф", "Больничный", "Бонус", "Налог"
    )
)

val AllExtraTypes = listOf("Аванс", "Премия", "Командировочные", "Штраф", "Больничный", "Бонус", "Налог")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(background = BgDark, surface = CardDark)) {
                WorkShiftApp()
            }
        }
    }
}

// --- ХРАНИЛИЩЕ ---
class StorageManager(context: Context) {
    private val prefs = context.getSharedPreferences("workshift_db", Context.MODE_PRIVATE)
    private val gson = Gson()

    fun saveRecords(records: Map<String, DayRecord>) {
        prefs.edit().putString("records", gson.toJson(records)).apply()
    }

    fun loadRecords(): MutableMap<String, DayRecord> {
        val json = prefs.getString("records", null) ?: return mutableMapOf()
        val type = object : TypeToken<MutableMap<String, DayRecord>>() {}.type
        return gson.fromJson(json, type) ?: mutableMapOf()
    }

    fun saveSettings(settings: AppSettings) {
        prefs.edit().putString("settings", gson.toJson(settings)).apply()
    }

    fun loadSettings(): AppSettings {
        val json = prefs.getString("settings", null) ?: return AppSettings()
        return gson.fromJson(json, AppSettings::class.java) ?: AppSettings()
    }
}

@Composable
fun WorkShiftApp() {
    val context = LocalContext.current
    val storage = remember { StorageManager(context) }

    var records by remember { mutableStateOf(storage.loadRecords()) }
    var settings by remember { mutableStateOf(storage.loadSettings()) }
    var currentMonth by remember { mutableStateOf(YearMonth.now()) }
    var selectedHalf by remember { mutableStateOf(if (LocalDate.now().dayOfMonth <= 15) 1 else 2) }
    var selectedDate by remember { mutableStateOf<LocalDate?>(null) }

    var showSettingsDialog by remember { mutableStateOf(false) }
    var showMenuDialog by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var showBulkFillDialog by remember { mutableStateOf(false) }
    var showBulkRateDialog by remember { mutableStateOf(false) }

    fun updateRecord(date: LocalDate, record: DayRecord?) {
        val newMap = records.toMutableMap()
        if (record == null || (!record.hasWork() && record.comment.isBlank() && record.colorIndex == -1)) {
            newMap.remove(date.toString())
        } else {
            newMap[date.toString()] = record
        }
        records = newMap
        storage.saveRecords(newMap)
    }

    fun updateSettings(newSettings: AppSettings) {
        settings = newSettings
        storage.saveSettings(newSettings)
    }

    // Фильтрация записей текущего периода
    val periodDates = remember(currentMonth, selectedHalf, settings.calcMode) {
        val daysInMonth = currentMonth.lengthOfMonth()
        (1..daysInMonth).map { currentMonth.atDay(it) }.filter { date ->
            when (settings.calcMode) {
                3 -> if (selectedHalf == 1) date.dayOfMonth <= 15 else date.dayOfMonth >= 16
                else -> true
            }
        }
    }

    val periodRecords = periodDates.mapNotNull { records[it.toString()] }
    val daysWorked = periodRecords.count { it.totalHours() > 0 }
    val totalPeriodHours = periodRecords.sumOf { it.totalHours() }
    val totalPeriodIncome = periodRecords.sumOf { it.totalMoney() }
    val totalYearIncome = records.values
        .filter { LocalDate.parse(it.dateStr).year == currentMonth.year }
        .sumOf { it.totalMoney() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .padding(horizontal = 8.dp, vertical = 12.dp)
    ) {
        // ВЕРХНЯЯ ПАНЕЛЬ
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = currentMonth.year.toString(),
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(16.dp))
                IconButton(onClick = { showSettingsDialog = true }) {
                    Icon(Icons.Default.AttachMoney, contentDescription = "Настройки", tint = Color.LightGray, modifier = Modifier.size(28.dp))
                }
                IconButton(onClick = { showReportDialog = true }) {
                    Icon(Icons.Default.Description, contentDescription = "Отчет", tint = TealAccent, modifier = Modifier.size(26.dp))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (settings.calcMode == 3) {
                    Text(
                        text = if (selectedHalf == 1) "1-15" else "16-${currentMonth.lengthOfMonth()}",
                        color = TealAccent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { selectedHalf = if (selectedHalf == 1) 2 else 1 }
                            .padding(end = 8.dp)
                    )
                }
                IconButton(onClick = { showMenuDialog = true }) {
                    Icon(Icons.Default.MoreHoriz, contentDescription = "Меню", tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
        }

        // ПЕРЕКЛЮЧАТЕЛЬ МЕСЯЦЕВ
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = { currentMonth = currentMonth.minusMonths(1) }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = Color.Gray)
            }
            Text(
                text = currentMonth.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale("ru")).lowercase(),
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Medium
            )
            IconButton(onClick = { currentMonth = currentMonth.plusMonths(1) }) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Вперед", tint = Color.Gray)
            }
        }

        // ЗАГОЛОВКИ ДНЕЙ НЕДЕЛИ
        val weekDays = if (settings.startOnMonday)
            listOf("№", "ПН", "Вт", "СР", "ЧТ", "ПТ", "СБ", "ВС")
        else
            listOf("№", "ВС", "ПН", "Вт", "СР", "ЧТ", "ПТ", "СБ")

        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            weekDays.forEachIndexed { idx, title ->
                Text(
                    text = title,
                    color = Color.LightGray,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(if (idx == 0) 0.55f else 1f)
                )
            }
        }

        // СЕТКА КАЛЕНДАРЯ
        val firstDayOfMonth = currentMonth.atDay(1)
        val firstDow = if (settings.startOnMonday) firstDayOfMonth.dayOfWeek.value else (firstDayOfMonth.dayOfWeek.value % 7) + 1
        val startOffset = firstDow - 1
        val gridStart = firstDayOfMonth.minusDays(startOffset.toLong())

        Column(modifier = Modifier.weight(1f)) {
            for (week in 0 until 6) {
                val weekStartDate = gridStart.plusDays((week * 7).toLong())
                val weekEndDate = weekStartDate.plusDays(6)
                if (week == 5 && weekStartDate.month != currentMonth.month) break

                // Определяем номер периода слева (1 или 2 для половин месяца, либо номер недели)
                val periodLabel = when (settings.calcMode) {
                    3 -> {
                        val hasFirstHalf = (0..6).any { val d = weekStartDate.plusDays(it.toLong()); d.month == currentMonth.month && d.dayOfMonth <= 15 }
                        val hasSecondHalf = (0..6).any { val d = weekStartDate.plusDays(it.toLong()); d.month == currentMonth.month && d.dayOfMonth >= 16 }
                        when {
                            hasFirstHalf && !hasSecondHalf -> "1"
                            hasSecondHalf && !hasFirstHalf -> "2"
                            else -> "1/2"
                        }
                    }
                    else -> weekStartDate.get(WeekFields.ISO.weekOfWeekBasedYear()).toString()
                }

                Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    // Левая колонка периода
                    Box(
                        modifier = Modifier
                            .weight(0.55f)
                            .fillMaxHeight()
                            .border(0.5.dp, Color(0xFF333333))
                            .clickable {
                                if (settings.calcMode == 3) {
                                    selectedHalf = if (periodLabel.contains("2")) 2 else 1
                                }
                            },
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Text(
                            text = periodLabel,
                            color = Color.LightGray,
                            fontSize = 15.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }

                    // 7 дней недели
                    for (dayIdx in 0 until 7) {
                        val date = weekStartDate.plusDays(dayIdx.toLong())
                        val isCurrentMonth = date.month == currentMonth.month
                        val rec = records[date.toString()]

                        val borderColor = when {
                            !isCurrentMonth -> Color(0xFF2A2A2A)
                            settings.calcMode == 3 && date.dayOfMonth <= 15 -> if (selectedHalf == 1) TealAccent else Color(0xFF383838)
                            settings.calcMode == 3 && date.dayOfMonth >= 16 -> if (selectedHalf == 2) BluePeriod else Color(0xFF383838)
                            else -> Color(0xFF383838)
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(CellDark)
                                .border(if (isCurrentMonth && ((settings.calcMode == 3 && ((selectedHalf == 1 && date.dayOfMonth <= 15) || (selectedHalf == 2 && date.dayOfMonth >= 16))) || settings.calcMode != 3)) 1.dp else 0.5.dp, borderColor)
                                .clickable {
                                    if (!isCurrentMonth) {
                                        currentMonth = YearMonth.from(date)
                                    }
                                    if (settings.calcMode == 3) {
                                        selectedHalf = if (date.dayOfMonth <= 15) 1 else 2
                                    }
                                    selectedDate = date
                                }
                                .padding(3.dp)
                        ) {
                            // Цветная метка события
                            if (rec != null && rec.colorIndex in EventColors.indices) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(EventColors[rec.colorIndex])
                                        .align(Alignment.TopStart)
                                )
                            }

                            // Число месяца
                            Text(
                                text = date.dayOfMonth.toString(),
                                color = if (isCurrentMonth) Color.White else Color(0xFF555555),
                                fontSize = 12.sp,
                                modifier = Modifier.align(Alignment.TopEnd)
                            )

                            // Часы (красным по центру)
                            if (rec != null && rec.totalHours() > 0) {
                                val hText = if (rec.totalHours() % 1.0 == 0.0)
                                    rec.totalHours().toInt().toString()
                                else
                                    String.format(Locale.US, "%.1f", rec.totalHours())
                                Text(
                                    text = hText,
                                    color = RedHours,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }

                            // Деньги (зеленым снизу)
                            if (rec != null && rec.totalMoney() != 0.0) {
                                val mText = if (rec.totalMoney() % 1.0 == 0.0)
                                    rec.totalMoney().toInt().toString()
                                else
                                    String.format(Locale.US, "%.0f", rec.totalMoney())
                                Text(
                                    text = mText,
                                    color = GreenMoney,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    modifier = Modifier.align(Alignment.BottomStart)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // НИЖНЯЯ ПАНЕЛЬ ИТОГОВ
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(CardDark, RoundedCornerShape(8.dp))
                .padding(12.dp)
        ) {
            if (settings.showDaysWorked) {
                SummaryRow("Дней отработано", daysWorked.toString())
            }
            val totalH = totalPeriodHours.toInt()
            val totalM = ((totalPeriodHours - totalH) * 60).toInt()
            SummaryRow(
                if (settings.calcMode == 3) "Часов за период ($selectedHalf пол.)" else "Часов за месяц",
                String.format("%d:%02d", totalH, totalM)
            )
            SummaryRow(
                if (settings.calcMode == 3) "Доход за период" else "Доход за месяц",
                String.format(Locale.US, "%.1f", totalPeriodIncome)
            )
            if (settings.showYearIncome) {
                SummaryRow("Доход за год", String.format(Locale.US, "%.1f", totalYearIncome))
            }
        }
    }

    // ДИАЛОГ РЕДАКТИРОВАНИЯ ДНЯ
    selectedDate?.let { date ->
        DayEditDialog(
            date = date,
            existingRecord = records[date.toString()],
            settings = settings,
            onDismiss = { selectedDate = null },
            onSave = { updated ->
                updateRecord(date, updated)
                selectedDate = null
            }
        )
    }

    // ДИАЛОГ НАСТРОЕК
    if (showSettingsDialog) {
        SettingsDialog(
            settings = settings,
            onDismiss = { showSettingsDialog = false },
            onSave = {
                updateSettings(it)
                showSettingsDialog = false
            }
        )
    }

    // МЕНЮ ПЕРИОДА (•••)
    if (showMenuDialog) {
        Dialog(onDismissRequest = { showMenuDialog = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardDark, RoundedCornerShape(12.dp))
                    .padding(16.dp)
            ) {
                Text("Действия с периодом", color = TealAccent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(16.dp))
                Text(
                    "Удалить период",
                    color = Color.White,
                    fontSize = 17.sp,
                    modifier = Modifier.fillMaxWidth().clickable {
                        val newMap = records.toMutableMap()
                        periodDates.forEach { newMap.remove(it.toString()) }
                        records = newMap
                        storage.saveRecords(newMap)
                        showMenuDialog = false
                    }.padding(vertical = 12.dp)
                )
                Text(
                    "Заполнить период",
                    color = Color.White,
                    fontSize = 17.sp,
                    modifier = Modifier.fillMaxWidth().clickable {
                        showMenuDialog = false
                        showBulkFillDialog = true
                    }.padding(vertical = 12.dp)
                )
                Text(
                    "Изменить ставку за период",
                    color = Color.White,
                    fontSize = 17.sp,
                    modifier = Modifier.fillMaxWidth().clickable {
                        showMenuDialog = false
                        showBulkRateDialog = true
                    }.padding(vertical = 12.dp)
                )
            }
        }
    }

    // ЗАПОЛНИТЬ ПЕРИОД
    if (showBulkFillDialog) {
        BulkFillDialog(
            defaultRate = settings.defaultRate,
            onDismiss = { showBulkFillDialog = false },
            onApply = { hours, rate, skipWeekends ->
                val newMap = records.toMutableMap()
                periodDates.forEach { d ->
                    if (!skipWeekends || (d.dayOfWeek != DayOfWeek.SATURDAY && d.dayOfWeek != DayOfWeek.SUNDAY)) {
                        newMap[d.toString()] = DayRecord(
                            dateStr = d.toString(),
                            shifts = listOf(TariffShift(0, hours, 0, rate))
                        )
                    }
                }
                records = newMap
                storage.saveRecords(newMap)
                showBulkFillDialog = false
            }
        )
    }

    // ИЗМЕНИТЬ СТАВКУ ЗА ПЕРИОД
    if (showBulkRateDialog) {
        BulkRateDialog(
            defaultRate = settings.defaultRate,
            onDismiss = { showBulkRateDialog = false },
            onApply = { newRate ->
                val newMap = records.toMutableMap()
                periodDates.forEach { d ->
                    val existing = newMap[d.toString()]
                    if (existing != null && existing.shifts.isNotEmpty()) {
                        val updatedShifts = existing.shifts.map { it.copy(rate = newRate) }
                        newMap[d.toString()] = existing.copy(shifts = updatedShifts)
                    }
                }
                records = newMap
                storage.saveRecords(newMap)
                showBulkRateDialog = false
            }
        )
    }

    // ОТЧЕТ
    if (showReportDialog) {
        ReportDialog(
            periodDates = periodDates,
            records = records,
            settings = settings,
            monthTitle = "${currentMonth.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale("ru"))} ${currentMonth.year}",
            onDismiss = { showReportDialog = false }
        )
    }
}

@Composable
fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = Color(0xFFD0D0D0), fontSize = 15.sp)
        Text(value, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

// --- КАРТОЧКА ДНЯ ---
@Composable
fun DayEditDialog(
    date: LocalDate,
    existingRecord: DayRecord?,
    settings: AppSettings,
    onDismiss: () -> Unit,
    onSave: (DayRecord?) -> Unit
) {
    val shifts = remember {
        mutableStateListOf<TariffShift>().apply {
            if (existingRecord != null && existingRecord.shifts.isNotEmpty()) {
                addAll(existingRecord.shifts)
            } else {
                add(TariffShift(0, 0, 0, settings.defaultRate))
            }
        }
    }
    var comment by remember { mutableStateOf(existingRecord?.comment ?: "") }
    var showCommentField by remember { mutableStateOf(comment.isNotBlank()) }
    var colorIndex by remember { mutableStateOf(existingRecord?.colorIndex ?: -1) }
    val extrasState = remember {
        mutableStateMapOf<String, String>().apply {
            existingRecord?.extras?.forEach { (k, v) ->
                put(k, if (v % 1.0 == 0.0) v.toInt().toString() else v.toString())
            }
        }
    }
    var showShiftCalcForIndex by remember { mutableStateOf<Int?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(CardDark, RoundedCornerShape(14.dp))
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = date.toString(),
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Spacer(Modifier.height(14.dp))

            shifts.forEachIndexed { idx, shift ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = settings.tariffNames.getOrElse(shift.tariffIndex) { "Тариф" }.uppercase(),
                        color = TealAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (idx > 0) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Удалить тариф",
                            tint = RedHours,
                            modifier = Modifier.size(18.dp).clickable { shifts.removeAt(idx) }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Кнопка мини-калькулятора смен
                    IconButton(
                        onClick = { showShiftCalcForIndex = idx },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.Calculate, contentDescription = "Калькулятор смены", tint = Color.White)
                    }

                    // Часы
                    OutlinedTextField(
                        value = if (shift.hours == 0) "" else shift.hours.toString(),
                        onValueChange = { v ->
                            val h = v.filter { it.isDigit() }.take(2).toIntOrNull() ?: 0
                            shifts[idx] = shift.copy(hours = h)
                        },
                        placeholder = { Text("0") },
                        label = { Text("Часы", fontSize = 10.sp) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                    Text(" : ", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    // Минуты
                    OutlinedTextField(
                        value = if (shift.minutes == 0) "" else shift.minutes.toString(),
                        onValueChange = { v ->
                            val m = (v.filter { it.isDigit() }.take(2).toIntOrNull() ?: 0).coerceIn(0, 59)
                            shifts[idx] = shift.copy(minutes = m)
                        },
                        placeholder = { Text("00") },
                        label = { Text("Мин", fontSize = 10.sp) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                    Spacer(Modifier.width(8.dp))
                    // Ставка
                    OutlinedTextField(
                        value = if (shift.rate % 1.0 == 0.0) shift.rate.toInt().toString() else shift.rate.toString(),
                        onValueChange = { v ->
                            val r = v.toDoubleOrNull() ?: 0.0
                            shifts[idx] = shift.copy(rate = r)
                        },
                        label = { Text("Ставка", fontSize = 10.sp) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1.1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
            }

            if (shifts.size < 4) {
                Row(
                    modifier = Modifier
                        .clickable {
                            val nextIdx = (0..3).firstOrNull { i -> shifts.none { it.tariffIndex == i } } ?: shifts.size
                            shifts.add(TariffShift(nextIdx, 0, 0, settings.defaultRate))
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Добавить тариф", color = Color.White, fontSize = 16.sp)
                }
            }

            // Дополнительные поля из настроек (Аванс, Премия и т.д.)
            settings.enabledExtras.forEach { extraName ->
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = extrasState[extraName] ?: "",
                    onValueChange = { extrasState[extraName] = it },
                    label = { Text(extraName) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Комментарий
            if (!showCommentField) {
                Row(
                    modifier = Modifier.clickable { showCommentField = true }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Добавить комментарий", color = Color.White, fontSize = 16.sp)
                }
            } else {
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    label = { Text("Комментарий") },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(12.dp))
            Text("ЦВЕТ СОБЫТИЯ", color = Color.LightGray, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFF444444), RoundedCornerShape(4.dp))
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                EventColors.forEachIndexed { idx, col ->
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .background(col)
                            .border(if (colorIndex == idx) 2.dp else 0.dp, Color.White)
                            .clickable { colorIndex = idx }
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .border(1.dp, Color.Gray)
                        .clickable { colorIndex = -1 },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Сбросить цвет", tint = Color.Gray)
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = "Очистить",
                color = Color.LightGray,
                fontSize = 15.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSave(null) }
                    .padding(vertical = 8.dp)
            )
            HorizontalDivider(color = Color(0xFF444444))
            Spacer(Modifier.height(14.dp))

            Button(
                onClick = {
                    val cleanShifts = shifts.filter { it.totalHours() > 0 }
                    val cleanExtras = extrasState.mapNotNull { (k, v) ->
                        val num = v.toDoubleOrNull()
                        if (num != null && num > 0) k to num else null
                    }.toMap()
                    onSave(
                        DayRecord(
                            dateStr = date.toString(),
                            shifts = cleanShifts,
                            comment = comment.trim(),
                            colorIndex = colorIndex,
                            extras = cleanExtras
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = BtnRed),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("ОК", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    // Мини-калькулятор времени смены
    showShiftCalcForIndex?.let { targetIdx ->
        ShiftTimeCalculatorDialog(
            onDismiss = { showShiftCalcForIndex = null },
            onCalculated = { h, m ->
                shifts[targetIdx] = shifts[targetIdx].copy(hours = h, minutes = m)
                showShiftCalcForIndex = null
            }
        )
    }
}

@Composable
fun ShiftTimeCalculatorDialog(onDismiss: () -> Unit, onCalculated: (Int, Int) -> Unit) {
    var startH by remember { mutableStateOf("9") }
    var startM by remember { mutableStateOf("00") }
    var endH by remember { mutableStateOf("18") }
    var endM by remember { mutableStateOf("00") }
    var breakMin by remember { mutableStateOf("60") }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.background(CardDark, RoundedCornerShape(12.dp)).padding(16.dp)
        ) {
            Text("Калькулятор смены", color = TealAccent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text("Начало смены (Ч : М)", color = Color.LightGray, fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = startH, onValueChange = { startH = it }, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Text(" : ", color = Color.White)
                OutlinedTextField(value = startM, onValueChange = { startM = it }, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            Spacer(Modifier.height(8.dp))
            Text("Конец смены (Ч : М)", color = Color.LightGray, fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = endH, onValueChange = { endH = it }, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Text(" : ", color = Color.White)
                OutlinedTextField(value = endM, onValueChange = { endM = it }, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = breakMin,
                onValueChange = { breakMin = it },
                label = { Text("Перерыв (минут)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    val sTotal = (startH.toIntOrNull() ?: 0) * 60 + (startM.toIntOrNull() ?: 0)
                    var eTotal = (endH.toIntOrNull() ?: 0) * 60 + (endM.toIntOrNull() ?: 0)
                    if (eTotal < sTotal) eTotal += 24 * 60 // Ночная смена через полночь
                    val brk = breakMin.toIntOrNull() ?: 0
                    val diff = (eTotal - sTotal - brk).coerceAtLeast(0)
                    onCalculated(diff / 60, diff % 60)
                },
                colors = ButtonDefaults.buttonColors(containerColor = TealAccent),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Применить", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// --- НАСТРОЙКИ ---
@Composable
fun SettingsDialog(settings: AppSettings, onDismiss: () -> Unit, onSave: (AppSettings) -> Unit) {
    var startOnMonday by remember { mutableStateOf(settings.startOnMonday) }
    var calcMode by remember { mutableStateOf(settings.calcMode) }
    var defaultRate by remember { mutableStateOf(settings.defaultRate.toInt().toString()) }
    var fio by remember { mutableStateOf(settings.fio) }
    var position by remember { mutableStateOf(settings.position) }
    var t2 by remember { mutableStateOf(settings.tariffNames[1]) }
    var t3 by remember { mutableStateOf(settings.tariffNames[2]) }
    var t4 by remember { mutableStateOf(settings.tariffNames[3]) }
    val enabledExtras = remember { mutableStateListOf<String>().apply { addAll(settings.enabledExtras) } }
    var showDaysWorked by remember { mutableStateOf(settings.showDaysWorked) }
    var showYearIncome by remember { mutableStateOf(settings.showYearIncome) }
    val reportFields = remember { mutableStateListOf<String>().apply { addAll(settings.reportFields) } }
    var expandReportSection by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .background(CardDark, RoundedCornerShape(14.dp))
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text("Настройки", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(12.dp))

            Text("Первый день недели", color = Color.White, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { startOnMonday = false }) {
                RadioButton(selected = !startOnMonday, onClick = { startOnMonday = false }, colors = RadioButtonDefaults.colors(selectedColor = TealAccent))
                Text("Воскресенье", color = Color.White)
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { startOnMonday = true }) {
                RadioButton(selected = startOnMonday, onClick = { startOnMonday = true }, colors = RadioButtonDefaults.colors(selectedColor = TealAccent))
                Text("Понедельник", color = Color.White)
            }

            Spacer(Modifier.height(10.dp))
            Text("Расчет по", color = Color.White, fontWeight = FontWeight.Bold)
            listOf(0 to "месяцам", 3 to "половина месяца (с 1 по 15, с 16 по 30(31))").forEach { (mode, label) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { calcMode = mode }) {
                    RadioButton(selected = calcMode == mode, onClick = { calcMode = mode }, colors = RadioButtonDefaults.colors(selectedColor = TealAccent))
                    Text(label, color = Color.White, fontSize = 14.sp)
                }
            }

            Spacer(Modifier.height(10.dp))
            OutlinedTextField(value = defaultRate, onValueChange = { defaultRate = it }, label = { Text("Ставка по умолчанию") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = fio, onValueChange = { fio = it }, label = { Text("ФИО") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = position, onValueChange = { position = it }, label = { Text("Должность") }, modifier = Modifier.fillMaxWidth())

            Spacer(Modifier.height(12.dp))
            Text("Изменить названия тарифов", color = Color.White, fontWeight = FontWeight.Bold)
            OutlinedTextField(value = t2, onValueChange = { t2 = it }, label = { Text("ТАРИФ 2") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = t3, onValueChange = { t3 = it }, label = { Text("ТАРИФ 3") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = t4, onValueChange = { t4 = it }, label = { Text("ТАРИФ 4") }, modifier = Modifier.fillMaxWidth())

            Spacer(Modifier.height(12.dp))
            Text("Добавить в карточку дня:", color = Color.White, fontWeight = FontWeight.Bold)
            AllExtraTypes.forEach { item ->
                val checked = enabledExtras.contains(item)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable {
                    if (checked) enabledExtras.remove(item) else enabledExtras.add(item)
                }) {
                    Checkbox(checked = checked, onCheckedChange = { if (it) enabledExtras.add(item) else enabledExtras.remove(item) }, colors = CheckboxDefaults.colors(checkedColor = TealAccent))
                    Text(item, color = Color.White)
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = Color.Gray)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { showDaysWorked = !showDaysWorked }) {
                Checkbox(checked = showDaysWorked, onCheckedChange = { showDaysWorked = it }, colors = CheckboxDefaults.colors(checkedColor = TealAccent))
                Text("Дней отработано", color = Color.White)
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { showYearIncome = !showYearIncome }) {
                Checkbox(checked = showYearIncome, onCheckedChange = { showYearIncome = it }, colors = CheckboxDefaults.colors(checkedColor = TealAccent))
                Text("Доход за год", color = Color.White)
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().clickable { expandReportSection = !expandReportSection }.padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Включить в отчет", color = Color.White, fontWeight = FontWeight.Bold)
                Icon(if (expandReportSection) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, contentDescription = null, tint = TealAccent)
            }

            if (expandReportSection) {
                settings.reportFields.forEach { rf ->
                    val checked = reportFields.contains(rf)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable {
                        if (checked) reportFields.remove(rf) else reportFields.add(rf)
                    }) {
                        Checkbox(checked = checked, onCheckedChange = { if (it) reportFields.add(rf) else reportFields.remove(rf) }, colors = CheckboxDefaults.colors(checkedColor = TealAccent))
                        Text(rf, color = Color.White)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    onSave(
                        settings.copy(
                            startOnMonday = startOnMonday,
                            calcMode = calcMode,
                            defaultRate = defaultRate.toDoubleOrNull() ?: 700.0,
                            fio = fio,
                            position = position,
                            tariffNames = listOf("Основной тариф", t2.ifBlank { "Тариф 2" }, t3.ifBlank { "Тариф 3" }, t4.ifBlank { "Тариф 4" }),
                            enabledExtras = enabledExtras.toList(),
                            showDaysWorked = showDaysWorked,
                            showYearIncome = showYearIncome,
                            reportFields = reportFields.toList()
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = BtnRed),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("ОК", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// --- МАССОВОЕ ЗАПОЛНЕНИЕ ---
@Composable
fun BulkFillDialog(defaultRate: Double, onDismiss: () -> Unit, onApply: (Int, Double, Boolean) -> Unit) {
    var hours by remember { mutableStateOf("8") }
    var rate by remember { mutableStateOf(defaultRate.toInt().toString()) }
    var skipWeekends by remember { mutableStateOf(true) }

    Dialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.background(CardDark, RoundedCornerShape(12.dp)).padding(16.dp)) {
            Text("Заполнить период", color = TealAccent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = hours, onValueChange = { hours = it }, label = { Text("Часов в смену") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = rate, onValueChange = { rate = it }, label = { Text("Ставка за час") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { skipWeekends = !skipWeekends }) {
                Checkbox(checked = skipWeekends, onCheckedChange = { skipWeekends = it }, colors = CheckboxDefaults.colors(checkedColor = TealAccent))
                Text("Пропускать СБ и ВС", color = Color.White)
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { onApply(hours.toIntOrNull() ?: 8, rate.toDoubleOrNull() ?: defaultRate, skipWeekends) },
                colors = ButtonDefaults.buttonColors(containerColor = BtnRed),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Заполнить", color = Color.White)
            }
        }
    }
}

@Composable
fun BulkRateDialog(defaultRate: Double, onDismiss: () -> Unit, onApply: (Double) -> Unit) {
    var rate by remember { mutableStateOf(defaultRate.toInt().toString()) }
    Dialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.background(CardDark, RoundedCornerShape(12.dp)).padding(16.dp)) {
            Text("Изменить ставку за период", color = TealAccent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = rate, onValueChange = { rate = it }, label = { Text("Новая ставка") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { onApply(rate.toDoubleOrNull() ?: defaultRate) },
                colors = ButtonDefaults.buttonColors(containerColor = BtnRed),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Применить", color = Color.White)
            }
        }
    }
}

// --- ОТЧЕТ ---
@Composable
fun ReportDialog(
    periodDates: List<LocalDate>,
    records: Map<String, DayRecord>,
    settings: AppSettings,
    monthTitle: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val reportText = remember(periodDates, records, settings) {
        buildString {
            appendLine("ТАБЕЛЬ УЧЕТА РАБОЧЕГО ВРЕМЕНИ")
            appendLine("Период: $monthTitle (${periodDates.first().dayOfMonth} - ${periodDates.last().dayOfMonth})")
            if (settings.fio.isNotBlank()) appendLine("ФИО: ${settings.fio}")
            if (settings.position.isNotBlank()) appendLine("Должность: ${settings.position}")
            appendLine("--------------------------------")

            var totalH = 0.0
            var totalEarn = 0.0

            periodDates.forEach { date ->
                val rec = records[date.toString()]
                if (rec != null && rec.hasWork()) {
                    totalH += rec.totalHours()
                    totalEarn += rec.totalMoney()
                    val parts = mutableListOf<String>()
                    if ("Часы" in settings.reportFields && rec.totalHours() > 0) {
                        parts.add("${String.format(Locale.US, "%.1f", rec.totalHours())} ч.")
                    }
                    if ("Заработок" in settings.reportFields) {
                        parts.add("${rec.totalMoney().toInt()} руб.")
                    }
                    if (rec.comment.isNotBlank()) parts.add("(${rec.comment})")
                    appendLine("${date.dayOfMonth.toString().padStart(2, '0')}.${date.monthValue.toString().padStart(2, '0')}: ${parts.joinToString(" | ")}")
                }
            }
            appendLine("--------------------------------")
            if ("Всего часов" in settings.reportFields) {
                appendLine("Всего часов: ${String.format(Locale.US, "%.1f", totalH)}")
            }
            if ("Всего доход" in settings.reportFields) {
                appendLine("Всего доход: ${String.format(Locale.US, "%.1f", totalEarn)} руб.")
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.8f)
                .background(CardDark, RoundedCornerShape(14.dp))
                .padding(16.dp)
        ) {
            Text("Итоговый отчет", color = TealAccent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(BgDark, RoundedCornerShape(8.dp))
                    .padding(10.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(reportText, color = Color.White, fontSize = 13.sp)
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    val sendIntent = Intent().apply {
                        action = Intent.ACTION_SEND
                        putExtra(Intent.EXTRA_TEXT, reportText)
                        type = "text/plain"
                    }
                    context.startActivity(Intent.createChooser(sendIntent, "Отправить табель"))
                },
                colors = ButtonDefaults.buttonColors(containerColor = TealAccent),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Share, contentDescription = null, tint = Color.Black)
                Spacer(Modifier.width(8.dp))
                Text("Поделиться / Отправить", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
    }
}
