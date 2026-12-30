package icu.nullptr.polyglot.core

import android.content.Context
import android.util.Log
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

    @JvmField
    @Volatile
    var translationStubMode: Boolean = true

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
                "provider=${config.provider}, target=${config.targetLanguage}, prefCounter=${config.prefTestCounter})",
        )
    }

    @JvmStatic
    fun incrementPrefTestCounter(): Int {
        if (!isInitialized()) return -1
        val next = config.prefTestCounter + 1
        config.prefTestCounter = next
        log(Log.INFO, "PolyglotCore", "SharedPreferences write verified: prefTestCounter=$next")
        return next
    }

    @JvmStatic
    fun getPrefTestCounter(): Int {
        if (!isInitialized()) return -1
        return config.prefTestCounter
    }

    @JvmStatic
    fun getConfigSummary(): String {
        if (!isInitialized()) return "uninitialized"
        val cfg = config
        return "enabled=${cfg.enabled}, provider=${cfg.provider}, target=${cfg.targetLanguage}, " +
            "watchOnly=${cfg.watchPageOnlyEnabled}, stubMode=$translationStubMode, " +
            "prefCounter=${cfg.prefTestCounter}"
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
