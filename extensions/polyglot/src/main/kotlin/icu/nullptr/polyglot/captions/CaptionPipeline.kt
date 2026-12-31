package icu.nullptr.polyglot.captions

import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.view.View
import icu.nullptr.polyglot.core.PolyglotCore
import icu.nullptr.polyglot.util.AlignDiag
import icu.nullptr.polyglot.util.logD
import icu.nullptr.polyglot.util.logI
import icu.nullptr.polyglot.util.logV
import icu.nullptr.polyglot.util.logW
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

object CaptionPipeline {
    private const val TAG = "CaptionPipeline"
    private const val RENDERER_STATE_TTL_MS = 2_000L
    private const val STYLE_REAPPLY_TTL_MS = 15_000L
    private const val SUBTITLE_HORIZONTAL_PADDING_DP = 20f

    private val session = CaptionSession()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val rendererStates = WeakHashMap<Any, RendererState>()
    private val originalHorizontalPaddings = WeakHashMap<View, Pair<Int, Int>>()
    private val renderMethodCache = ConcurrentHashMap<String, Method>()
    private val rendererSequence = AtomicLong(0L)
    private val applyingTranslatedText = ThreadLocal.withInitial { false }

    private val timelineCuesExtracted = AtomicInteger(0)
    private val overlayCuesExtracted = AtomicInteger(0)
    private val renderQueries = AtomicInteger(0)
    private val renderReplaced = AtomicInteger(0)
    private val asyncApplied = AtomicInteger(0)
    private val trackUpdates = AtomicInteger(0)
    private val asyncApplySkippedByPlayerMode = AtomicInteger(0)

    private data class RendererState(
        val method: Method?,
        val normalizedText: String,
        val cueText: String?,
        val cueIndex: Int?,
        val sequence: Long,
        val updatedAtMs: Long,
    )

    @JvmStatic
    fun onTimelineBuilt(timeline: Any?) {
        if (!PolyglotCore.isInitialized()) return
        val cues = extractTimelineCues(timeline)
        if (cues.isEmpty()) return
        timelineCuesExtracted.addAndGet(cues.size)
        TranslationScheduler.onTimelineObserved(cues, session, ::refreshVisibleRenderers)
        logObservedCueCount(cues.size, source = "timeline")
        logI(
            TAG,
            "[Phase2][Timeline] extracted=${cues.size} totalObserved=${session.observedCueCount()} " +
                "hasTimeline=${TranslationScheduler.hasTimeline()}",
        )
    }

