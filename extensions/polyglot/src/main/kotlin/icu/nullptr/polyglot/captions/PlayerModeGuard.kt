package icu.nullptr.polyglot.captions

import android.view.View
import icu.nullptr.polyglot.core.PolyglotCore
import icu.nullptr.polyglot.extension.PlayerTypeReader
import icu.nullptr.polyglot.util.logD

object PlayerModeGuard {
    private const val TAG = "PlayerModeGuard"

    internal data class Decision(
        val allowed: Boolean,
        val snapshotSummary: String,
    )

    @Volatile
    private var lastDecisionSummary: String = "none"

    @Volatile
    private var lastAllowed: Boolean? = null

    fun isTranslationAllowed(view: View?, source: String): Boolean =
        evaluate(view, source).allowed

    internal fun evaluate(view: View?, source: String): Decision {
        val watchPageOnly = runCatching { PolyglotCore.config.watchPageOnlyEnabled }.getOrDefault(true)
        if (!watchPageOnly) {
            lastAllowed = true
            return Decision(allowed = true, snapshotSummary = "watchPageOnly=false")
        }
        val snapshot = PlayerTypeReader.readSnapshot(view)
        val summary = "${snapshot.source}:${snapshot.stateName}:allow=${snapshot.allowTranslation}"
        if (summary != lastDecisionSummary) {
            lastDecisionSummary = summary
            logD(TAG, "PlayerModeGuard($source) -> $snapshot")
        }
        val prevAllowed = lastAllowed
        lastAllowed = snapshot.allowTranslation
        if (prevAllowed == true && !snapshot.allowTranslation) {
            TranslationScheduler.onPlayerModeChanged(false)
        }
        return Decision(allowed = snapshot.allowTranslation, snapshotSummary = snapshot.toString())
    }

    fun onSettingChanged(enabled: Boolean) {
        logD(TAG, "watchPageOnlyEnabled changed to $enabled")
    }

    fun getLastDecisionSummary(): String = lastDecisionSummary
}
