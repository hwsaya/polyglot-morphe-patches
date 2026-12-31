package icu.nullptr.polyglot.extension;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.MenuItem;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import icu.nullptr.polyglot.settings.PolyglotSettingsScreen;

public final class PolyglotSettingsHost {
    public static final String HOST_ACTIVITY_CLASS = "com.google.android.libraries.social.licenses.LicenseActivity";
    public static final String SETTINGS_INTENT_DATA = "polyglot_settings_intent";
    public static final String EXTRA_POLYGLOT_HOST = "polyglot_settings_host";

    private PolyglotSettingsHost() {
    }

    public static boolean shouldIntercept(@Nullable Activity activity) {
        if (activity == null) {
            return false;
        }
        Intent intent = activity.getIntent();
        if (intent == null) {
            return false;
        }
        String data = intent.getDataString();
        boolean matchedByData = SETTINGS_INTENT_DATA.equals(data);
        boolean matchedByExtra = intent.getBooleanExtra(EXTRA_POLYGLOT_HOST, false);
        boolean matched = matchedByData || matchedByExtra;
        if (matched) {
            PolyglotRuntime.logI("[SettingsHost] Intercepted LicenseActivity.onCreate");
        }
        return matched;
    }

    public static boolean shouldGuardLifecycle(@Nullable Activity activity, @NonNull String methodName) {
        if (activity == null || !shouldInterceptSilent(activity)) {
            return false;
        }
        PolyglotRuntime.logD("[SettingsHost] Guarded LicenseActivity." + methodName + " -> super");
        return true;
    }

    public static boolean onOptionsItemSelected(@Nullable Activity activity, @Nullable MenuItem item) {
        if (activity != null && item != null && item.getItemId() == android.R.id.home) {
            if (!PolyglotSettingsScreen.handleBackPressed(activity)) {
                activity.finish();
            }
            return true;
        }
        return false;
    }

    public static boolean onBackPressed(@Nullable Activity activity) {
        if (activity == null || !shouldInterceptSilent(activity)) {
            return false;
        }
        return PolyglotSettingsScreen.handleBackPressed(activity);
    }

    public static boolean onActivityResult(
            @Nullable Activity activity,
            int requestCode,
            int resultCode,
            @Nullable Intent data
    ) {
        if (activity == null || !shouldInterceptSilent(activity)) {
            return false;
        }
        return PolyglotSettingsScreen.onActivityResult(activity, requestCode, resultCode, data);
    }

    public static void onDestroy(@Nullable Activity activity) {
        if (activity == null || !shouldInterceptSilent(activity)) {
            return;
        }
        PolyglotSettingsScreen.detach(activity);
    }

    public static boolean isPolyglotSettingsActivity(@Nullable Activity activity) {
        if (activity == null) {
            return false;
        }
        return HOST_ACTIVITY_CLASS.equals(activity.getClass().getName()) && shouldInterceptSilent(activity);
    }

    private static boolean shouldInterceptSilent(@NonNull Activity activity) {
        Intent intent = activity.getIntent();
        if (intent == null) {
            return false;
        }
        return SETTINGS_INTENT_DATA.equals(intent.getDataString())
                || intent.getBooleanExtra(EXTRA_POLYGLOT_HOST, false);
    }

    public static void attach(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
        PolyglotSettingsScreen.attach(activity, savedInstanceState);
    }
}
