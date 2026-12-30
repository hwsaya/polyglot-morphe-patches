package icu.nullptr.polyglot.translate

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.JsonObject
import icu.nullptr.polyglot.core.PolyglotCore
import icu.nullptr.polyglot.util.logI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TokenUsageTracker {
    private const val TAG = "TokenUsage"
    private const val PREFS_NAME = "polyglot_token_stats"
    private const val KEY_TODAY_DATE = "today_date"
    private const val KEY_TODAY_REQUESTS = "today_requests"
    private const val KEY_TODAY_PROMPT = "today_prompt"
    private const val KEY_TODAY_COMPLETION = "today_completion"
    private const val KEY_TODAY_TOTAL = "today_total"
    private const val KEY_TODAY_CACHED = "today_cached"
    private const val KEY_TODAY_CACHE_HITS = "today_cache_hits"
    private const val KEY_TOTAL_REQUESTS = "total_requests"
    private const val KEY_TOTAL_PROMPT = "total_prompt"
    private const val KEY_TOTAL_COMPLETION = "total_completion"
    private const val KEY_TOTAL_TOTAL = "total_total"
    private const val KEY_TOTAL_CACHED = "total_cached"
    private const val KEY_TOTAL_CACHE_HITS = "total_cache_hits"

    private val lock = Any()
    private val dateFormat = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd", Locale.US)
    }

    @Volatile
    private var prefsRef: SharedPreferences? = null

    data class UsageCounters(
        val requests: Long,
        val promptTokens: Long,
        val completionTokens: Long,
        val totalTokens: Long,
        val cachedPromptTokens: Long,
        val cacheHitLines: Long,
    )

    data class UsageSnapshot(
        val todayDate: String,
        val today: UsageCounters,
        val total: UsageCounters,
    )

    fun init(context: Context) {
        synchronized(lock) {
            if (prefsRef == null) {
                prefsRef = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }
        }
    }

    private fun store(): SharedPreferences? {
        prefsRef?.let { return it }
        if (!PolyglotCore.isInitialized()) return null
        return synchronized(lock) {
            prefsRef ?: PolyglotCore.appContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .also { prefsRef = it }
        }
    }

    fun isDailyBudgetExceeded(): Boolean {
        val budget = runCatching { PolyglotCore.config.dailyTokenBudget }.getOrDefault(0L)
        if (budget <= 0L) return false
        return snapshot().today.totalTokens >= budget
    }

    fun recordFromResponse(responseRoot: JsonObject, lineCount: Int) {
        val usage = responseRoot.get("usage")?.takeIf { it.isJsonObject }?.asJsonObject ?: return
        val prompt = usage.getLongOrZero("prompt_tokens")
        val completion = usage.getLongOrZero("completion_tokens")
        val total = usage.getLongOrZero("total_tokens").let {
            if (it > 0L) it else (prompt + completion)
        }
        val cachedDetails = usage.get("prompt_tokens_details")
            ?.takeIf { it.isJsonObject }
            ?.asJsonObject
            ?.getLongOrZero("cached_tokens")
            ?: 0L
        val deepSeekCached = usage.getLongOrZero("prompt_cache_hit_tokens")
        val cachedPrompt = maxOf(cachedDetails, deepSeekCached)
        if (total <= 0L && prompt <= 0L && completion <= 0L) return
        recordApiUsage(
            promptTokens = prompt,
            completionTokens = completion,
            totalTokens = total,
            cachedPromptTokens = cachedPrompt,
            lineCount = lineCount,
        )
    }

    fun recordApiUsage(
        promptTokens: Long,
        completionTokens: Long,
        totalTokens: Long,
        cachedPromptTokens: Long,
        lineCount: Int,
    ) {
        synchronized(lock) {
            val prefs = store() ?: return
            rolloverTodayLocked(prefs)
            val editor = prefs.edit()
            editor.addLong(prefs, KEY_TODAY_REQUESTS, 1L)
            editor.addLong(prefs, KEY_TODAY_PROMPT, promptTokens)
            editor.addLong(prefs, KEY_TODAY_COMPLETION, completionTokens)
            editor.addLong(prefs, KEY_TODAY_TOTAL, totalTokens)
            editor.addLong(prefs, KEY_TODAY_CACHED, cachedPromptTokens)
            editor.addLong(prefs, KEY_TOTAL_REQUESTS, 1L)
            editor.addLong(prefs, KEY_TOTAL_PROMPT, promptTokens)
            editor.addLong(prefs, KEY_TOTAL_COMPLETION, completionTokens)
            editor.addLong(prefs, KEY_TOTAL_TOTAL, totalTokens)
            editor.addLong(prefs, KEY_TOTAL_CACHED, cachedPromptTokens)
            editor.apply()
        }
        logI(
            TAG,
            "API usage: lines=$lineCount, in=$promptTokens (cached=$cachedPromptTokens), " +
                "out=$completionTokens, total=$totalTokens",
        )
    }

    fun recordCacheHits(lines: Int) {
        if (lines <= 0) return
        synchronized(lock) {
            val prefs = store() ?: return
            rolloverTodayLocked(prefs)
            val editor = prefs.edit()
            editor.addLong(prefs, KEY_TODAY_CACHE_HITS, lines.toLong())
            editor.addLong(prefs, KEY_TOTAL_CACHE_HITS, lines.toLong())
            editor.apply()
        }
    }

    fun snapshot(): UsageSnapshot {
        synchronized(lock) {
            val todayStr = currentDateString()
            val prefs = store() ?: return UsageSnapshot(
                todayDate = todayStr,
                today = UsageCounters(0, 0, 0, 0, 0, 0),
                total = UsageCounters(0, 0, 0, 0, 0, 0),
            )
            rolloverTodayLocked(prefs)
            return UsageSnapshot(
                todayDate = todayStr,
                today = UsageCounters(
                    requests = prefs.getLong(KEY_TODAY_REQUESTS, 0L),
                    promptTokens = prefs.getLong(KEY_TODAY_PROMPT, 0L),
                    completionTokens = prefs.getLong(KEY_TODAY_COMPLETION, 0L),
                    totalTokens = prefs.getLong(KEY_TODAY_TOTAL, 0L),
                    cachedPromptTokens = prefs.getLong(KEY_TODAY_CACHED, 0L),
                    cacheHitLines = prefs.getLong(KEY_TODAY_CACHE_HITS, 0L),
                ),
                total = UsageCounters(
                    requests = prefs.getLong(KEY_TOTAL_REQUESTS, 0L),
                    promptTokens = prefs.getLong(KEY_TOTAL_PROMPT, 0L),
                    completionTokens = prefs.getLong(KEY_TOTAL_COMPLETION, 0L),
                    totalTokens = prefs.getLong(KEY_TOTAL_TOTAL, 0L),
                    cachedPromptTokens = prefs.getLong(KEY_TOTAL_CACHED, 0L),
                    cacheHitLines = prefs.getLong(KEY_TOTAL_CACHE_HITS, 0L),
                ),
            )
        }
    }

    fun reset() {
        synchronized(lock) {
            store()?.edit()?.clear()?.apply()
        }
    }

    fun formatCompact(count: Long): String =
        when {
            count >= 1_000_000L -> String.format(Locale.US, "%.2fM", count / 1_000_000.0)
            count >= 1_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0)
            else -> count.toString()
        }

    private fun rolloverTodayLocked(prefs: SharedPreferences) {
        val today = currentDateString()
        val saved = prefs.getString(KEY_TODAY_DATE, "") ?: ""
        if (saved == today) return
        prefs.edit()
            .putString(KEY_TODAY_DATE, today)
            .putLong(KEY_TODAY_REQUESTS, 0L)
            .putLong(KEY_TODAY_PROMPT, 0L)
            .putLong(KEY_TODAY_COMPLETION, 0L)
            .putLong(KEY_TODAY_TOTAL, 0L)
            .putLong(KEY_TODAY_CACHED, 0L)
            .putLong(KEY_TODAY_CACHE_HITS, 0L)
            .apply()
    }

    private fun currentDateString(): String =
        dateFormat.get()?.format(Date()) ?: "unknown"

    private fun SharedPreferences.Editor.addLong(prefs: SharedPreferences, key: String, delta: Long) {
        if (delta == 0L) return
        putLong(key, prefs.getLong(key, 0L) + delta)
    }

    private fun JsonObject.getLongOrZero(member: String): Long =
        runCatching {
            val el = get(member)
            if (el != null && el.isJsonPrimitive) el.asLong else 0L
        }.getOrDefault(0L)
}
