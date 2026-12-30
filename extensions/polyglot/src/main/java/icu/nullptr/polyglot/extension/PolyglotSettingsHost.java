package icu.nullptr.polyglot.extension;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.concurrent.atomic.AtomicInteger;

import icu.nullptr.polyglot.captions.CaptionPipeline;
import icu.nullptr.polyglot.core.PolyglotCore;

public final class PolyglotSettingsHost {
    public static final String HOST_ACTIVITY_CLASS = "com.google.android.libraries.social.licenses.LicenseActivity";
    public static final String SETTINGS_INTENT_DATA = "polyglot_settings_intent";
    public static final String EXTRA_POLYGLOT_HOST = "polyglot_settings_host";

    private static final AtomicInteger ATTACH_COUNT = new AtomicInteger(0);
    private static volatile String savedDraftText = "";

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
            PolyglotRuntime.logI("[Phase1][SettingsHost] Intercepted LicenseActivity.onCreate (data=" + data + ", extra=" + matchedByExtra + ")");
        } else {
            PolyglotRuntime.logD("[Phase1][SettingsHost] Passthrough LicenseActivity.onCreate (data=" + data + ")");
        }
        return matched;
    }

    public static boolean shouldGuardLifecycle(@Nullable Activity activity, @NonNull String methodName) {
        if (activity == null || !shouldInterceptSilent(activity)) {
            return false;
        }
        PolyglotRuntime.logI("[Phase1][SettingsHost] Guarded LicenseActivity." + methodName + " -> super");
        return true;
    }

    public static boolean onOptionsItemSelected(@Nullable Activity activity, @Nullable MenuItem item) {
        if (activity != null && item != null && item.getItemId() == android.R.id.home) {
            PolyglotRuntime.logI("[Phase1][SettingsHost] Handled ActionBar home click -> finish");
            activity.finish();
            return true;
        }
        return false;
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
        int count = ATTACH_COUNT.incrementAndGet();
        boolean recreated = savedInstanceState != null;
        int orientation = activity.getResources().getConfiguration().orientation;
        PolyglotRuntime.logI("[Phase1][SettingsHost] attach #" + count
                + " orientation=" + orientation
                + " recreated=" + recreated
                + " coreInit=" + PolyglotCore.isInitialized()
                + " prefCounter=" + PolyglotCore.getPrefTestCounter());

        activity.setTitle("PolyglotYT");

        ScrollView scrollView = new ScrollView(activity);
        scrollView.setBackgroundColor(Color.parseColor("#121212"));
        scrollView.setFillViewport(true);

        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(activity, 20);
        container.setPadding(pad, dp(activity, 48), pad, dp(activity, 32));

        TextView title = new TextView(activity);
        title.setText("PolyglotYT Phase 1 Core Diagnostics");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        container.addView(title);

        TextView statusView = new TextView(activity);
        statusView.setTextColor(Color.parseColor("#D0D0D0"));
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        statusLp.topMargin = dp(activity, 16);
        container.addView(statusView, statusLp);

        EditText draftInput = new EditText(activity);
        draftInput.setHint("Rotation & IME state recovery check input");
        draftInput.setTextColor(Color.WHITE);
        draftInput.setHintTextColor(Color.parseColor("#888888"));
        draftInput.setBackgroundColor(Color.parseColor("#242424"));
        draftInput.setPadding(dp(activity, 12), dp(activity, 12), dp(activity, 12), dp(activity, 12));
        if (!savedDraftText.isEmpty()) {
            draftInput.setText(savedDraftText);
            draftInput.setSelection(savedDraftText.length());
        }
        draftInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                savedDraftText = s == null ? "" : s.toString();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        inputLp.topMargin = dp(activity, 16);
        container.addView(draftInput, inputLp);

        LinearLayout buttonRow = new LinearLayout(activity);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);
        buttonRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        rowLp.topMargin = dp(activity, 16);

        Button prefTestBtn = new Button(activity);
        prefTestBtn.setText("Pref +1");
        prefTestBtn.setOnClickListener(v -> {
            PolyglotCore.incrementPrefTestCounter();
            updateStatusText(activity, statusView, count, recreated);
        });
        buttonRow.addView(prefTestBtn);

        Button refreshBtn = new Button(activity);
        refreshBtn.setText("Refresh");
        refreshBtn.setOnClickListener(v -> updateStatusText(activity, statusView, count, recreated));
        LinearLayout.LayoutParams refreshLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        refreshLp.leftMargin = dp(activity, 8);
        buttonRow.addView(refreshBtn, refreshLp);

        Button closeBtn = new Button(activity);
        closeBtn.setText("Close");
        closeBtn.setOnClickListener(v -> activity.finish());
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        closeLp.leftMargin = dp(activity, 8);
        buttonRow.addView(closeBtn, closeLp);

        container.addView(buttonRow, rowLp);
        scrollView.addView(container);
        activity.setContentView(scrollView);

        updateStatusText(activity, statusView, count, recreated);
    }

    private static void updateStatusText(
            @NonNull Activity activity,
            @NonNull TextView statusView,
            int attachCount,
            boolean recreated
    ) {
        PlayerTypeReader.Snapshot snapshot = PlayerTypeReader.readSnapshot(statusView);
        Intent intent = activity.getIntent();
        String data = intent == null ? "null" : String.valueOf(intent.getDataString());
        String text = "Host Activity: " + activity.getClass().getName()
                + "\nIntent Data: " + data
                + "\nAttach Count: " + attachCount + " (recreated=" + recreated + ")"
                + "\nOrientation: " + activity.getResources().getConfiguration().orientation
                + "\nYouTube Version: " + PolyglotRuntime.getYouTubeVersion()
                + "\nRuntime / Core Init: " + PolyglotRuntime.isInitialized() + " / " + PolyglotCore.isInitialized()
                + "\nConfig (SharedPrefs): " + PolyglotCore.getConfigSummary()
                + "\nPipeline: " + CaptionPipeline.getDiagnosticSummary()
                + "\nPlayerType Snapshot: " + snapshot
                + "\nHook Counters: " + CaptionBridge.getDiagnosticCounters()
                + "\nLast Render: " + CaptionBridge.getLastRenderSummary();
        statusView.setText(text);
    }

    private static int dp(@NonNull Activity activity, int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                activity.getResources().getDisplayMetrics()
        ));
    }
}
