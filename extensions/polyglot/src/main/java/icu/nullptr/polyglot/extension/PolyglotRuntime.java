package icu.nullptr.polyglot.extension;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Bundle;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import icu.nullptr.polyglot.core.PolyglotCore;

public final class PolyglotRuntime {
    public static final String TAG = "PolyglotMorphe";

    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);
    private static final AtomicInteger INIT_CALL_COUNT = new AtomicInteger(0);
    private static volatile Context appContext;
    private static volatile String youtubeVersion = "unknown";
    private static volatile String initSource = "uninitialized";

    private PolyglotRuntime() {
    }

    public static void init(@Nullable Context context) {
        INIT_CALL_COUNT.incrementAndGet();
        if (context == null) {
            logW("PolyglotRuntime.init called with null context");
            return;
        }
        Context resolved = context.getApplicationContext();
        if (resolved == null) {
            resolved = context;
        }
        if (INITIALIZED.compareAndSet(false, true)) {
            appContext = resolved;
            initSource = context.getClass().getName();
            youtubeVersion = resolveVersionName(resolved);
            logI("PolyglotRuntime initialized from " + initSource + ", host=" + resolved.getPackageName() + " v" + youtubeVersion);
            try {
                PolyglotCore.init(resolved, youtubeVersion);
            } catch (Throwable t) {
                logE("PolyglotCore.init failed", t);
            }
            if (resolved instanceof Application) {
                registerLifecycleCallbacks((Application) resolved);
            }
        }
        if (context instanceof Activity && !PolyglotSettingsHost.isPolyglotSettingsActivity((Activity) context)) {
            PlayerControlsController.attachToActivity((Activity) context);
        }
    }

    private static void registerLifecycleCallbacks(@NonNull Application application) {
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
            }

            @Override
            public void onActivityStarted(@NonNull Activity activity) {
            }

            @Override
            public void onActivityResumed(@NonNull Activity activity) {
                if (!PolyglotSettingsHost.isPolyglotSettingsActivity(activity)) {
                    PlayerControlsController.attachToActivity(activity);
                    PlayerControlsController.updateSettingsEntrySubtitle(activity);
                }
            }

            @Override
            public void onActivityPaused(@NonNull Activity activity) {
            }

            @Override
            public void onActivityStopped(@NonNull Activity activity) {
            }

            @Override
            public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(@NonNull Activity activity) {
            }
        });
    }

    @NonNull
    private static String resolveVersionName(@NonNull Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            if (info != null && info.versionName != null) {
                return info.versionName;
            }
        } catch (Throwable t) {
            logW("Failed to resolve host versionName: " + t.getMessage());
        }
        return "unknown";
    }

    @Nullable
    public static Context getAppContext() {
        return appContext;
    }

    @NonNull
    public static String getYouTubeVersion() {
        return youtubeVersion;
    }

    @NonNull
    public static String getInitSource() {
        return initSource;
    }

    public static boolean isInitialized() {
        return INITIALIZED.get();
    }

    public static int getInitCallCount() {
        return INIT_CALL_COUNT.get();
    }

    public static void logD(@NonNull String message) {
        Log.d(TAG, message);
    }

    public static void logI(@NonNull String message) {
        Log.i(TAG, message);
    }

    public static void logW(@NonNull String message) {
        Log.w(TAG, message);
    }

    public static void logE(@NonNull String message, @Nullable Throwable throwable) {
        Log.e(TAG, message, throwable);
    }
}
