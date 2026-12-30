package icu.nullptr.polyglot.settings

import android.text.InputType
import icu.nullptr.polyglot.captions.CaptionLanguageState
import icu.nullptr.polyglot.captions.PlayerModeGuard
import icu.nullptr.polyglot.captions.TranslationScheduler
import icu.nullptr.polyglot.core.ConfigManager
import icu.nullptr.polyglot.core.PolyglotCore
import icu.nullptr.polyglot.settings.PromptSettings
import icu.nullptr.polyglot.settings.SettingsOptions
import icu.nullptr.polyglot.translate.TranslationCache
import icu.nullptr.polyglot.util.DegradeNotifier
import icu.nullptr.polyglot.util.FileLogger
import icu.nullptr.polyglot.util.HookStatus
import icu.nullptr.polyglot.captions.CaptionPipeline

internal object CustomSettingsNodes {
    private const val MULTILINE_INPUT_TYPE =
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    private const val DECIMAL_INPUT_TYPE =
        InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
    private const val INTEGER_INPUT_TYPE = InputType.TYPE_CLASS_NUMBER
    private val skipLanguagesSplitRegex = Regex("[,;，、\\s]+")

    private fun isOpenAi(): Boolean =
        PolyglotCore.config.provider == ConfigManager.PROVIDER_OPENAI

    private fun isBatchContextMode(): Boolean =
        isOpenAi() && PolyglotCore.config.openAiTranslationMode == ConfigManager.TRANSLATION_MODE_BATCH_CONTEXT

    private fun isSingleLineMode(): Boolean =
        isOpenAi() && PolyglotCore.config.openAiTranslationMode == ConfigManager.TRANSLATION_MODE_SINGLE_LINE

    fun hookWarningNodes(): List<SettingsNode> =
        listOf(
            ActionSettingsNode(
                key = "$ENTRY_KEY.hook_status_warning",
                title = PolyglotCore.res.getString("hook_status_warning_title"),
                icon = SettingsIcon.Warning,
                visible = { HookStatus.hasFailures() },
                summary = { HookStatus.warningSummary() },
                action = SettingsAction.ShowHookStatus,
            ),
        )

