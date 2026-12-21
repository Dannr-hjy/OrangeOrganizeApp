package com.dannr.chengzikb.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dannr.chengzikb.OrangeApp
import com.dannr.chengzikb.data.model.DayOverride
import com.dannr.chengzikb.domain.DayPlan
import com.dannr.chengzikb.domain.DayPlanIndex
import com.dannr.chengzikb.domain.DayVariants
import com.dannr.chengzikb.domain.HolidayScheme
import com.dannr.chengzikb.domain.HolidaySchemes
import com.dannr.chengzikb.domain.WeekMath
import com.dannr.chengzikb.domain.WeekView
import com.dannr.chengzikb.domain.toPlan
import com.dannr.chengzikb.ui.day.DayOverrideDialog
import java.time.LocalDate
import kotlinx.coroutines.launch

/**
 * 节假日调休：列出内置方案的放假区间与补课日，并允许把任意一天改掉。
 * 改动落在 [DayOverride] 上（只存手动改过的日期），内置方案本身不可编辑。
 */
@Composable
fun HolidaySchemeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as OrangeApp
    val settings by app.container.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = null)
    val overrides by app.container.dayOverrideRepository.overrides
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val courses by app.container.courseRepository.allCourses.collectAsStateWithLifecycle(initialValue = emptyList())
    val sessions by app.container.courseRepository.allSessions.collectAsStateWithLifecycle(initialValue = emptyList())
    val periods by app.container.periodRepository.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()

    var editing by remember { mutableStateOf<LocalDate?>(null) }
    var expandedYears by remember { mutableStateOf(setOf(LocalDate.now().year)) }
    val autoEnabled = settings?.autoHoliday == true
    val totalWeeks = settings?.totalWeeks ?: 0
    val termStartMonday = settings?.let { LocalDate.ofEpochDay(it.termStartEpochDay) }
    val variants = remember(courses, sessions, periods, totalWeeks) {
        if (totalWeeks > 0) DayVariants.allFor(WeekView.occurrences(courses, sessions), totalWeeks, periods)
        else emptyMap()
    }
    // 本页恒按「自动开启」求值（展示方案本身）；变体表 + 学期起止让补课日算出「复制哪一周的课表」
    val planIndex = remember(overrides, variants, termStartMonday, totalWeeks) {
        DayPlanIndex.of(overrides, autoEnabled = true, variants, termStartMonday, totalWeeks)
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
            Text("节假日调休", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("自动套用节假日调休", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (autoEnabled) "放假当天不排课，补课日按对应星期的课表上课" else "已关闭，下面仅作参考",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = autoEnabled,
                        onCheckedChange = { on ->
                            settings?.let { s ->
                                scope.launch { app.container.settingsRepository.save(s.copy(autoHoliday = on)) }
                            }
                        },
                    )
                }
            }

            HolidaySchemes.ALL.forEach { scheme ->
                SchemeSection(
                    scheme = scheme,
                    expanded = scheme.year in expandedYears,
                    autoEnabled = autoEnabled,
                    overrides = overrides,
                    planIndex = planIndex,
                    onToggle = {
                        expandedYears = if (scheme.year in expandedYears) expandedYears - scheme.year
                        else expandedYears + scheme.year
                    },
                    onEdit = { editing = it },
                )
            }

            Text(
                "补班日默认课表星期仅供参考，可点日期修改；手动设置始终优先。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp, bottom = 24.dp),
            )
        }
    }

    editing?.let { date ->
        DayOverrideDialog(
            date = date,
            current = overrides.firstOrNull { it.dateEpochDay == date.toEpochDay() },
            autoPlan = planIndex.autoOnly(date),
            variantsFor = { d -> variants[d].orEmpty() },
            dateWeek = termStartMonday?.let { WeekMath.weekIndexOf(date, it) } ?: 0,
            onConfirm = { row ->
                scope.launch { app.container.dayOverrideRepository.set(date, row) }
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun SchemeSection(
    scheme: HolidayScheme,
    expanded: Boolean,
    autoEnabled: Boolean,
    overrides: List<DayOverride>,
    planIndex: DayPlanIndex,
    onToggle: () -> Unit,
    onEdit: (LocalDate) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("${scheme.year} 年调休安排", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${scheme.holidays.size} 个假期 · ${scheme.makeupDays.size} 个补班日",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    if (expanded) "⌃" else "⌄",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    Text("放假", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
                    scheme.holidays.forEachIndexed { i, h ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(h.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text(
                                "${WeekMath.shortDate(h.start)} - ${WeekMath.shortDate(h.endInclusive)}  ${h.days}天",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (i != scheme.holidays.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        }
                    }
                    Text("补班（点击可调整课表星期）", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                    scheme.makeupDays.forEachIndexed { i, m ->
                        val realDay = WeekMath.dayIndexOf(m.date)
                        val manual = overrides.firstOrNull { it.dateEpochDay == m.date.toEpochDay() }
                        // 本页展示方案本身；手动覆盖优先，开关状态通过颜色体现。
                        val effective = manual?.toPlan() ?: planIndex.autoOnly(m.date)
                        val inEffect = manual != null || autoEnabled
                        val effectText = when (effective) {
                            is DayPlan.Rest -> "休息"
                            is DayPlan.Follow -> buildString {
                                append("→ 按${WeekMath.weekdayName(effective.dayOfWeek)}课表")
                                effective.sourceWeek?.let { w ->
                                    planIndex.variantsFor(effective.dayOfWeek).firstOrNull { w in it.weeks }
                                        ?.let { append("（${it.label}）") }
                                }
                            }
                        }
                        val effectColor = if (inEffect) MaterialTheme.colorScheme.tertiary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                        Surface(
                            onClick = { onEdit(m.date) },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        ) {
                            Row(Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("${WeekMath.shortDate(m.date)} ${WeekMath.weekdayName(realDay)}", style = MaterialTheme.typography.bodyMedium)
                                    if (manual != null) Text("已手动修改", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                                }
                                Text(effectText, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = effectColor)
                                Text("  ›", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (i != scheme.makeupDays.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                    }
                }
            }
        }
    }
}
