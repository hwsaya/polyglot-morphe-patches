package icu.nullptr.polyglot.extension;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import icu.nullptr.polyglot.captions.CaptionPipeline;

public final class CaptionBridge {
    private static final WeakHashMap<View, String> LAST_RENDER_LOG_TEXT = new WeakHashMap<>();
    private static final WeakHashMap<View, String> LAST_OVERLAY_KEY = new WeakHashMap<>();
    private static volatile String lastTrackKey = null;

    private static final AtomicInteger RENDER_HITS = new AtomicInteger(0);
    private static final AtomicInteger OVERLAY_HITS = new AtomicInteger(0);
    private static final AtomicInteger TRACK_HITS = new AtomicInteger(0);

    private CaptionBridge() {
    }

    public static void onTimelineBuilt(@Nullable Object timeline) {
        if (timeline == null) {
            PolyglotRuntime.logD("[Polyglot][Timeline] null");
            return;
        }
        try {
            CaptionPipeline.onTimelineBuilt(timeline);
        } catch (Throwable t) {
            PolyglotRuntime.logE("CaptionPipeline.onTimelineBuilt failed", t);
        }
    }

    @Nullable
    public static CharSequence onCaptionRenderText(
            @Nullable View view,
            @Nullable CharSequence text,
            @Nullable String methodName
    ) {
        String textValue = text == null ? "" : text.toString();
        boolean shouldLog = true;
        if (view != null) {
            synchronized (LAST_RENDER_LOG_TEXT) {
                String prev = LAST_RENDER_LOG_TEXT.get(view);
                if (textValue.equals(prev)) {
                    shouldLog = false;
                } else {
                    LAST_RENDER_LOG_TEXT.put(view, textValue);
                }
            }
            if (shouldLog) {
                PlayerControlsController.tryAttachFromAnyView(view);
            }
        }
        CharSequence result = text;
        String playerSummary = "skipped";
        try {
            CaptionPipeline.RenderTextOutcome outcome =
                    CaptionPipeline.onCaptionRenderTextWithSummary(view, text, methodName);
            result = outcome.getText();
            playerSummary = outcome.getPlayerSummary();
        } catch (Throwable t) {
            PolyglotRuntime.logE("CaptionPipeline.onCaptionRenderText failed", t);
            result = text;
        }
        if (shouldLog) {
            int hit = RENDER_HITS.incrementAndGet();
            boolean replaced = result != null && !result.toString().equals(textValue);
            String preview = shorten(textValue, 60);
            String viewName = view == null ? "null" : view.getClass().getName();
            PolyglotRuntime.logI("[Polyglot][RenderText#" + hit + "] view=" + viewName
                    + " hit=" + hit + " replaced=" + replaced + " player=" + playerSummary
                    + " len=" + textValue.length() + " text=\"" + preview + "\"");
        }
        return result;
    }

    public static void onCaptionOverlayUpdate(@Nullable View view, @Nullable List<?> items) {
        int size = items == null ? -1 : items.size();
        Object first = (items != null && !items.isEmpty()) ? items.get(0) : null;
        String key = size + ":" + (first == null ? "null" : System.identityHashCode(first));
        if (view != null) {
            synchronized (LAST_OVERLAY_KEY) {
                String prev = LAST_OVERLAY_KEY.get(view);
                if (key.equals(prev)) {
                    return;
                }
                LAST_OVERLAY_KEY.put(view, key);
            }
            PlayerControlsController.tryAttachFromAnyView(view);
        }
        int hit = OVERLAY_HITS.incrementAndGet();
        String playerSummary = "skipped";
        try {
            playerSummary = CaptionPipeline.onCaptionOverlayUpdateWithSummary(view, items);
        } catch (Throwable t) {
            PolyglotRuntime.logE("CaptionPipeline.onCaptionOverlayUpdate failed", t);
        }
        String viewName = view == null ? "null" : view.getClass().getName();
        PolyglotRuntime.logI("[Polyglot][OverlayUpdate#" + hit + "] view=" + viewName
                + " items=" + size + " player=" + playerSummary);
    }

    public static void onCaptionTrackState(@Nullable Object track) {
        String key = track == null ? "null" : (track.getClass().getName() + "@" + System.identityHashCode(track) + ":" + track);
        if (key.equals(lastTrackKey)) {
            return;
        }
        lastTrackKey = key;
        int hit = TRACK_HITS.incrementAndGet();
        String trackClass = track == null ? "null" : track.getClass().getName();
        String preview = track == null ? "null" : shorten(String.valueOf(track), 100);
        PolyglotRuntime.logI("[Polyglot][TrackState#" + hit + "] class=" + trackClass + " value=\"" + preview + "\"");
        try {
            CaptionPipeline.onCaptionTrackState(track);
        } catch (Throwable t) {
            PolyglotRuntime.logE("CaptionPipeline.onCaptionTrackState failed", t);
        }
    }

    @NonNull
    private static String shorten(@NonNull String input, int maxLen) {
        String singleLine = input.replace('\n', ' ').replace('\r', ' ');
        if (singleLine.length() <= maxLen) {
            return singleLine;
        }
        return singleLine.substring(0, maxLen) + "...";
    }
}
