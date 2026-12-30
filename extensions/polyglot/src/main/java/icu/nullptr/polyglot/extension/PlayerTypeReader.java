package icu.nullptr.polyglot.extension;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.reflect.Method;

public final class PlayerTypeReader {
    private static final String MORPHE_PLAYER_TYPE_CLASS = "app.morphe.extension.youtube.shared.PlayerType";

    private static volatile boolean reflectionResolved = false;
    private static volatile Method getCurrentMethod = null;
    private static volatile String reflectionFailureReason = null;

    public static final class Snapshot {
        @NonNull
        public final String source;
        @NonNull
        public final String stateName;
        public final boolean allowTranslation;
        @Nullable
        public final String detail;

        public Snapshot(@NonNull String source, @NonNull String stateName, boolean allowTranslation, @Nullable String detail) {
            this.source = source;
            this.stateName = stateName;
            this.allowTranslation = allowTranslation;
            this.detail = detail;
        }

        @NonNull
        @Override
        public String toString() {
            if (detail != null && !detail.isEmpty()) {
                return source + ":" + stateName + "(allow=" + allowTranslation + "," + detail + ")";
            }
            return source + ":" + stateName + "(allow=" + allowTranslation + ")";
        }
    }

    private PlayerTypeReader() {
    }

    private static void ensureReflectionResolved() {
        if (reflectionResolved) {
            return;
        }
        synchronized (PlayerTypeReader.class) {
            if (reflectionResolved) {
                return;
            }
            try {
                Class<?> playerTypeClass = Class.forName(MORPHE_PLAYER_TYPE_CLASS);
                Method method = playerTypeClass.getMethod("getCurrent");
                getCurrentMethod = method;
                PolyglotRuntime.logI("PlayerTypeReader bound to " + MORPHE_PLAYER_TYPE_CLASS + "#getCurrent()");
            } catch (Throwable t) {
                reflectionFailureReason = t.getClass().getSimpleName() + ": " + t.getMessage();
                PolyglotRuntime.logW("Official Morphe PlayerType unavailable, using View/PiP fallback (" + reflectionFailureReason + ")");
            } finally {
                reflectionResolved = true;
            }
        }
    }

    @NonNull
    public static Snapshot readSnapshot(@Nullable View anchorView) {
        ensureReflectionResolved();
        Method method = getCurrentMethod;
        if (method != null) {
            try {
                Object enumObj = method.invoke(null);
                if (enumObj instanceof Enum<?>) {
                    String name = ((Enum<?>) enumObj).name();
                    boolean allow = isWatchActiveState(name);
                    return new Snapshot("MORPHE_REFLECTION", name, allow, null);
                }
                return new Snapshot("MORPHE_REFLECTION", String.valueOf(enumObj), false, "non-enum");
            } catch (Throwable t) {
                PolyglotRuntime.logW("PlayerType.getCurrent() invocation failed: " + t.getMessage());
                return fallbackFromView(anchorView, "invoke_err:" + t.getClass().getSimpleName());
            }
        }
        return fallbackFromView(anchorView, reflectionFailureReason);
    }

    private static boolean isWatchActiveState(@NonNull String stateName) {
        return "WATCH_WHILE_MAXIMIZED".equals(stateName)
                || "WATCH_WHILE_FULLSCREEN".equals(stateName)
                || "WATCH_WHILE_SLIDING_MAXIMIZED_FULLSCREEN".equals(stateName);
    }

    @NonNull
    private static Snapshot fallbackFromView(@Nullable View view, @Nullable String reason) {
        if (view == null) {
            return new Snapshot("FALLBACK_VIEW_TREE", "NO_ANCHOR_VIEW", false, reason);
        }
        Activity activity = findActivity(view.getContext());
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            if (activity.isInPictureInPictureMode()) {
                return new Snapshot("FALLBACK_VIEW_TREE", "FALLBACK_PIP", false, reason);
            }
        }
        if (!view.isAttachedToWindow() || !view.isShown()) {
            return new Snapshot("FALLBACK_VIEW_TREE", "FALLBACK_HIDDEN", false, reason);
        }
        DisplayMetrics dm = view.getResources().getDisplayMetrics();
        int minScreenDim = Math.min(dm.widthPixels, dm.heightPixels);
        int viewWidth = view.getWidth();
        if (minScreenDim > 0 && viewWidth > 0 && viewWidth < (int) (minScreenDim * 0.55f)) {
            return new Snapshot("FALLBACK_VIEW_TREE", "FALLBACK_MINI_OR_FEED", false, "w=" + viewWidth + "/" + minScreenDim);
        }
        return new Snapshot("FALLBACK_VIEW_TREE", "FALLBACK_WATCH_ACTIVE", true, "w=" + viewWidth + "/" + minScreenDim);
    }

    @Nullable
    private static Activity findActivity(@Nullable Context context) {
        Context current = context;
        int depth = 0;
        while (current instanceof ContextWrapper && depth < 12) {
            if (current instanceof Activity) {
                return (Activity) current;
            }
            current = ((ContextWrapper) current).getBaseContext();
            depth++;
        }
        return null;
    }
}