    @JvmStatic
    fun onCaptionRenderText(view: View?, text: CharSequence?, methodName: String?): CharSequence? {
        if (applyingTranslatedText.get() == true) {
            return text
        }
        if (!PolyglotCore.isInitialized() || view == null || text == null) {
            return text
        }
        if (!PolyglotCore.config.enabled) {
            restoreSubtitleHorizontalPadding(view)
            return text
        }
        if (!view.javaClass.hasInstanceFieldAssignableTo(Editable::class.java)) {
            return text
        }
        if (!PlayerModeGuard.isTranslationAllowed(view, "render")) {
            restoreSubtitleHorizontalPadding(view)
            return text
        }
        applySubtitleHorizontalPadding(view)
        val normalizedOriginal = CaptionCue.normalize(text.toString())
        if (normalizedOriginal.isEmpty()) {
            return text
        }
        renderQueries.incrementAndGet()
        if (session.observeRenderedText(text)) {
            logV(TAG, "Observed rendered caption text, length=${normalizedOriginal.length}")
        }
        val matched = TranslationScheduler.onRenderedText(
            normalizedOriginal,
            session,
            ::refreshVisibleRenderers,
        )
        val resolvedMethod = resolveRenderMethod(view.javaClass, methodName)
        rememberRendererState(
            renderer = view,
            method = resolvedMethod,
            normalizedText = normalizedOriginal,
            cueText = matched?.cue?.normalizedText(),
            cueIndex = matched?.index,
        )
        if (matched != null) {
            val cueText = matched.cue.normalizedText()
            val translated = session.translationFor(cueText)
            if (!translated.isNullOrBlank()) {
                val replacement = replacementForTranslatedCue(
                    cueText = cueText,
                    renderedFragment = normalizedOriginal,
                    translated = translated,
                )
                renderReplaced.incrementAndGet()
                AlignDiag.log {
                    "render decision=matched_cue cueIndex=${matched.index} " +
                        "frag=${AlignDiag.textSummary(normalizedOriginal)} " +
                        "cue=${AlignDiag.textSummary(cueText)} " +
                        "trans=${AlignDiag.textSummary(translated)} " +
                        "action=${if (replacement.isEmpty()) "blank" else "block"}"
                }
                return replacement
            }
            AlignDiag.log {
                "render decision=matched_pending cueIndex=${matched.index} " +
                    "frag=${AlignDiag.textSummary(normalizedOriginal)} " +
                    "cue=${AlignDiag.textSummary(cueText)} action=passthrough"
            }
            return text
        }
        val formatted = formatCaption(text)
        if (formatted !== text && formatted.toString() != text.toString()) {
            renderReplaced.incrementAndGet()
            AlignDiag.log {
                "render decision=exact_fallback cueIndex=null " +
                    "frag=${AlignDiag.textSummary(normalizedOriginal)} action=block"
            }
            return formatted
        }
        val nearStartMs = TranslationScheduler.currentPlaybackMs()
        val lookup = session.findTranslatedCueContaining(
            fragment = normalizedOriginal,
            nearStartMs = nearStartMs,
        )
        lookup.match?.let { translation ->
            val replacement = replacementForTranslatedCue(
                cueText = translation.original,
                renderedFragment = normalizedOriginal,
                translated = translation.translated,
            )
            renderReplaced.incrementAndGet()
            AlignDiag.log {
                "render decision=containing_fallback cueIndex=null nearMs=$nearStartMs " +
                    "candidates=${lookup.candidateCount} " +
                    "frag=${AlignDiag.textSummary(normalizedOriginal)} " +
                    "cue=${AlignDiag.textSummary(translation.original)} " +
                    "trans=${AlignDiag.textSummary(translation.translated)} " +
                    "action=${if (replacement.isEmpty()) "blank" else "block"}"
            }
            return replacement
        }
        if (lookup.ambiguous) {
            AlignDiag.log {
                "render decision=containing_ambiguous cueIndex=null nearMs=$nearStartMs " +
                    "candidates=${lookup.candidateCount} " +
                    "frag=${AlignDiag.textSummary(normalizedOriginal)} action=passthrough"
            }
        }
        return text
    }

    @JvmStatic
    fun onCaptionOverlayUpdate(view: View?, items: List<*>?) {
        if (!PolyglotCore.isInitialized()) return
        if (!PolyglotCore.config.enabled) return
        if (!PlayerModeGuard.isTranslationAllowed(view, "overlay")) return
        val cues = extractCueList(items)
        if (cues.isEmpty()) return
        overlayCuesExtracted.addAndGet(cues.size)
        val newCount = TranslationScheduler.onOverlayObserved(cues, session, ::refreshVisibleRenderers)
        logObservedCueCount(newCount, source = "overlay")
    }

    @JvmStatic
    fun onCaptionTrackState(track: Any?) {
        if (!PolyglotCore.isInitialized()) return
        trackUpdates.incrementAndGet()
        val update = CaptionLanguageState.inspectCaptionTrack(track, "morphe_track_hook")
        val shouldClearRenderers = TranslationScheduler.onCaptionTrackChanged(
            languageChanged = update.languageChanged,
            disabled = update.captionsDisabled,
            resolvedFromAuto = update.resolvedFromAuto,
            videoChanged = update.videoChanged,
            videoId = update.videoId,
            trackKey = update.trackKey,
        )
        logD(
            TAG,
            "[Phase2][TrackState] lang=${CaptionLanguageState.currentSourceLanguage()} " +
                "videoChanged=${update.videoChanged} langChanged=${update.languageChanged} " +
                "disabled=${update.captionsDisabled} clear=$shouldClearRenderers",
        )
        if (!shouldClearRenderers) return
        synchronized(rendererStates) {
            rendererStates.clear()
        }
        rendererSequence.set(0L)
    }

