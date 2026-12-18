package dev.diego.expanda.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.ColorSchemeMode
import dev.diego.expanda.data.ThemeMode
import dev.diego.expanda.ui.MainUiState
import dev.diego.expanda.ui.MainViewModel

/** Appearance: colour source, custom colour, text size, and light/dark mode. */
@Composable
fun AppearanceSettingsPage(state: MainUiState, viewModel: MainViewModel) {
    val colorLabels = ColorSchemeMode.entries.associateWith { stringResource(it.labelRes()) }
    val themeLabels = ThemeMode.entries.associateWith { stringResource(it.labelRes()) }

    ChoiceChips(
        title = stringResource(R.string.ui_color_scheme),
        options = ColorSchemeMode.entries,
        selected = state.settings.colorSchemeMode,
        label = { colorLabels.getValue(it) },
        onSelected = viewModel::setColorScheme,
    )
    if (state.settings.colorSchemeMode == ColorSchemeMode.CUSTOM) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            Text(
                stringResource(R.string.ui_custom_color),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ColorPickerWheel(state.settings.customColor, viewModel::setCustomColor)
        }
    }
    SettingsDivider()
    TextScaleSetting(
        value = state.settings.textScale,
        onValueChanged = viewModel::setTextScale,
    )
    SettingsDivider()
    ChoiceChips(
        title = stringResource(R.string.ui_theme_mode),
        options = ThemeMode.entries,
        selected = state.settings.themeMode,
        label = { themeLabels.getValue(it) },
        onSelected = viewModel::setTheme,
    )
}

private fun ColorSchemeMode.labelRes(): Int = when (this) {
    ColorSchemeMode.WALLPAPER -> R.string.ui_scheme_wallpaper
    ColorSchemeMode.DEFAULT -> R.string.ui_scheme_default
    ColorSchemeMode.CUSTOM -> R.string.ui_scheme_custom
}

private fun ThemeMode.labelRes(): Int = when (this) {
    ThemeMode.SYSTEM -> R.string.ui_theme_system
    ThemeMode.LIGHT -> R.string.ui_theme_light
    ThemeMode.DARK -> R.string.ui_theme_dark
    ThemeMode.AMOLED -> R.string.ui_theme_amoled
}
