package icu.nullptr.polyglot.core

import android.content.Context
import android.util.Log
import icu.nullptr.polyglot.settings.SettingsOptions
import icu.nullptr.polyglot.translate.TokenUsageTracker
import icu.nullptr.polyglot.translate.TranslationCache
import icu.nullptr.polyglot.util.DegradeNotifier
import icu.nullptr.polyglot.util.FileLogger
import java.util.concurrent.atomic.AtomicBoolean

object PolyglotCore {
    private const val LOG_TAG = "PolyglotMorphe"
    private val initialized = AtomicBoolean(false)

    @Volatile
    private var contextRef: Context? = null

    @Volatile
    private var filesRef: FileManager? = null

    @Volatile
    private var configRef: ConfigManager? = null

    @Volatile
    private var resRef: PolyglotResources? = null

    @Volatile
    var hostVersionName: String = "unknown"
        private set

    val translationStubMode: Boolean
        get() = if (isInitialized()) config.translationStubMode else false

    val appContext: Context
        get() = checkNotNull(contextRef) { "PolyglotCore not initialized" }

    val files: FileManager
        get() = checkNotNull(filesRef) { "PolyglotCore not initialized" }

    val config: ConfigManager
        get() = checkNotNull(configRef) { "PolyglotCore not initialized" }

    val res: PolyglotResources
        get() = checkNotNull(resRef) { "PolyglotCore not initialized" }

    @JvmStatic
    fun isInitialized(): Boolean = initialized.get()

    @JvmStatic
    fun init(context: Context, versionName: String) {
        val resolved = context.applicationContext ?: context
        if (!initialized.compareAndSet(false, true)) {
            return
        }
        hostVersionName = versionName.ifBlank { "unknown" }
        contextRef = resolved
        val fm = FileManager(resolved)
        filesRef = fm
        configRef = ConfigManager(resolved)
        resRef = PolyglotResources(resolved)
        FileLogger.init(fm.logDir)
        TranslationCache.init(fm.cacheDir)
        DegradeNotifier.init(resolved)
        TokenUsageTracker.init(resolved)
        log(
            Log.INFO,
            "PolyglotCore",
            "Initialized core (hostVersion=$hostVersionName, stubMode=$translationStubMode, " +
                "provider=${config.provider}, target=${config.targetLanguage}, model=${config.openAiModel}, " +
                "thinking=${config.openAiThinking}, keyConfigured=${isApiKeyConfigured()})",
        )
    }

    @JvmStatic
    fun isApiKeyConfigured(): Boolean {
        if (!isInitialized()) return false
        return when (config.provider) {
            ConfigManager.PROVIDER_OPENAI -> config.openAiApiKey.isNotBlank()
            ConfigManager.PROVIDER_MICROSOFT -> config.microsoftApiKey.isNotBlank()
            else -> true
        }
    }

    @JvmStatic
    fun getEntrySubtitle(): String {
        if (!isInitialized()) return "Bilingual subtitle translation"
        val cfg = config
        if (!cfg.enabled) {
            return res.getString("entry_status_disabled")
        }
        if (!isApiKeyConfigured()) {
            return res.getString("entry_status_unconfigured")
        }
        val providerName = SettingsOptions.providerLabel(cfg.provider)
        return "$providerName · ${cfg.targetLanguage}"
    }

    @JvmStatic
    fun getDrawableResId(drawableName: String): Int {
        if (!isInitialized()) return 0
        return runCatching {
            appContext.resources.getIdentifier(drawableName, "drawable", appContext.packageName)
        }.getOrDefault(0)
    }

    @JvmStatic
    fun getConfigSummary(): String {
        if (!isInitialized()) return "uninitialized"
        val cfg = config
        val keyStatus = when (cfg.provider) {
            ConfigManager.PROVIDER_OPENAI -> if (cfg.openAiApiKey.isNotBlank()) "set(masked)" else "empty"
            ConfigManager.PROVIDER_MICROSOFT -> if (cfg.microsoftApiKey.isNotBlank()) "set(masked)" else "empty"
            else -> "n/a"
        }
        return "enabled=${cfg.enabled}, provider=${cfg.provider}, target=${cfg.targetLanguage}, " +
            "model=${cfg.openAiModel}, thinking=${cfg.openAiThinking}, key=$keyStatus, " +
            "watchOnly=${cfg.watchPageOnlyEnabled}, stubMode=${cfg.translationStubMode}"
    }

    @JvmStatic
    fun getTokenUsageSummary(): String {
        if (!isInitialized()) return "uninitialized"
        val snap = TokenUsageTracker.snapshot()
        return "today(${snap.todayDate}): req=${snap.today.requests}, " +
            "tokens=${TokenUsageTracker.formatCompact(snap.today.totalTokens)}, " +
            "cacheHits=${snap.today.cacheHitLines} | " +
            "total: req=${snap.total.requests}, " +
            "tokens=${TokenUsageTracker.formatCompact(snap.total.totalTokens)}"
    }

    fun log(priority: Int, tag: String, message: String, tr: Throwable? = null) {
        val formatted = "[$tag] $message"
        when (priority) {
            Log.VERBOSE -> if (tr != null) Log.v(LOG_TAG, formatted, tr) else Log.v(LOG_TAG, formatted)
            Log.DEBUG -> if (tr != null) Log.d(LOG_TAG, formatted, tr) else Log.d(LOG_TAG, formatted)
            Log.INFO -> if (tr != null) Log.i(LOG_TAG, formatted, tr) else Log.i(LOG_TAG, formatted)
            Log.WARN -> if (tr != null) Log.w(LOG_TAG, formatted, tr) else Log.w(LOG_TAG, formatted)
            else -> if (tr != null) Log.e(LOG_TAG, formatted, tr) else Log.e(LOG_TAG, formatted)
        }
    }
}