    @JvmStatic
    fun reapplyVisibleStyle() {
        if (!PolyglotCore.isInitialized()) return
        mainHandler.post {
            val now = System.currentTimeMillis()
            val snapshot = synchronized(rendererStates) {
                rendererStates.entries
                    .filter { (_, state) -> now - state.updatedAtMs <= STYLE_REAPPLY_TTL_MS }
                    .map { (renderer, state) -> renderer to state }
            }
            if (snapshot.isEmpty()) return@post
            val enabled = PolyglotCore.config.enabled
            for ((renderer, state) in snapshot) {
                val method = state.method ?: continue
                if (!enabled) {
                    invokeRenderer(
                        renderer = renderer,
                        method = method,
                        text = state.normalizedText,
                        source = "style_reapply_off",
                        originalLength = state.normalizedText.length,
                        applyPadding = false,
                    )
                    continue
                }
                if (!PlayerModeGuard.isTranslationAllowed(renderer as? View, "style_reapply")) {
                    asyncApplySkippedByPlayerMode.incrementAndGet()
                    continue
                }
                val cueText = state.cueText?.takeIf { it.isNotEmpty() } ?: state.normalizedText
                val translated = session.translationFor(cueText)
                val nextText: CharSequence = if (!translated.isNullOrBlank()) {
                    replacementForTranslatedCue(
                        cueText = cueText,
                        renderedFragment = state.normalizedText,
                        translated = translated,
                    )
                } else {
                    formatCaption(state.normalizedText)
                }
                invokeRenderer(
                    renderer = renderer,
                    method = method,
                    text = nextText,
                    source = "style_reapply",
                    originalLength = state.normalizedText.length,
                    applyPadding = true,
                )
            }
        }
    }

    @JvmStatic
    fun getDiagnosticSummary(): String {
        return "timelineCues=${timelineCuesExtracted.get()}, " +
            "overlayCues=${overlayCuesExtracted.get()}, " +
            "renderQueries=${renderQueries.get()}, " +
            "replaced=${renderReplaced.get()}, " +
            "asyncApplied=${asyncApplied.get()}, " +
            "trackUpdates=${trackUpdates.get()}, " +
            "observed=${session.observedCueCount()}, " +
            "lang=${CaptionLanguageState.currentSourceLanguage()}, " +
            "guard=${PlayerModeGuard.getLastDecisionSummary()}, " +
            "asyncGuardSkips=${asyncApplySkippedByPlayerMode.get()}"
    }

    fun formatCaption(original: CharSequence?): CharSequence {
        val translated = session.translationFor(original?.toString())
        return BilingualFormatter.format(original, translated)
    }

    private fun resolveRenderMethod(clazz: Class<*>, methodName: String?): Method? {
        if (methodName.isNullOrBlank()) return null
        val cacheKey = "${clazz.name}#$methodName"
        renderMethodCache[cacheKey]?.let { return it }
        var current: Class<*>? = clazz
        while (current != null) {
            val found = runCatching {
                current.getDeclaredMethod(methodName, CharSequence::class.java).apply {
                    isAccessible = true
                }
            }.getOrNull()
            if (found != null) {
                renderMethodCache[cacheKey] = found
                return found
            }
            current = current.superclass
        }
        return null
    }

    private inline fun <T> withApplyingTranslatedText(block: () -> T): T {
        val previous = applyingTranslatedText.get() ?: false
        applyingTranslatedText.set(true)
        return try {
            block()
        } finally {
            applyingTranslatedText.set(previous)
        }
    }

    private fun rememberRendererState(
        renderer: Any,
        method: Method?,
        normalizedText: String,
        cueText: String?,
        cueIndex: Int?,
    ) {
        if (normalizedText.isEmpty()) return
        synchronized(rendererStates) {
            rendererStates[renderer] = RendererState(
                method = method,
                normalizedText = normalizedText,
                cueText = cueText,
                cueIndex = cueIndex,
                sequence = rendererSequence.incrementAndGet(),
                updatedAtMs = System.currentTimeMillis(),
            )
        }
    }

    private fun replacementForTranslatedCue(
        cueText: String,
        renderedFragment: String,
        translated: String,
    ): CharSequence {
        val normalizedCue = CaptionCue.normalize(cueText)
        val normalizedFragment = CaptionCue.normalize(renderedFragment)
        if (normalizedCue.isEmpty() || normalizedFragment.isEmpty()) return renderedFragment
        val shouldDisplayBlock = normalizedCue == normalizedFragment ||
            normalizedCue.endsWith(normalizedFragment)
        return if (shouldDisplayBlock) {
            BilingualFormatter.format(normalizedCue, translated)
        } else {
            ""
        }
    }

