package icu.nullptr.polyglot.settings

import com.google.gson.JsonParser
import icu.nullptr.polyglot.core.ConfigManager
import icu.nullptr.polyglot.core.PolyglotCore
import icu.nullptr.polyglot.translate.TokenUsageTracker
import icu.nullptr.polyglot.translate.TranslationCache
import icu.nullptr.polyglot.util.FileLogger
import java.util.Locale

object PromptDefaults {
    const val SYSTEM = "You are a professional subtitle translator."
    const val USER = "Translate this subtitle into {{to}}. Keep it concise and natural. " +
        "If translation is unnecessary, return the original text. Output ONLY the translation:\n\n{{origin}}"
    const val BATCH = "Translate the numbered subtitle lines into {{to}}. " +
        "Use neighbouring lines to resolve pronouns and terminology, keep each line concise and natural, " +
        "and return unchanged if no translation is needed."
}

object PromptSettings {
    private const val MAX_SUMMARY_PRESET_NAMES = 3

    fun serviceScreenSummary(): String {
        val providerLabel = SettingsOptions.providerLabel(PolyglotCore.config.provider)
        if (PolyglotCore.config.provider == ConfigManager.PROVIDER_OPENAI) {
            val model = PolyglotCore.config.openAiModel.trim().ifEmpty { PolyglotCore.res.getString("not_set") }
            return "$providerLabel · $model"
        }
        return providerLabel
    }

    fun translationScreenSummary(): String {
        val targetLang = SettingsOptions.languageLabel(PolyglotCore.config.targetLanguage)
        if (PolyglotCore.config.provider == ConfigManager.PROVIDER_OPENAI) {
            val modeLabel = if (PolyglotCore.config.openAiTranslationMode == ConfigManager.TRANSLATION_MODE_BATCH_CONTEXT) {
                PolyglotCore.res.getString("translation_mode_batch_short")
            } else {
                PolyglotCore.res.getString("translation_mode_single_short")
            }
            return "$modeLabel · $targetLang"
        }
        val subtitleMode = SettingsOptions.subtitleModeLabel(PolyglotCore.config.subtitleMode)
        return "$targetLang · $subtitleMode"
    }

    fun cacheUsageScreenSummary(): String {
        val todayText = TokenUsageTracker.formatCompact(TokenUsageTracker.snapshot().today.totalTokens)
        val cacheCount = TranslationCache.stats().entryCount
        return PolyglotCore.res.getString("screen_cache_usage_summary", todayText, cacheCount)
    }

    fun diagnosticsScreenSummary(): String =
        if (PolyglotCore.config.debugLogEnabled) {
            PolyglotCore.res.getString("screen_diagnostics_summary_logging")
        } else {
            PolyglotCore.res.getString("screen_diagnostics_summary_default")
        }

    fun promptSummary(value: String): String {
        if (value.isBlank()) return PolyglotCore.res.getString("prompt_default")
        return value.replace(Regex("\\s+"), " ").trim().take(60)
    }

    fun paramsSummary(raw: String): String {
        if (raw.isBlank()) return PolyglotCore.res.getString("not_set")
        val valid = runCatching { JsonParser.parseString(raw).isJsonObject }.getOrDefault(false)
        return if (valid) raw.trim() else PolyglotCore.res.getString("json_invalid")
    }

    fun temperatureSummary(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return PolyglotCore.res.getString("temperature_model_default")
        val value = trimmed.toDoubleOrNull()
        return if (value != null && value in 0.0..2.0) {
            trimmed
        } else {
            PolyglotCore.res.getString("temperature_invalid")
        }
    }

    fun glossaryEntriesSummary(): String {
        val count = GlossaryManager.parseEntries().size
        return if (count == 0) {
            PolyglotCore.res.getString("glossary_empty")
        } else {
            PolyglotCore.res.getString("glossary_entries_count", count)
        }
    }

    fun dailyBudgetSummary(): String {
        val budget = PolyglotCore.config.dailyTokenBudget
        if (budget <= 0L) return PolyglotCore.res.getString("daily_budget_unlimited")
        val todayTotal = TokenUsageTracker.snapshot().today.totalTokens
        val budgetText = TokenUsageTracker.formatCompact(budget)
        return if (todayTotal >= budget) {
            PolyglotCore.res.getString("daily_budget_reached_summary", budgetText)
        } else {
            PolyglotCore.res.getString("daily_budget_active_summary",
                TokenUsageTracker.formatCompact(todayTotal),
                budgetText,
            )
        }
    }

    fun presetsSummary(): String {
        val saved = ConfigTransfer.loadPresets()
        if (saved.isEmpty()) return PolyglotCore.res.getString("presets_empty")
        val preview = saved.take(MAX_SUMMARY_PRESET_NAMES).joinToString(" / ") { it.name }
        return if (saved.size > MAX_SUMMARY_PRESET_NAMES) {
            PolyglotCore.res.getString("presets_saved_summary_more", saved.size, preview)
        } else {
            PolyglotCore.res.getString("presets_saved_summary_dynamic", saved.size, preview)
        }
    }

    fun cacheStatsSummary(): String {
        val stats = TranslationCache.stats()
        if (stats.entryCount <= 0L) {
            return PolyglotCore.res.getString("local_cache_empty")
        }
        val sizeText = formatBytes(stats.sizeBytes)
        return PolyglotCore.res.getString("local_cache_stats", stats.entryCount, sizeText)
    }

