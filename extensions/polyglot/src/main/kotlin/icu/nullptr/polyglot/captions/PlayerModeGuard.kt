package icu.nullptr.polyglot.captions

import android.view.View
import icu.nullptr.polyglot.core.PolyglotCore
import icu.nullptr.polyglot.extension.PlayerTypeReader
import icu.nullptr.polyglot.util.logD

object PlayerModeGuard {
    private const val TAG = "PlayerModeGuard"

    @Volatile
    private var lastDecisionSummary: String = "none"

    fun isTranslationAllowed(view: View?, source: String): Boolean {
        val watchPageOnly = runCatching { PolyglotCore.config.watchPageOnlyEnabled }.getOrDefault(true)
        if (!watchPageOnly) {
            return true
        }
        val snapshot = PlayerTypeReader.readSnapshot(view)
        val summary = "${snapshot.source}:${snapshot.stateName}:allow=${snapshot.allowTranslation}"
        if (summary != lastDecisionSummary) {
            lastDecisionSummary = summary
            logD(TAG, "PlayerModeGuard($source) -> $snapshot")
        }
        return snapshot.allowTranslation
    }

    fun onSettingChanged(enabled: Boolean) {
        logD(TAG, "watchPageOnlyEnabled changed to $enabled")
    }

    fun getLastDecisionSummary(): String = lastDecisionSummary
}
