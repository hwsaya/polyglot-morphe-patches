package icu.nullptr.polyglot.core

import android.content.Context
import java.util.Locale

class PolyglotResources(private val context: Context) {
    private val packageName: String = context.packageName

    fun getString(name: String, vararg args: Any?): String {
        val prefixed = if (name.startsWith(PREFIX)) name else "$PREFIX$name"
        val resId = runCatching {
            context.resources.getIdentifier(prefixed, "string", packageName)
        }.getOrDefault(0)
        if (resId != 0) {
            val resolved = runCatching {
                if (args.isEmpty()) {
                    context.getString(resId)
                } else {
                    context.getString(resId, *args)
                }
            }.getOrNull()
            if (resolved != null) {
                return resolved
            }
        }
        val bareKey = name.removePrefix(PREFIX)
        val fallback = PolyglotStringsFallback.defaults[bareKey] ?: bareKey
        if (args.isEmpty()) {
            return fallback
        }
        return runCatching {
            String.format(Locale.getDefault(), fallback, *args)
        }.getOrDefault(fallback)
    }

    companion object {
        private const val PREFIX = "polyglot_"
    }
}