    fun serviceScreen(): SettingsScreenNode =
        SettingsScreenNode(
            key = "$ENTRY_KEY.screen_service",
            title = PolyglotCore.res.getString("screen_service_title"),
            icon = SettingsIcon.Service,
            summary = { PromptSettings.serviceScreenSummary() },
            children = listOf(
                SelectionSettingsNode(
                    key = "$ENTRY_KEY.provider",
                    title = PolyglotCore.res.getString("translation_service"),
                    icon = SettingsIcon.Service,
                    options = SettingsOptions.providers,
                    selectedValue = { PolyglotCore.config.provider },
                    selectedLabel = { SettingsOptions.providerLabel(PolyglotCore.config.provider) },
                    onSelected = {
                        PolyglotCore.config.provider = it
                        TranslationScheduler.onConfigChanged()
                    },
                ),
                TextSettingsNode(
                    key = "$ENTRY_KEY.microsoft_endpoint",
                    title = PolyglotCore.res.getString("microsoft_endpoint"),
                    icon = SettingsIcon.Endpoint,
                    visible = { PolyglotCore.config.provider == ConfigManager.PROVIDER_MICROSOFT },
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
                    value = { PolyglotCore.config.microsoftEndpoint },
                    summary = { SettingsOptions.textOrNotSet(PolyglotCore.config.microsoftEndpoint) },
                    onSubmitted = {
                        PolyglotCore.config.microsoftEndpoint = it.trim()
                        TranslationScheduler.onConfigChanged()
                    },
                ),
                TextSettingsNode(
                    key = "$ENTRY_KEY.microsoft_api_key",
                    title = PolyglotCore.res.getString("microsoft_api_key"),
                    icon = SettingsIcon.ApiKey,
                    visible = { PolyglotCore.config.provider == ConfigManager.PROVIDER_MICROSOFT },
                    inputType = InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
                        InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                    value = { PolyglotCore.config.microsoftApiKey },
                    summary = { SettingsOptions.secretSummary(PolyglotCore.config.microsoftApiKey) },
                    onSubmitted = {
                        PolyglotCore.config.microsoftApiKey = it.trim()
                        TranslationScheduler.onConfigChanged()
                    },
                ),
                TextSettingsNode(
                    key = "$ENTRY_KEY.microsoft_region",
                    title = PolyglotCore.res.getString("microsoft_region"),
                    icon = SettingsIcon.Language,
                    visible = { PolyglotCore.config.provider == ConfigManager.PROVIDER_MICROSOFT },
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                    value = { PolyglotCore.config.microsoftRegion },
                    summary = { SettingsOptions.textOrNotSet(PolyglotCore.config.microsoftRegion) },
                    onSubmitted = {
                        PolyglotCore.config.microsoftRegion = it.trim()
                        TranslationScheduler.onConfigChanged()
                    },
                ),
                TextSettingsNode(
                    key = "$ENTRY_KEY.openai_endpoint",
                    title = PolyglotCore.res.getString("openai_endpoint"),
                    icon = SettingsIcon.Endpoint,
                    visible = ::isOpenAi,
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
                    value = { PolyglotCore.config.openAiEndpoint },
                    summary = { SettingsOptions.textOrNotSet(PolyglotCore.config.openAiEndpoint) },
                    onSubmitted = {
                        PolyglotCore.config.openAiEndpoint = it.trim()
                        TranslationScheduler.onConfigChanged()
                    },
                ),
                TextSettingsNode(
                    key = "$ENTRY_KEY.openai_api_key",
                    title = PolyglotCore.res.getString("openai_api_key"),
                    icon = SettingsIcon.ApiKey,
                    visible = ::isOpenAi,
                    inputType = InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
                        InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                    value = { PolyglotCore.config.openAiApiKey },
                    summary = { SettingsOptions.secretSummary(PolyglotCore.config.openAiApiKey) },
                    onSubmitted = {
                        PolyglotCore.config.openAiApiKey = it.trim()
                        TranslationScheduler.onConfigChanged()
                    },
                ),
                TextSettingsNode(
                    key = "$ENTRY_KEY.openai_model",
                    title = PolyglotCore.res.getString("openai_model"),
                    icon = SettingsIcon.Model,
                    visible = ::isOpenAi,
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                    value = { PolyglotCore.config.openAiModel },
                    summary = { SettingsOptions.textOrNotSet(PolyglotCore.config.openAiModel) },
                    onSubmitted = {
                        PolyglotCore.config.openAiModel = it.trim()
                        TranslationScheduler.onConfigChanged()
                    },
                ),
                ActionSettingsNode(
                    key = "$ENTRY_KEY.openai_presets",
                    title = PolyglotCore.res.getString("openai_presets_title"),
                    icon = SettingsIcon.Presets,
                    visible = ::isOpenAi,
                    summary = { PromptSettings.presetsSummary() },
                    action = SettingsAction.ManagePresets,
                ),
                ActionSettingsNode(
                    key = "$ENTRY_KEY.test_connectivity",
                    title = PolyglotCore.res.getString("test_connectivity"),
                    icon = SettingsIcon.NetworkCheck,
                    summary = { PolyglotCore.res.getString("test_connectivity_summary") },
                    action = SettingsAction.TestConnectivity,
                ),
                SelectionSettingsNode(
                    key = "$ENTRY_KEY.request_timeout_ms",
                    title = PolyglotCore.res.getString("request_timeout_title"),
                    icon = SettingsIcon.Timeout,
                    options = PromptSettings.requestTimeoutOptions(),
                    selectedValue = { PolyglotCore.config.requestTimeoutMs.toString() },
                    selectedLabel = {
                        PromptSettings.labelFor(
                            PromptSettings.requestTimeoutOptions(),
                            PolyglotCore.config.requestTimeoutMs.toString(),
                        )
                    },
                    onSelected = { value ->
                        value.toIntOrNull()?.let { PolyglotCore.config.requestTimeoutMs = it }
                    },
                ),
                SelectionSettingsNode(
                    key = "$ENTRY_KEY.max_retries",
                    title = PolyglotCore.res.getString("max_retries_title"),
                    icon = SettingsIcon.Retry,
                    options = PromptSettings.maxRetriesOptions(),
                    selectedValue = { PolyglotCore.config.maxRetries.toString() },
                    selectedLabel = {
                        PromptSettings.labelFor(
                            PromptSettings.maxRetriesOptions(),
                            PolyglotCore.config.maxRetries.toString(),
                        )
                    },
                    onSelected = { value ->
                        value.toIntOrNull()?.let { PolyglotCore.config.maxRetries = it }
                    },
                ),
            ),
        )

