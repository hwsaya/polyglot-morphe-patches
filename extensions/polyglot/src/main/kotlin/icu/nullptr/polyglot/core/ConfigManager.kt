package icu.nullptr.polyglot.core

import android.content.Context
import android.content.SharedPreferences
import icu.nullptr.polyglot.settings.PromptDefaults
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

class ConfigManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var enabled: Boolean by Pref("enabled", true)
    var provider: String by Pref("translator_provider", PROVIDER_GOOGLE)
    var targetLanguage: String by Pref("target_language", "zh-Hans")
    var skipLanguages: String by Pref("skip_languages", "")
    var subtitleMode: String by Pref("bilingual_order", SUBTITLE_ORIGINAL_FIRST)
    var bilingualStyleEnabled: Boolean by Pref("bilingual_style_enabled", false)
    var subtitleCenterAlignEnabled: Boolean by Pref("subtitle_center_align_enabled", true)
    var watchPageOnlyEnabled: Boolean by Pref("watch_page_only_enabled", true)
    var requestTimeoutMs: Int by Pref("request_timeout_ms", 30000)
    var maxRetries: Int by Pref("max_retries", 1)
    var microsoftEndpoint: String by Pref(
        "microsoft_endpoint",
        "https://api.cognitive.microsofttranslator.com/translate",
    )
    var microsoftApiKey: String by Pref("microsoft_api_key", "")
    var microsoftRegion: String by Pref("microsoft_region", "")
    var openAiEndpoint: String by Pref(
        "openai_endpoint",
        "https://api.openai.com/v1/chat/completions",
    )
    var openAiApiKey: String by Pref("openai_api_key", "")
    var openAiModel: String by Pref("openai_model", "gpt-4o-mini")
    var openAiTranslationMode: String by Pref("openai_translation_mode", TRANSLATION_MODE_BATCH_CONTEXT)
    var openAiTemperature: String by Pref("openai_temperature", "")
    var openAiPresetsJson: String by Pref("openai_presets_json", "")
    var glossaryEnabled: Boolean by Pref("glossary_enabled", false)
    var glossaryText: String by Pref("glossary_text", "")
    var dailyTokenBudget: Long by Pref("daily_token_budget", 0L)
    var probeLines: Int by Pref("probe_lines", 3)
    var debounceMs: Long by Pref("debounce_ms", 3000L)
    var batchSize: Int by Pref("batch_size", 15)
    var prefetchChunks: Int by Pref("prefetch_chunks", 1)
    var localCacheEnabled: Boolean by Pref("local_cache_enabled", true)
    var debugLogEnabled: Boolean by Pref("debug_log_enabled", false)
    var openAiSystemPrompt: String by Pref("openai_system_prompt", PromptDefaults.SYSTEM)
    var openAiUserPrompt: String by Pref("openai_user_prompt", PromptDefaults.USER)
    var openAiBatchPrompt: String by Pref("openai_batch_prompt", PromptDefaults.BATCH)
    var openAiThinking: String by Pref("openai_thinking", THINKING_DEFAULT)
    var openAiThinkingOffParams: String by Pref(
        "openai_thinking_off_params",
        "{\"reasoning_effort\": \"none\"}",
    )
    var openAiThinkingOnParams: String by Pref(
        "openai_thinking_on_params",
        "{\"reasoning_effort\": \"medium\"}",
    )
    var translationStubMode: Boolean by Pref("phase2_translation_stub_mode", false)
    var onboardingCompleted: Boolean by Pref("onboarding_completed", false)

    fun commitBatch(block: SharedPreferences.Editor.() -> Unit): Boolean {
        val editor = prefs.edit()
        editor.block()
        return editor.commit()
    }

    private inner class Pref<T>(
        private val key: String,
        private val defaultValue: T,
    ) : ReadWriteProperty<ConfigManager, T> {
        @Suppress("UNCHECKED_CAST")
        override fun getValue(thisRef: ConfigManager, property: KProperty<*>): T {
            return when (defaultValue) {
                is String -> (prefs.getString(key, defaultValue) ?: defaultValue) as T
                is Int -> prefs.getInt(key, defaultValue) as T
                is Long -> prefs.getLong(key, defaultValue) as T
                is Float -> prefs.getFloat(key, defaultValue) as T
                is Boolean -> prefs.getBoolean(key, defaultValue) as T
                else -> throw IllegalArgumentException("Unsupported type")
            }
        }

        override fun setValue(thisRef: ConfigManager, property: KProperty<*>, value: T) {
            val editor = prefs.edit()
            when (value) {
                is String -> editor.putString(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Boolean -> editor.putBoolean(key, value)
                else -> throw IllegalArgumentException("Unsupported type")
            }
            editor.apply()
        }
    }

    companion object {
        const val PREFS_NAME = "polyglot_config"
        const val PROVIDER_GOOGLE = "google"
        const val PROVIDER_MICROSOFT = "microsoft"
        const val PROVIDER_OPENAI = "openai"
        const val SUBTITLE_ORIGINAL_FIRST = "original_first"
        const val SUBTITLE_TRANSLATION_FIRST = "translation_first"
        const val SUBTITLE_TRANSLATION_ONLY = "translation_only"
        const val TRANSLATION_MODE_BATCH_CONTEXT = "batch_context"
        const val TRANSLATION_MODE_SINGLE_LINE = "single_line"
        const val THINKING_DEFAULT = "default"
        const val THINKING_OFF = "off"
        const val THINKING_ON = "on"
    }
}
