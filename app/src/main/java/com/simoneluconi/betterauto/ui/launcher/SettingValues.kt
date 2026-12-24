package com.simoneluconi.betterauto.ui.launcher

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.simoneluconi.betterauto.R
import com.simoneluconi.betterauto.settings.AppLocales
import com.simoneluconi.betterauto.settings.ChoiceSetting
import com.simoneluconi.betterauto.settings.LauncherSettings
import com.simoneluconi.betterauto.settings.SettingItem
import com.simoneluconi.betterauto.settings.SettingOption
import com.simoneluconi.betterauto.settings.SettingsCatalog
import com.simoneluconi.betterauto.settings.SettingsCategory
import com.simoneluconi.betterauto.settings.SettingsSurface
import com.simoneluconi.betterauto.ui.LocalFormatLocale
import java.time.format.DateTimeFormatter

/** A setting's current value in words. */
@Composable
fun settingValue(item: SettingItem, settings: LauncherSettings): String? = when (item) {
    is ChoiceSetting<*> -> choiceValue(item, settings)
    else -> null
}

@Composable
private fun <T> choiceValue(item: ChoiceSetting<T>, settings: LauncherSettings): String? {
    val value by item.state(settings).collectAsStateWithLifecycle()
    return item.options.firstOrNull { it.value == value }?.let { optionLabel(it) }
}

/** An option's words, or its time of day as the clocks show it (24 or 12 hours, by the formats setting). */
@Composable
fun optionLabel(option: SettingOption<*>): String {
    val time = option.time ?: return stringResource(option.label)
    val locale = LocalFormatLocale.current
    val pattern = if (AppLocales.is24Hours(LocalContext.current, locale)) "H:mm" else "h:mm a"
    return time.format(DateTimeFormatter.ofPattern(pattern, locale))
}

/** The phone's summary line under a settings category. */
@Composable
fun categorySummary(category: SettingsCategory, settings: LauncherSettings, extra: List<String> = emptyList()): String {
    val parts = category.summaryKeys.mapNotNull { key ->
        val item = SettingsCatalog.all.firstOrNull { it.key == key && SettingsSurface.PHONE in it.surfaces } ?: return@mapNotNull null
        val value = settingValue(item, settings) ?: return@mapNotNull null
        if (item is ChoiceSetting<*>) stringResource(R.string.settings_option, stringResource(item.title), value) else value
    }
    return (parts + extra).joinToString(" · ")
}

@Composable
fun settingNote(item: SettingItem, settings: LauncherSettings): String? = null