    fun translationScreen(): SettingsScreenNode =
        SettingsScreenNode(
            key = "$ENTRY_KEY.screen_translation",
            title = PolyglotCore.res.getString("screen_translation_title"),
            icon = SettingsIcon.TranslationMode,
            summary = { PromptSettings.translationScreenSummary() },
            children = listOf(
                CategorySettingsNode(
                    key = "$ENTRY_KEY.cat_translation_display",
                    title = PolyglotCore.res.getString("category_translation_display"),
                ),
                SelectionSettingsNode(
                    key = "$ENTRY_KEY.target_language",
                    title = PolyglotCore.res.getString("target_language"),
                    icon = SettingsIcon.Language,
                    options = SettingsOptions.targetLanguages,
                    selectedValue = { PolyglotCore.config.targetLanguage },
                    selectedLabel = { SettingsOptions.languageLabel(PolyglotCore.config.targetLanguage) },
                    onSelected = {
                        PolyglotCore.config.targetLanguage = it
                        TranslationScheduler.onConfigChanged()
                    },
                ),
                TextSettingsNode(
                    key = "$ENTRY_KEY.skip_languages",
                    title = PolyglotCore.res.getString("skip_languages"),
                    icon = SettingsIcon.Language,
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                    value = { PolyglotCore.config.skipLanguages },
                    summary = {
                        PolyglotCore.config.skipLanguages.ifBlank {
                            PolyglotCore.res.getString("skip_languages_empty")
                        }
                    },
                    onSubmitted = { raw ->
                        val valid = LinkedHashSet<String>()
                        val invalid = ArrayList<String>()
                        for (token in raw.split(skipLanguagesSplitRegex)) {
                            val trimmed = token.trim()
                            if (trimmed.isEmpty()) continue
                            val normalized = CaptionLanguageState.normalizeLanguageCode(trimmed)
                            if (normalized != null) {
                                valid.add(normalized)
                            } else {
                                invalid.add(trimmed)
                            }
                        }
                        PolyglotCore.config.skipLanguages = valid.joinToString(", ")
                        if (invalid.isNotEmpty()) {
                            DegradeNotifier.notifyInvalidLanguageCodes(invalid.joinToString(", "))
                        }
                    },
                ),
                SelectionSettingsNode(
                    key = "$ENTRY_KEY.subtitle_mode",
                    title = PolyglotCore.res.getString("subtitle_mode"),
                    icon = SettingsIcon.Subtitle,
                    options = SettingsOptions.subtitleMode,
                    selectedValue = { PolyglotCore.config.subtitleMode },
                    selectedLabel = { SettingsOptions.subtitleModeLabel(PolyglotCore.config.subtitleMode) },
                    onSelected = {
                        PolyglotCore.config.subtitleMode = it
                        CaptionPipeline.reapplyVisibleStyle()
                    },
                ),
                SwitchSettingsNode(
                    key = "$ENTRY_KEY.bilingual_style_enabled",
                    title = PolyglotCore.res.getString("bilingual_style_enabled"),
                    icon = SettingsIcon.SubtitleStyle,
                    visible = { PolyglotCore.config.subtitleMode != ConfigManager.SUBTITLE_TRANSLATION_ONLY },
                    checked = { PolyglotCore.config.bilingualStyleEnabled },
                    summary = {
                        if (PolyglotCore.config.bilingualStyleEnabled) {
                            PolyglotCore.res.getString("bilingual_style_enabled_summary")
                        } else {
                            PolyglotCore.res.getString("disabled")
                        }
                    },
                    onChanged = {
                        PolyglotCore.config.bilingualStyleEnabled = it
                        CaptionPipeline.reapplyVisibleStyle()
                    },
                ),
                SwitchSettingsNode(
                    key = "$ENTRY_KEY.subtitle_center_align_enabled",
                    title = PolyglotCore.res.getString("subtitle_center_align_enabled"),
                    icon = SettingsIcon.SubtitleStyle,
                    checked = { PolyglotCore.config.subtitleCenterAlignEnabled },
                    summary = {
                        if (PolyglotCore.config.subtitleCenterAlignEnabled) {
                            PolyglotCore.res.getString("subtitle_center_align_enabled_summary")
                        } else {
                            PolyglotCore.res.getString("disabled")
                        }
                    },
                    onChanged = {
                        PolyglotCore.config.subtitleCenterAlignEnabled = it
                        CaptionPipeline.reapplyVisibleStyle()
                    },
                ),
                SwitchSettingsNode(
                    key = "$ENTRY_KEY.watch_page_only_enabled",
                    title = PolyglotCore.res.getString("watch_page_only_enabled"),
                    icon = SettingsIcon.WatchPageOnly,
                    checked = { PolyglotCore.config.watchPageOnlyEnabled },
                    summary = {
                        if (PolyglotCore.config.watchPageOnlyEnabled) {
                            PolyglotCore.res.getString("watch_page_only_enabled_summary")
                        } else {
                            PolyglotCore.res.getString("disabled")
                        }
                    },
                    onChanged = {
                        PolyglotCore.config.watchPageOnlyEnabled = it
                        PlayerModeGuard.onSettingChanged(it)
                        CaptionPipeline.reapplyVisibleStyle()
                    },
                ),
                CategorySettingsNode(
                    key = "$ENTRY_KEY.cat_translation_batch",
                    title = PolyglotCore.res.getString("category_translation_batch"),
                    visible = ::isOpenAi,
                ),
                SelectionSettingsNode(
                    key = "$ENTRY_KEY.openai_translation_mode",
                    title = PolyglotCore.res.getString("openai_translation_mode"),
                    icon = SettingsIcon.TranslationMode,
                    visible = ::isOpenAi,
                    options = PromptSettings.translationModeOptions(),
                    selectedValue = { PolyglotCore.config.openAiTranslationMode },
                    selectedLabel = {
                        PromptSettings.labelFor(
                            PromptSettings.translationModeOptions(),
                            PolyglotCore.config.openAiTranslationMode,
                        )
                    },
                    onSelected = {
                        PolyglotCore.config.openAiTranslationMode = it
                        TranslationScheduler.onConfigChanged()
                    },
                ),
                SelectionSettingsNode(
                    key = "$ENTRY_KEY.probe_lines",
                    title = PolyglotCore.res.getString("probe_lines"),
                    icon = SettingsIcon.Probe,
                    visible = ::isBatchContextMode,
                    options = PromptSettings.probeLinesOptions(),
                    selectedValue = { PolyglotCore.config.probeLines.toString() },
                    selectedLabel = {
                        PromptSettings.labelFor(
                            PromptSettings.probeLinesOptions(),
                            PolyglotCore.config.probeLines.toString(),
                        )
                    },
                    onSelected = { value ->
                        value.toIntOrNull()?.let { PolyglotCore.config.probeLines = it }
                    },
                ),
                SelectionSettingsNode(
                    key = "$ENTRY_KEY.debounce_ms",
                    title = PolyglotCore.res.getString("debounce_delay"),
                    icon = SettingsIcon.Debounce,
                    visible = ::isBatchContextMode,
                    options = PromptSettings.debounceMsOptions(),
                    selectedValue = { PolyglotCore.config.debounceMs.toString() },
                    selectedLabel = {
                        PromptSettings.labelFor(
                            PromptSettings.debounceMsOptions(),
                            PolyglotCore.config.debounceMs.toString(),
                        )
                    },
                    onSelected = { value ->
                        value.toLongOrNull()?.let { PolyglotCore.config.debounceMs = it }
                    },
                ),
                SelectionSettingsNode(
                    key = "$ENTRY_KEY.batch_size",
                    title = PolyglotCore.res.getString("batch_size"),
                    icon = SettingsIcon.BatchSize,
                    visible = ::isBatchContextMode,
                    options = PromptSettings.batchSizeOptions(),
                    selectedValue = { PolyglotCore.config.batchSize.toString() },
                    selectedLabel = {
                        PromptSettings.labelFor(
                            PromptSettings.batchSizeOptions(),
                            PolyglotCore.config.batchSize.toString(),
                        )
                    },
                    onSelected = { value ->
                        value.toIntOrNull()?.let {
                            PolyglotCore.config.batchSize = it
                            TranslationScheduler.onConfigChanged()
                        }
                    },
                ),
                SelectionSettingsNode(
                    key = "$ENTRY_KEY.prefetch_chunks",
                    title = PolyglotCore.res.getString("prefetch_chunks"),
                    icon = SettingsIcon.Prefetch,
                    visible = ::isBatchContextMode,
                    options = PromptSettings.prefetchChunksOptions(),
                    selectedValue = { PolyglotCore.config.prefetchChunks.toString() },
                    selectedLabel = {
                        PromptSettings.labelFor(
                            PromptSettings.prefetchChunksOptions(),
                            PolyglotCore.config.prefetchChunks.toString(),
                        )
                    },
                    onSelected = { value ->
                        value.toIntOrNull()?.let { PolyglotCore.config.prefetchChunks = it }
                    },
                ),
                CategorySettingsNode(
                    key = "$ENTRY_KEY.cat_translation_model",
                    title = PolyglotCore.res.getString("category_translation_model"),
                    visible = ::isOpenAi,
                ),
                TextSettingsNode(
                    key = "$ENTRY_KEY.openai_temperature",
                    title = PolyglotCore.res.getString("openai_temperature"),
                    icon = SettingsIcon.Temperature,
                    visible = ::isOpenAi,
                    inputType = DECIMAL_INPUT_TYPE,
                    value = { PolyglotCore.config.openAiTemperature },
                    summary = { PromptSettings.temperatureSummary(PolyglotCore.config.openAiTemperature) },
                    onSubmitted = {
                        PolyglotCore.config.openAiTemperature = it.trim()
                        TranslationScheduler.onConfigChanged()
                    },
                ),
                SelectionSettingsNode(
                    key = "$ENTRY_KEY.openai_thinking",
                    title = PolyglotCore.res.getString("openai_thinking"),
                    icon = SettingsIcon.Thinking,
                    visible = ::isOpenAi,
                    options = PromptSettings.thinkingOptions(),
                    selectedValue = { PolyglotCore.config.openAiThinking },
                    selectedLabel = {
                        PromptSettings.labelFor(
                            PromptSettings.thinkingOptions(),
                            PolyglotCore.config.openAiThinking,
                        )
                    },
                    onSelected = {
                        PolyglotCore.config.openAiThinking = it
                        TranslationScheduler.onConfigChanged()
                    },
                ),
                TextSettingsNode(
                    key = "$ENTRY_KEY.openai_thinking_off_params",
                    title = PolyglotCore.res.getString("openai_thinking_off_params"),
                    icon = SettingsIcon.Endpoint,
                    visible = { isOpenAi() && PolyglotCore.config.openAiThinking == ConfigManager.THINKING_OFF },
                    inputType = MULTILINE_INPUT_TYPE,
                    value = { PolyglotCore.config.openAiThinkingOffParams },
                    summary = { PromptSettings.paramsSummary(PolyglotCore.config.openAiThinkingOffParams) },
                    onSubmitted = {
                        PolyglotCore.config.openAiThinkingOffParams = it.trim()
                        TranslationScheduler.onConfigChanged()
                    },
                    multiLine = true,
                ),
                TextSettingsNode(
                    key = "$ENTRY_KEY.openai_thinking_on_params",
                    title = PolyglotCore.res.getString("openai_thinking_on_params"),
                    icon = SettingsIcon.Endpoint,
                    visible = { isOpenAi() && PolyglotCore.config.openAiThinking == ConfigManager.THINKING_ON },
                    inputType = MULTILINE_INPUT_TYPE,
                    value = { PolyglotCore.config.openAiThinkingOnParams },
                    summary = { PromptSettings.paramsSummary(PolyglotCore.config.openAiThinkingOnParams) },
                    onSubmitted = {
                        PolyglotCore.config.openAiThinkingOnParams = it.trim()
                        TranslationScheduler.onConfigChanged()
                    },
                    multiLine = true,
                ),
                SwitchSettingsNode(
                    key = "$ENTRY_KEY.glossary_enabled",
                    title = PolyglotCore.res.getString("glossary_enabled"),
                    icon = SettingsIcon.Glossary,
                    visible = ::isOpenAi,
                    checked = { PolyglotCore.config.glossaryEnabled },
                    summary = { SettingsOptions.enabledSummary(PolyglotCore.config.glossaryEnabled) },
                    onChanged = {
                        PolyglotCore.config.glossaryEnabled = it
                        TranslationScheduler.onConfigChanged()
                    },
                    syncsScreenInPlace = true,
                ),
                TextSettingsNode(
                    key = "$ENTRY_KEY.glossary_entries",
                    title = PolyglotCore.res.getString("glossary_entries_title"),
                    icon = SettingsIcon.Prompt,
                    visible = { isOpenAi() && PolyglotCore.config.glossaryEnabled },
                    inputType = MULTILINE_INPUT_TYPE,
                    value = { PolyglotCore.config.glossaryText },
                    summary = { PromptSettings.glossaryEntriesSummary() },
                    onSubmitted = {
                        PolyglotCore.config.glossaryText = it.trim()
                        TranslationScheduler.onConfigChanged()
                    },
                    multiLine = true,
                ),
                TextSettingsNode(
                    key = "$ENTRY_KEY.openai_system_prompt",
                    title = PolyglotCore.res.getString("openai_system_prompt"),
                    icon = SettingsIcon.Prompt,
                    visible = ::isOpenAi,
                    inputType = MULTILINE_INPUT_TYPE,
                    value = { PolyglotCore.config.openAiSystemPrompt },
                    summary = { PromptSettings.promptSummary(PolyglotCore.config.openAiSystemPrompt) },
                    onSubmitted = {
                        PolyglotCore.config.openAiSystemPrompt = it.trim()
                        TranslationScheduler.onConfigChanged()
                    },
                    multiLine = true,
                ),
                TextSettingsNode(
                    key = "$ENTRY_KEY.openai_user_prompt",
                    title = PolyglotCore.res.getString("openai_user_prompt"),
                    icon = SettingsIcon.Prompt,
                    visible = ::isSingleLineMode,
                    inputType = MULTILINE_INPUT_TYPE,
                    value = { PolyglotCore.config.openAiUserPrompt },
                    summary = { PromptSettings.promptSummary(PolyglotCore.config.openAiUserPrompt) },
                    onSubmitted = {
                        PolyglotCore.config.openAiUserPrompt = it.trim()
                        TranslationScheduler.onConfigChanged()
                    },
                    multiLine = true,
                ),
                TextSettingsNode(
                    key = "$ENTRY_KEY.openai_batch_prompt",
                    title = PolyglotCore.res.getString("openai_batch_prompt"),
                    icon = SettingsIcon.Prompt,
                    visible = ::isBatchContextMode,
                    inputType = MULTILINE_INPUT_TYPE,
                    value = { PolyglotCore.config.openAiBatchPrompt },
                    summary = { PromptSettings.promptSummary(PolyglotCore.config.openAiBatchPrompt) },
                    onSubmitted = {
                        PolyglotCore.config.openAiBatchPrompt = it.trim()
                        TranslationScheduler.onConfigChanged()
                    },
                    multiLine = true,
                ),
            ),
        )