    private fun refreshVisibleRenderers(
        original: String,
        source: String,
        cueIndices: Set<Int>,
    ) {
        val normalized = CaptionCue.normalize(original)
        if (normalized.isEmpty()) return
        mainHandler.post {
            if (!PolyglotCore.config.enabled) return@post
            val now = System.currentTimeMillis()
            val snapshot = synchronized(rendererStates) {
                rendererStates.entries
                    .filter { (_, state) -> now - state.updatedAtMs <= RENDERER_STATE_TTL_MS }
                    .map { (renderer, state) -> renderer to state }
            }
            val formatted = formatCaption(normalized)
            if (formatted.toString() == normalized) return@post
            fun isCueCompatible(state: RendererState): Boolean {
                val stateCueIndex = state.cueIndex
                if (cueIndices.isEmpty() || stateCueIndex == null) return true
                return stateCueIndex in cueIndices
            }
            val exactTargets = snapshot.filter { (_, state) ->
                state.normalizedText == normalized && isCueCompatible(state)
            }
            if (exactTargets.isNotEmpty()) {
                AlignDiag.log {
                    "refresh mode=exact source=$source cueIndices=$cueIndices targets=${exactTargets.size} " +
                        "orig=${AlignDiag.textSummary(normalized)}"
                }
                for ((renderer, state) in exactTargets) {
                    val method = state.method ?: continue
                    if (!PlayerModeGuard.isTranslationAllowed(renderer as? View, "async_apply")) {
                        asyncApplySkippedByPlayerMode.incrementAndGet()
                        continue
                    }
                    invokeRenderer(renderer, method, formatted, source, normalized.length)
                }
                return@post
            }
            val coveredTargets = snapshot
                .filter { (_, state) ->
                    state.normalizedText.isNotEmpty() &&
                        normalized.contains(state.normalizedText) &&
                        isCueCompatible(state)
                }
                .sortedBy { (_, state) -> state.sequence }
            if (coveredTargets.isEmpty()) return@post
            AlignDiag.log {
                "refresh mode=covered source=$source cueIndices=$cueIndices targets=${coveredTargets.size} " +
                    "orig=${AlignDiag.textSummary(normalized)}"
            }
            for ((renderer, state) in coveredTargets.dropLast(1)) {
                val method = state.method ?: continue
                if (!PlayerModeGuard.isTranslationAllowed(renderer as? View, "async_apply")) {
                    asyncApplySkippedByPlayerMode.incrementAndGet()
                    continue
                }
                invokeRenderer(renderer, method, "", source, normalized.length)
            }
            val anchor = coveredTargets.last()
            val anchorMethod = anchor.second.method ?: return@post
            if (!PlayerModeGuard.isTranslationAllowed(anchor.first as? View, "async_apply")) {
                asyncApplySkippedByPlayerMode.incrementAndGet()
                return@post
            }
            invokeRenderer(anchor.first, anchorMethod, formatted, source, normalized.length)
        }
    }

    private fun applySubtitleHorizontalPadding(renderer: Any) {
        val view = renderer as? View ?: return
        val original = synchronized(originalHorizontalPaddings) {
            originalHorizontalPaddings.getOrPut(view) { view.paddingLeft to view.paddingRight }
        }
        if (PolyglotCore.config.subtitleCenterAlignEnabled) {
            val minPadPx = (SUBTITLE_HORIZONTAL_PADDING_DP * view.resources.displayMetrics.density + 0.5f).toInt()
            val targetLeft = maxOf(original.first, minPadPx)
            val targetRight = maxOf(original.second, minPadPx)
            if (view.paddingLeft != targetLeft || view.paddingRight != targetRight) {
                view.setPadding(targetLeft, view.paddingTop, targetRight, view.paddingBottom)
            }
        } else if (view.paddingLeft != original.first || view.paddingRight != original.second) {
            view.setPadding(original.first, view.paddingTop, original.second, view.paddingBottom)
        }
    }

    private fun restoreSubtitleHorizontalPadding(renderer: Any) {
        val view = renderer as? View ?: return
        val original = synchronized(originalHorizontalPaddings) {
            originalHorizontalPaddings[view]
        } ?: return
        if (view.paddingLeft != original.first || view.paddingRight != original.second) {
            view.setPadding(original.first, view.paddingTop, original.second, view.paddingBottom)
        }
    }

    private fun invokeRenderer(
        renderer: Any,
        method: Method,
        text: CharSequence,
        source: String,
        originalLength: Int,
        applyPadding: Boolean = true,
    ) {
        runCatching {
            if (applyPadding) {
                applySubtitleHorizontalPadding(renderer)
            } else {
                restoreSubtitleHorizontalPadding(renderer)
            }
            withApplyingTranslatedText {
                method.invoke(renderer, text)
            }
        }.onSuccess {
            if (text.isNotEmpty()) {
                asyncApplied.incrementAndGet()
                logV(TAG, "Refreshed visible caption from $source, length=$originalLength")
            }
        }.onFailure { e ->
            logW(TAG, "Unable to refresh visible caption", e)
        }
    }

