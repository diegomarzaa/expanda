package dev.diego.expanda.ui.variables

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.engine.DateFormatMapper
import dev.diego.expanda.engine.DateOffsetUnit
import dev.diego.expanda.engine.DatePreset
import dev.diego.expanda.engine.DateSpec
import dev.diego.expanda.engine.VariableDraft
import dev.diego.expanda.engine.formatOffsetAmount
import dev.diego.expanda.engine.offsetSecondsOf
import dev.diego.expanda.engine.preferredOffsetUnit
import dev.diego.expanda.engine.sanitizeOffsetInput
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale

private const val DAY_SECONDS = 86_400L
private const val WEEK_SECONDS = 7L * DAY_SECONDS

@Composable
internal fun DateBody(draft: VariableDraft, onChange: (VariableDraft) -> Unit) {
    val spec = draft.dateSpec
    val preset = DatePreset.of(spec)

    SectionTitle(stringResource(R.string.editor_date_when))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(DatePreset.entries) { item ->
            FilterChip(
                selected = preset == item,
                onClick = {
                    onChange(draft.copy(dateSpec = DatePreset.spec(item, amountFor(item, spec), weekdayFor(spec))))
                },
                label = { Text(presetLabel(item)) },
            )
        }
    }

    if (preset == DatePreset.IN_DAYS || preset == DatePreset.IN_WEEKS) {
        LongField(
            label = stringResource(
                if (preset == DatePreset.IN_WEEKS) R.string.editor_date_amount_weeks else R.string.editor_date_amount_days,
            ),
            value = amountFor(preset, spec),
            onValue = { amount ->
                onChange(draft.copy(dateSpec = DatePreset.spec(preset, amount)))
            },
            modifier = Modifier.fillMaxWidth(),
            allowNegative = true,
        )
    }

    if (preset == DatePreset.NEXT_WEEKDAY) {
        SectionTitle(stringResource(R.string.editor_date_weekday))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(DayOfWeek.entries) { day ->
                FilterChip(
                    selected = spec.nextWeekday == day,
                    onClick = { onChange(draft.copy(dateSpec = DateSpec(nextWeekday = day))) },
                    label = { Text(day.getDisplayName(TextStyle.SHORT, androidx.compose.ui.platform.LocalConfiguration.current.locales[0])) },
                )
            }
        }
    }

    SectionTitle(stringResource(R.string.editor_date_format))
    DateFormatPicker(
        format = draft.dateFormat,
        locale = draft.dateLocale,
        timezone = draft.dateTimezone,
        onFormatChanged = { onChange(draft.copy(dateFormat = it)) },
    )

    var advancedOpen by remember { mutableStateOf(false) }
    TextButton(onClick = { advancedOpen = !advancedOpen }) {
        Text(stringResource(if (advancedOpen) R.string.editor_date_less else R.string.editor_date_more))
    }
    if (advancedOpen) {
        ExactOffsetRow(spec = spec, onSpecChanged = { onChange(draft.copy(dateSpec = it)) })
        OutlinedTextField(
            value = draft.dateLocale,
            onValueChange = { onChange(draft.copy(dateLocale = it)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.editor_date_locale)) },
            supportingText = { HelperText(stringResource(R.string.editor_date_locale_help)) },
            singleLine = true,
        )
        val zoneValid = draft.dateTimezone.isBlank() ||
            runCatching { ZoneId.of(draft.dateTimezone.trim()) }.isSuccess
        OutlinedTextField(
            value = draft.dateTimezone,
            onValueChange = { onChange(draft.copy(dateTimezone = it)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.editor_date_timezone)) },
            supportingText = {
                HelperText(
                    stringResource(
                        if (zoneValid) R.string.editor_date_timezone_help else R.string.editor_date_timezone_invalid,
                    ),
                )
            },
            isError = !zoneValid,
            singleLine = true,
        )
    }
}

private fun amountFor(preset: DatePreset, spec: DateSpec): Long = when (preset) {
    DatePreset.IN_WEEKS -> (spec.offsetSeconds / WEEK_SECONDS).takeIf { it > 0L } ?: 1L
    else -> (spec.offsetSeconds / DAY_SECONDS).takeIf { it > 0L } ?: 1L
}

private fun weekdayFor(spec: DateSpec): DayOfWeek = spec.nextWeekday ?: DayOfWeek.MONDAY