    fun cacheUsageScreen(): SettingsScreenNode =
        SettingsScreenNode(
            key = "$ENTRY_KEY.screen_cache_usage",
            title = PolyglotCore.res.getString("screen_cache_usage_title"),
            icon = SettingsIcon.Cache,
            summary = { PromptSettings.cacheUsageScreenSummary() },
            children = listOf(
                SwitchSettingsNode(
                    key = "$ENTRY_KEY.local_cache_enabled",
                    title = PolyglotCore.res.getString("local_cache_enabled"),
                    icon = SettingsIcon.Cache,
                    checked = { PolyglotCore.config.localCacheEnabled },
                    summary = { SettingsOptions.enabledSummary(PolyglotCore.config.localCacheEnabled) },
                    onChanged = { PolyglotCore.config.localCacheEnabled = it },
                    syncsScreenInPlace = true,
                ),
                ActionSettingsNode(
                    key = "$ENTRY_KEY.clear_local_cache",
                    title = PolyglotCore.res.getString("clear_local_cache"),
                    icon = SettingsIcon.ClearCache,
                    visible = { PolyglotCore.config.localCacheEnabled || TranslationCache.stats().entryCount > 0L },
                    summary = { PromptSettings.cacheStatsSummary() },
                    action = SettingsAction.ClearCache,
                ),
                ActionSettingsNode(
                    key = "$ENTRY_KEY.token_usage",
                    title = PolyglotCore.res.getString("token_usage_title"),
                    icon = SettingsIcon.TokenUsage,
                    summary = { PromptSettings.tokenUsageSummary() },
                    action = SettingsAction.ShowTokenUsage,
                ),
                TextSettingsNode(
                    key = "$ENTRY_KEY.daily_token_budget",
                    title = PolyglotCore.res.getString("daily_budget_title"),
                    icon = SettingsIcon.Budget,
                    inputType = INTEGER_INPUT_TYPE,
                    value = { PolyglotCore.config.dailyTokenBudget.takeIf { it > 0L }?.toString().orEmpty() },
                    summary = { PromptSettings.dailyBudgetSummary() },
                    onSubmitted = { raw ->
                        val parsed = raw.trim().toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                        PolyglotCore.config.dailyTokenBudget = parsed
                    },
                ),
            ),
        )