    fun tokenUsageSummary(): String {
        val snap = TokenUsageTracker.snapshot()
        val todayText = TokenUsageTracker.formatCompact(snap.today.totalTokens)
        val totalText = TokenUsageTracker.formatCompact(snap.total.totalTokens)
        val budget = PolyglotCore.config.dailyTokenBudget
        if (budget > 0L) {
            val budgetText = TokenUsageTracker.formatCompact(budget)
            return PolyglotCore.res.getString("token_usage_summary_with_budget", todayText, budgetText, totalText)
        }
        return PolyglotCore.res.getString("token_usage_summary", todayText, totalText)
    }

    fun tokenUsageDetailMessage(): String {
        val snap = TokenUsageTracker.snapshot()
        val t = snap.today
        val a = snap.total
        return PolyglotCore.res.getString("token_usage_detail_message",
            snap.todayDate,
            t.requests,
            t.promptTokens,
            t.cachedPromptTokens,
            t.completionTokens,
            t.totalTokens,
            t.cacheHitLines,
            a.requests,
            a.promptTokens,
            a.cachedPromptTokens,
            a.completionTokens,
            a.totalTokens,
            a.cacheHitLines,
            formatCacheHitRate(t.cachedPromptTokens, t.promptTokens),
            formatCacheHitRate(a.cachedPromptTokens, a.promptTokens),
        )
    }

    private fun formatCacheHitRate(cached: Long, prompt: Long): String {
        if (prompt <= 0L || cached <= 0L) return "0%"
        val pct = (cached.toDouble() * 100.0 / prompt.toDouble()).coerceIn(0.0, 100.0)
        return String.format(Locale.US, "%.1f%%", pct)
    }

    fun debugLogStatsSummary(): String {
        val stats = FileLogger.stats()
        if (!stats.exists) {
            return PolyglotCore.res.getString("debug_log_empty")
        }
        return PolyglotCore.res.getString("debug_log_size", formatBytes(stats.sizeBytes))
    }

    fun requestTimeoutOptions(): List<SettingsOption> =
        listOf(
            SettingsOption("15000", PolyglotCore.res.getString("seconds_int", 15)),
            SettingsOption("30000", PolyglotCore.res.getString("seconds_recommended", 30)),
            SettingsOption("45000", PolyglotCore.res.getString("seconds_int", 45)),
            SettingsOption("60000", PolyglotCore.res.getString("seconds_int", 60)),
        )

    fun maxRetriesOptions(): List<SettingsOption> =
        listOf(
            SettingsOption("0", PolyglotCore.res.getString("retries_off")),
            SettingsOption("1", PolyglotCore.res.getString("retries_recommended", 1)),
            SettingsOption("2", PolyglotCore.res.getString("retries_count", 2)),
            SettingsOption("3", PolyglotCore.res.getString("retries_count", 3)),
        )

    fun translationModeOptions(): List<SettingsOption> =
        listOf(
            SettingsOption(
                ConfigManager.TRANSLATION_MODE_BATCH_CONTEXT,
                PolyglotCore.res.getString("translation_mode_batch_context"),
            ),
            SettingsOption(
                ConfigManager.TRANSLATION_MODE_SINGLE_LINE,
                PolyglotCore.res.getString("translation_mode_single_line"),
            ),
        )

    fun probeLinesOptions(): List<SettingsOption> =
        listOf(
            SettingsOption("0", PolyglotCore.res.getString("probe_lines_off")),
            SettingsOption("1", PolyglotCore.res.getString("lines_count", 1)),
            SettingsOption("3", PolyglotCore.res.getString("lines_count_recommended", 3)),
            SettingsOption("5", PolyglotCore.res.getString("lines_count", 5)),
        )

    fun debounceMsOptions(): List<SettingsOption> =
        listOf(
            SettingsOption("0", PolyglotCore.res.getString("debounce_off")),
            SettingsOption("1500", PolyglotCore.res.getString("seconds_decimal", "1.5")),
            SettingsOption("3000", PolyglotCore.res.getString("seconds_recommended", 3)),
            SettingsOption("5000", PolyglotCore.res.getString("seconds_int", 5)),
        )

    fun batchSizeOptions(): List<SettingsOption> =
        listOf(
            SettingsOption("6", PolyglotCore.res.getString("lines_count", 6)),
            SettingsOption("8", PolyglotCore.res.getString("lines_count", 8)),
            SettingsOption("10", PolyglotCore.res.getString("lines_count", 10)),
            SettingsOption("15", PolyglotCore.res.getString("lines_count_recommended", 15)),
            SettingsOption("20", PolyglotCore.res.getString("lines_count", 20)),
            SettingsOption("30", PolyglotCore.res.getString("lines_count", 30)),
        )

    fun prefetchChunksOptions(): List<SettingsOption> =
        listOf(
            SettingsOption("0", PolyglotCore.res.getString("prefetch_off")),
            SettingsOption("1", PolyglotCore.res.getString("chunks_count_recommended", 1)),
            SettingsOption("2", PolyglotCore.res.getString("chunks_count", 2)),
            SettingsOption("3", PolyglotCore.res.getString("chunks_count", 3)),
        )

    fun thinkingOptions(): List<SettingsOption> =
        listOf(
            SettingsOption(ConfigManager.THINKING_DEFAULT, PolyglotCore.res.getString("thinking_default")),
            SettingsOption(ConfigManager.THINKING_OFF, PolyglotCore.res.getString("thinking_off")),
            SettingsOption(ConfigManager.THINKING_ON, PolyglotCore.res.getString("thinking_on")),
        )

    fun labelFor(options: List<SettingsOption>, value: String): String =
        options.firstOrNull { it.value == value }?.label ?: value

    private fun formatBytes(bytes: Long): String =
        when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        }
}
