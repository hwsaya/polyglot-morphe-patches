package icu.nullptr.polyglot.extension;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

public final class PlayerControlsStub {
    private static final String[] SUBTITLE_BUTTON_IDS = new String[]{
            "player_subtitle_button",
            "subtitle_button"
    };

    private static final Set<View> BOUND_BUTTONS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<View> OBSERVED_ROOTS = Collections.newSetFromMap(new WeakHashMap<>());

    private PlayerControlsStub() {
    }

    public static void attachToActivity(@NonNull Activity activity) {
        Window window = activity.getWindow();
        if (window == null) {
            return;
        }
        View decor = window.getDecorView();
        if (decor == null) {
            return;
        }
        tryBindInRoot(decor);
        boolean shouldObserve;
        synchronized (OBSERVED_ROOTS) {
            shouldObserve = OBSERVED_ROOTS.add(decor);
        }
        if (shouldObserve) {
            decor.getViewTreeObserver().addOnGlobalLayoutListener(() -> tryBindInRoot(decor));
        }
    }

    public static void tryAttachFromAnyView(@Nullable View view) {
        if (view == null) {
            return;
        }
        View root = view.getRootView();
        if (root != null) {
            tryBindInRoot(root);
        }
    }

    private static void tryBindInRoot(@NonNull View root) {
        Context context = root.getContext();
        if (context == null) {
            return;
        }
        String pkg = context.getPackageName();
        for (String name : SUBTITLE_BUTTON_IDS) {
            int resId = context.getResources().getIdentifier(name, "id", pkg);
            if (resId == 0) {
                continue;
            }
            View button = root.findViewById(resId);
            if (button != null) {
                bindLongClick(button, name);
                return;
            }
        }
    }

    private static void bindLongClick(@NonNull View button, @NonNull String resName) {
        boolean newlyBound;
        synchronized (BOUND_BUTTONS) {
            newlyBound = BOUND_BUTTONS.add(button);
        }
        if (!newlyBound) {
            return;
        }
        button.setLongClickable(true);
        button.setOnLongClickListener(v -> {
            PolyglotRuntime.logI("[Phase0.5][StubEntry] Long-press triggered on " + resName);
            openSettingsHost(v.getContext());
            return true;
        });
        PolyglotRuntime.logI("[Phase0.5][StubEntry] Bound long-press stub to " + resName + " (" + button.getClass().getName() + ")");
    }

    public static void openSettingsHost(@NonNull Context context) {
        try {
            Intent intent = new Intent();
            intent.setClassName(context.getPackageName(), PolyglotSettingsHost.HOST_ACTIVITY_CLASS);
            intent.setData(Uri.parse(PolyglotSettingsHost.SETTINGS_INTENT_DATA));
            if (!(context instanceof Activity)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            PolyglotRuntime.logI("[Phase0.5][StubEntry] Starting " + PolyglotSettingsHost.HOST_ACTIVITY_CLASS
                    + " data=" + PolyglotSettingsHost.SETTINGS_INTENT_DATA);
            context.startActivity(intent);
        } catch (Throwable t) {
            PolyglotRuntime.logE("[Phase0.5][StubEntry] Failed to launch settings host", t);
        }
    }
}