    private fun extractTimelineCues(result: Any?): List<CaptionCue> {
        if (result == null) return emptyList()
        val lists = result.instanceFieldValues()
            .filterIsInstance<List<*>>()
            .filter { it.isNotEmpty() }
        val texts = lists.firstOrNull { list -> list.any { it is CharSequence } } ?: return emptyList()
        val timeLists = lists.filter { list -> list.all { it is Number } }
        if (timeLists.size < 2) return emptyList()
        val (starts, ends) = orderedTimelineTimeLists(timeLists[0], timeLists[1])
        val size = minOf(starts.size, ends.size, texts.size)
        if (size == 0) return emptyList()
        val cues = ArrayList<CaptionCue>(size)
        for (index in 0 until size) {
            val text = texts[index] as? CharSequence ?: continue
            val normalized = CaptionCue.normalize(text.toString())
            if (normalized.isEmpty()) continue
            cues.add(
                CaptionCue(
                    videoId = "",
                    startMs = (starts[index] as? Number)?.toLong() ?: CaptionCue.UNKNOWN_TIME_MS,
                    endMs = (ends[index] as? Number)?.toLong() ?: CaptionCue.UNKNOWN_TIME_MS,
                    text = normalized,
                ),
            )
        }
        return cues
    }

    private fun extractCueList(arg: Any?): List<CaptionCue> {
        val list = arg as? List<*> ?: return emptyList()
        return list.mapNotNull { item ->
            item?.toCaptionCue()
        }
    }

    private fun Any.toCaptionCue(): CaptionCue? {
        val texts = instanceFieldValues()
            .filterIsInstance<CharSequence>()
            .map { CaptionCue.normalize(it.toString()) }
            .filter { it.isNotEmpty() }
        if (texts.any { it.startsWith("LithoView:") }) {
            return null
        }
        val text = texts.maxByOrNull { it.length } ?: return null
        return CaptionCue(
            videoId = "",
            startMs = firstInstanceFieldValue<Long>() ?: CaptionCue.UNKNOWN_TIME_MS,
            endMs = CaptionCue.UNKNOWN_TIME_MS,
            text = text,
            windowId = firstInstanceFieldValue<Int>() ?: CaptionCue.UNKNOWN_WINDOW_ID,
        )
    }

    private fun orderedTimelineTimeLists(first: List<*>, second: List<*>): Pair<List<*>, List<*>> {
        val comparableSize = minOf(first.size, second.size)
        var firstBeforeSecond = 0
        var secondBeforeFirst = 0
        for (index in 0 until comparableSize) {
            val a = (first[index] as? Number)?.toLong() ?: continue
            val b = (second[index] as? Number)?.toLong() ?: continue
            if (a <= b) firstBeforeSecond++ else secondBeforeFirst++
        }
        return if (firstBeforeSecond >= secondBeforeFirst) {
            first to second
        } else {
            second to first
        }
    }

    private inline fun <reified T> Any.firstInstanceFieldValue(): T? =
        instanceFieldValues().firstNotNullOfOrNull { it as? T }

    private fun Any.instanceFieldValues(): List<Any?> {
        val values = ArrayList<Any?>()
        var clazz: Class<*>? = javaClass
        while (clazz != null) {
            for (field in clazz.declaredFields) {
                if (Modifier.isStatic(field.modifiers)) continue
                values += field.getValueOrNull(this)
            }
            clazz = clazz.superclass
        }
        return values
    }

    private fun Field.getValueOrNull(instance: Any): Any? =
        runCatching {
            isAccessible = true
            get(instance)
        }.getOrNull()

    private fun Class<*>.hasInstanceFieldAssignableTo(type: Class<*>): Boolean {
        var clazz: Class<*>? = this
        while (clazz != null) {
            for (field in clazz.declaredFields) {
                if (!Modifier.isStatic(field.modifiers) && type.isAssignableFrom(field.type)) {
                    return true
                }
            }
            clazz = clazz.superclass
        }
        return false
    }

    private fun logObservedCueCount(newCueCount: Int, source: String) {
        if (newCueCount <= 0) return
        val total = session.observedCueCount()
        if (total <= 5 || total % 25 == 0) {
            logV(TAG, "Observed $newCueCount new caption cue(s) from $source, total=$total")
        }
    }
}
