package icu.nullptr.polyglot.settings

import icu.nullptr.polyglot.core.ConfigManager
import icu.nullptr.polyglot.core.PolyglotCore

object SettingsOptions {

    val providers = listOf(
        SettingsOption(ConfigManager.PROVIDER_GOOGLE, "Google Translate"),
        SettingsOption(ConfigManager.PROVIDER_MICROSOFT, "Microsoft Translator"),
        SettingsOption(ConfigManager.PROVIDER_OPENAI, "OpenAI compatible"),
    )

    val targetLanguages = listOf(
        SettingsOption("en", "English"),
        SettingsOption("zh-Hans", "Chinese (Simplified)"),
        SettingsOption("zh-Hant", "Chinese (Traditional)"),
        SettingsOption("ja", "Japanese"),
        SettingsOption("ko", "Korean"),
        SettingsOption("es", "Spanish"),
        SettingsOption("fr", "French"),
        SettingsOption("de", "German"),
        SettingsOption("ru", "Russian"),
    )

    val subtitleMode = listOf(
        SettingsOption(ConfigManager.SUBTITLE_ORIGINAL_FIRST, PolyglotCore.res.getString("subtitle_mode_original_first")),
        SettingsOption(ConfigManager.SUBTITLE_TRANSLATION_FIRST, PolyglotCore.res.getString("subtitle_mode_translation_first")),
        SettingsOption(ConfigManager.SUBTITLE_TRANSLATION_ONLY, PolyglotCore.res.getString("subtitle_mode_translation_only"))
    )

    fun enabledSummary(enabled: Boolean): String =
        if (enabled) PolyglotCore.res.getString("enabled")
        else PolyglotCore.res.getString("disabled")

    fun providerLabel(value: String): String =
        providers.firstOrNull { it.value == value }?.label ?: value

    fun languageLabel(value: String): String =
        targetLanguages.firstOrNull { it.value == value }?.label ?: value

    fun subtitleModeLabel(value: String): String =
        subtitleMode.firstOrNull { it.value == value }?.label ?: value

    fun textOrNotSet(value: String): String =
        value.ifBlank { PolyglotCore.res.getString("not_set") }

    fun secretSummary(value: String): String =
        if (value.isBlank()) PolyglotCore.res.getString("not_set") else "********"
}

data class SettingsOption(
    val value: String,
    val label: String,
)
