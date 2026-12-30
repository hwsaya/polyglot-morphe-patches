package icu.nullptr.polyglot.settings

import icu.nullptr.polyglot.captions.TranslationScheduler
import icu.nullptr.polyglot.core.PolyglotCore
import icu.nullptr.polyglot.settings.SettingsOption
import icu.nullptr.polyglot.settings.SettingsOptions

internal object PolyglotSettingsTree {
    fun root(): SettingsScreenNode =
        SettingsScreenNode(
            key = "$ENTRY_KEY.screen",
            title = ENTRY_TITLE,
            children = buildList {
                addAll(CustomSettingsNodes.hookWarningNodes())
                add(
                    SwitchSettingsNode(
                        key = "$ENTRY_KEY.enabled",
                        title = PolyglotCore.res.getString("enable_module"),
                        icon = SettingsIcon.Enable,
                        checked = { PolyglotCore.config.enabled },
                        summary = { SettingsOptions.enabledSummary(PolyglotCore.config.enabled) },
                        onChanged = {
                            PolyglotCore.config.enabled = it
                            TranslationScheduler.onEnabledChanged(it)
                        },
                    ),
                )
                add(CustomSettingsNodes.serviceScreen())
                add(CustomSettingsNodes.translationScreen())
                add(CustomSettingsNodes.cacheUsageScreen())
                add(CustomSettingsNodes.diagnosticsScreen())
            },
        )
}

internal sealed interface SettingsNode {
    val key: String
    val title: CharSequence
    val icon: SettingsIcon?
    val visible: () -> Boolean
}

internal data class SettingsScreenNode(
    override val key: String,
    override val title: CharSequence,
    override val icon: SettingsIcon? = null,
    override val visible: () -> Boolean = { true },
    val summary: (() -> CharSequence)? = null,
    val children: List<SettingsNode>,
) : SettingsNode

internal data class SwitchSettingsNode(
    override val key: String,
    override val title: CharSequence,
    override val icon: SettingsIcon? = null,
    override val visible: () -> Boolean = { true },
    val checked: () -> Boolean,
    val summary: () -> CharSequence,
    val onChanged: (Boolean) -> Unit,
    val syncsScreenInPlace: Boolean = false,
) : SettingsNode

internal data class SelectionSettingsNode(
    override val key: String,
    override val title: CharSequence,
    override val icon: SettingsIcon? = null,
    override val visible: () -> Boolean = { true },
    val options: List<SettingsOption>,
    val selectedValue: () -> String,
    val selectedLabel: () -> CharSequence,
    val onSelected: (String) -> Unit,
) : SettingsNode

internal data class TextSettingsNode(
    override val key: String,
    override val title: CharSequence,
    override val icon: SettingsIcon? = null,
    override val visible: () -> Boolean = { true },
    val inputType: Int,
    val value: () -> String,
    val summary: () -> CharSequence,
    val onSubmitted: (String) -> Unit,
    val multiLine: Boolean = false,
) : SettingsNode

internal data class ActionSettingsNode(
    override val key: String,
    override val title: CharSequence,
    override val icon: SettingsIcon? = null,
    override val visible: () -> Boolean = { true },
    val summary: () -> CharSequence,
    val action: SettingsAction,
) : SettingsNode

internal data class CategorySettingsNode(
    override val key: String,
    override val title: CharSequence,
    override val visible: () -> Boolean = { true },
) : SettingsNode {
    override val icon: SettingsIcon? = null
}

internal enum class SettingsAction {
    TestConnectivity,
    ClearCache,
    ShowTokenUsage,
    ExportLog,
    ClearLog,
    ManagePresets,
    ExportConfig,
    ImportConfig,
    ShowHookStatus,
}

internal fun SettingsNode.summary(): CharSequence? =
    when (this) {
        is SwitchSettingsNode -> summary()
        is SelectionSettingsNode -> selectedLabel()
        is TextSettingsNode -> summary()
        is ActionSettingsNode -> summary()
        is SettingsScreenNode -> summary?.invoke()
        is CategorySettingsNode -> null
    }

internal enum class SettingsIcon(val drawableName: String) {
    Entry("polyglot_outline_translate_24"),
    Enable("polyglot_outline_check_circle_24"),
    Service("polyglot_outline_linked_services_24"),
    Endpoint("polyglot_outline_data_object_24"),
    ApiKey("polyglot_outline_key_24"),
    Model("polyglot_outline_deployed_code_24"),
    NetworkCheck("polyglot_outline_network_check_24"),
    Language("polyglot_outline_language_24"),
    Subtitle("polyglot_outline_closed_caption_24"),
    TranslationMode("polyglot_outline_tune_24"),
    Probe("polyglot_outline_bolt_24"),
    Debounce("polyglot_outline_timer_24"),
    BatchSize("polyglot_outline_view_agenda_24"),
    Prefetch("polyglot_outline_fast_forward_24"),
    Thinking("polyglot_outline_psychology_24"),
    Prompt("polyglot_outline_chat_24"),
    Cache("polyglot_outline_database_24"),
    ClearCache("polyglot_outline_delete_sweep_24"),
    TokenUsage("polyglot_outline_bar_chart_24"),
    DebugLog("polyglot_outline_bug_report_24"),
    ExportLog("polyglot_outline_download_24"),
    ClearLog("polyglot_outline_delete_24"),
    Presets("polyglot_outline_bookmarks_24"),
    Temperature("polyglot_outline_thermostat_24"),
    ExportConfig("polyglot_outline_upload_24"),
    ImportConfig("polyglot_outline_file_open_24"),
    Warning("polyglot_outline_warning_24"),
    Glossary("polyglot_outline_menu_book_24"),
    Budget("polyglot_outline_savings_24"),
    SubtitleStyle("polyglot_outline_format_size_24"),
    Diagnostics("polyglot_outline_build_24"),
    Timeout("polyglot_outline_hourglass_24"),
    Retry("polyglot_outline_refresh_24"),
    WatchPageOnly("polyglot_outline_ondemand_video_24"),
}