@Composable
private fun presetLabel(preset: DatePreset): String = stringResource(
    when (preset) {
        DatePreset.TODAY -> R.string.editor_date_today
        DatePreset.TOMORROW -> R.string.editor_date_tomorrow
        DatePreset.YESTERDAY -> R.string.editor_date_yesterday
        DatePreset.IN_DAYS -> R.string.editor_date_in_days
        DatePreset.IN_WEEKS -> R.string.editor_date_in_weeks
        DatePreset.NEXT_WEEKDAY -> R.string.editor_date_next_weekday
        DatePreset.MONTH_START -> R.string.editor_date_month_start
        DatePreset.MONTH_END -> R.string.editor_date_month_end
    },
)

@Composable
private fun presetFormatLabel(id: String): String = stringResource(
    when (id) {
        "iso" -> R.string.editor_date_fmt_iso
        "local_short" -> R.string.editor_date_fmt_local_short
        "local_long" -> R.string.editor_date_fmt_local_long
        "time_24" -> R.string.editor_date_fmt_time_24
        "time_12" -> R.string.editor_date_fmt_time_12
        "iso_datetime" -> R.string.editor_date_fmt_datetime
        "weekday_date" -> R.string.editor_date_fmt_weekday
        else -> R.string.editor_date_fmt_custom
    },
)

@Composable
private fun DateFormatPicker(
    format: String,
    locale: String,
    timezone: String,
    onFormatChanged: (String) -> Unit,
) {
    val presets = remember { DateFormatMapper.presetsForLocale() }
    val zone = remember(timezone) {
        runCatching { ZoneId.of(timezone.trim()) }.getOrElse { ZoneId.systemDefault() }
    }
    val parsedLocale = remember(locale) { DateFormatMapper.parsePosixLocale(locale) }
    val now = ZonedDateTime.now(zone)
    val matching = presets.firstOrNull { it.strftimeFormat == format }
    var customMode by remember(matching) { mutableStateOf(matching == null) }
    var menuOpen by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (customMode) stringResource(R.string.editor_date_fmt_custom)
                    else presetFormatLabel(matching?.id.orEmpty()),
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                presets.forEach { preset ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(presetFormatLabel(preset.id))
                                HelperText(DateFormatMapper.format(now, preset.strftimeFormat, parsedLocale))
                            }
                        },
                        onClick = {
                            customMode = false
                            onFormatChanged(preset.strftimeFormat)
                            menuOpen = false
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.editor_date_fmt_custom)) },
                    onClick = {
                        customMode = true
                        menuOpen = false
                    },
                )
            }
        }
        if (customMode) {
            OutlinedTextField(
                value = format,
                onValueChange = onFormatChanged,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.editor_date_fmt_field)) },
                supportingText = { HelperText(stringResource(R.string.editor_date_fmt_help)) },
                singleLine = true,
            )
        }
    }
}

@Composable
private fun ExactOffsetRow(spec: DateSpec, onSpecChanged: (DateSpec) -> Unit) {
    var unit by remember { mutableStateOf(preferredOffsetUnit(spec.offsetSeconds)) }
    var amount by remember { mutableStateOf(formatOffsetAmount(spec.offsetSeconds, unit)) }
    // Follow presets clicked elsewhere, but never reformat what the user is typing.
    LaunchedEffect(spec.offsetSeconds) {
        if (offsetSecondsOf(amount, unit) != spec.offsetSeconds) {
            amount = formatOffsetAmount(spec.offsetSeconds, unit)
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.editor_date_exact))
        OutlinedTextField(
            value = amount,
            onValueChange = { raw ->
                amount = sanitizeOffsetInput(raw)
                onSpecChanged(spec.copy(offsetSeconds = offsetSecondsOf(amount, unit)))
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.editor_date_exact_amount)) },
            supportingText = { HelperText(stringResource(R.string.editor_date_exact_help)) },
            singleLine = true,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(DateOffsetUnit.entries) { item ->
                FilterChip(
                    selected = unit == item,
                    onClick = {
                        val seconds = offsetSecondsOf(amount, unit)
                        unit = item
                        amount = formatOffsetAmount(seconds, item)
                        onSpecChanged(spec.copy(offsetSeconds = seconds))
                    },
                    label = { Text(unitLabel(item)) },
                )
            }
        }
    }
}

@Composable
private fun unitLabel(unit: DateOffsetUnit): String = stringResource(
    when (unit) {
        DateOffsetUnit.DAYS -> R.string.editor_date_unit_days
        DateOffsetUnit.HOURS -> R.string.editor_date_unit_hours
        DateOffsetUnit.MINUTES -> R.string.editor_date_unit_minutes
        DateOffsetUnit.SECONDS -> R.string.editor_date_unit_seconds
    },
)
