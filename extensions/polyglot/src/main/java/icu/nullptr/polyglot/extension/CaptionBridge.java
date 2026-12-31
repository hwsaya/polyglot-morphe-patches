package icu.nullptr.polyglot.extension;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import icu.nullptr.polyglot.captions.CaptionPipeline;

public final class CaptionBridge {
    private static final WeakHashMap<View, String> LAST_RENDER_LOG_TEXT = new WeakHashMap<>();
    private static final WeakHashMap<View, String> LAST_OVERLAY_KEY = new WeakHashMap<>();
    private static volatile String lastTrackKey = null;

    private static final AtomicInteger TIMELINE_HITS = new AtomicInteger(0);
    private static final AtomicInteger RENDER_HITS = new AtomicInteger(0);
    private static final AtomicInteger OVERLAY_HITS = new AtomicInteger(0);
    private static final AtomicInteger TRACK_HITS = new AtomicInteger(0);
    private static volatile String lastRenderSummary = "none";

    private CaptionBridge() {
    }

    public static void onTimelineBuilt(@Nullable Object timeline) {
        int hit = TIMELINE_HITS.incrementAndGet();
        if (timeline == null) {
            PolyglotRuntime.logD("[Polyglot][Timeline#" + hit + "] null");
            return;
        }
        StringBuilder sizes = new StringBuilder();
        try {
            Class<?> cls = timeline.getClass();
            for (Field field : cls.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                if (List.class.isAssignableFrom(field.getType())) {
                    field.setAccessible(true);
                    Object val = field.get(timeline);
                    int size = (val instanceof List<?>) ? ((List<?>) val).size() : -1;
                    if (sizes.length() > 0) {
                        sizes.append(",");
                    }
                    sizes.append(field.getName()).append("=").append(size);
                }
            }
        } catch (Throwable t) {
            sizes.append("err=").append(t.getClass().getSimpleName());
        }
        PolyglotRuntime.logI("[Polyglot][Timeline#" + hit + "] class=" + timeline.getClass().getName() + " lists=[" + sizes + "]");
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
        try {
            result = CaptionPipeline.onCaptionRenderText(view, text, methodName);
        } catch (Throwable t) {
            PolyglotRuntime.logE("CaptionPipeline.onCaptionRenderText failed", t);
            result = text;
        }
        if (shouldLog) {
            int hit = RENDER_HITS.incrementAndGet();
            PlayerTypeReader.Snapshot snapshot = PlayerTypeReader.readSnapshot(view);
            boolean replaced = result != null && !result.toString().equals(textValue);
            String preview = shorten(textValue, 60);
            String viewName = view == null ? "null" : view.getClass().getName();
            String summary = "hit=" + hit + " replaced=" + replaced + " player=" + snapshot
                    + " len=" + textValue.length() + " text=\"" + preview + "\"";
            lastRenderSummary = summary;
            PolyglotRuntime.logI("[Polyglot][RenderText#" + hit + "] view=" + viewName + " " + summary);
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
        PlayerTypeReader.Snapshot snapshot = PlayerTypeReader.readSnapshot(view);
        String viewName = view == null ? "null" : view.getClass().getName();
        PolyglotRuntime.logI("[Polyglot][OverlayUpdate#" + hit + "] view=" + viewName + " items=" + size + " player=" + snapshot);
        try {
            CaptionPipeline.onCaptionOverlayUpdate(view, items);
        } catch (Throwable t) {
            PolyglotRuntime.logE("CaptionPipeline.onCaptionOverlayUpdate failed", t);
        }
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
    public static String getDiagnosticCounters() {
        return "timeline=" + TIMELINE_HITS.get()
                + ", render=" + RENDER_HITS.get()
                + ", overlay=" + OVERLAY_HITS.get()
                + ", track=" + TRACK_HITS.get();
    }

    @NonNull
    public static String getLastRenderSummary() {
        return lastRenderSummary;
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