    fun diagnosticsScreen(): SettingsScreenNode =
        SettingsScreenNode(
            key = "$ENTRY_KEY.screen_diagnostics",
            title = PolyglotCore.res.getString("screen_diagnostics_title"),
            icon = SettingsIcon.Diagnostics,
            summary = { PromptSettings.diagnosticsScreenSummary() },
            children = listOf(
                ActionSettingsNode(
                    key = "$ENTRY_KEY.export_config",
                    title = PolyglotCore.res.getString("export_config_title"),
                    icon = SettingsIcon.ExportConfig,
                    summary = { PolyglotCore.res.getString("export_config_summary") },
                    action = SettingsAction.ExportConfig,
                ),
                ActionSettingsNode(
                    key = "$ENTRY_KEY.import_config",
                    title = PolyglotCore.res.getString("import_config_title"),
                    icon = SettingsIcon.ImportConfig,
                    summary = { PolyglotCore.res.getString("import_config_summary") },
                    action = SettingsAction.ImportConfig,
                ),
                SwitchSettingsNode(
                    key = "$ENTRY_KEY.debug_log_enabled",
                    title = PolyglotCore.res.getString("debug_log_enabled"),
                    icon = SettingsIcon.DebugLog,
                    checked = { PolyglotCore.config.debugLogEnabled },
                    summary = { SettingsOptions.enabledSummary(PolyglotCore.config.debugLogEnabled) },
                    onChanged = { PolyglotCore.config.debugLogEnabled = it },
                    syncsScreenInPlace = true,
                ),
                ActionSettingsNode(
                    key = "$ENTRY_KEY.export_debug_log",
                    title = PolyglotCore.res.getString("export_debug_log"),
                    icon = SettingsIcon.ExportLog,
                    visible = { PolyglotCore.config.debugLogEnabled || FileLogger.stats().exists },
                    summary = { PromptSettings.debugLogStatsSummary() },
                    action = SettingsAction.ExportLog,
                ),
                ActionSettingsNode(
                    key = "$ENTRY_KEY.clear_debug_log",
                    title = PolyglotCore.res.getString("clear_debug_log"),
                    icon = SettingsIcon.ClearLog,
                    visible = { FileLogger.stats().exists },
                    summary = { PolyglotCore.res.getString("clear_debug_log_summary") },
                    action = SettingsAction.ClearLog,
                ),
            ),
        )
}
