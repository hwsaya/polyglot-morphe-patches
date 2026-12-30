package icu.nullptr.polyglot.extension;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public final class PolyglotSettingsActivity extends Activity {
    private TextView statusView;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        PolyglotRuntime.logI("[Phase0][SettingsActivity] onCreate orientation=" + getResources().getConfiguration().orientation);

        ScrollView scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(Color.parseColor("#121212"));
        scrollView.setFillViewport(true);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        container.setPadding(pad, dp(48), pad, dp(32));

        TextView title = new TextView(this);
        title.setText("PolyglotYT Phase 0 Spike");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        container.addView(title);

        statusView = new TextView(this);
        statusView.setTextColor(Color.parseColor("#D0D0D0"));
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        statusLp.topMargin = dp(16);
        container.addView(statusView, statusLp);

        EditText imeTestInput = new EditText(this);
        imeTestInput.setHint("IME & rotation stability check input");
        imeTestInput.setTextColor(Color.WHITE);
        imeTestInput.setHintTextColor(Color.parseColor("#888888"));
        imeTestInput.setBackgroundColor(Color.parseColor("#242424"));
        imeTestInput.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        inputLp.topMargin = dp(20);
        container.addView(imeTestInput, inputLp);

        LinearLayout buttonRow = new LinearLayout(this);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);
        buttonRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        rowLp.topMargin = dp(20);

        Button refreshBtn = new Button(this);
        refreshBtn.setText("Refresh Status");
        refreshBtn.setOnClickListener(v -> refreshStatusText());
        buttonRow.addView(refreshBtn);

        Button closeBtn = new Button(this);
        closeBtn.setText("Close");
        closeBtn.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        closeLp.leftMargin = dp(12);
        buttonRow.addView(closeBtn, closeLp);

        container.addView(buttonRow, rowLp);
        scrollView.addView(container);
        setContentView(scrollView);

        refreshStatusText();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        PolyglotRuntime.logI("[Phase0][SettingsActivity] onConfigurationChanged orientation=" + newConfig.orientation);
        refreshStatusText();
    }

    private void refreshStatusText() {
        if (statusView == null) {
            return;
        }
        PlayerTypeReader.Snapshot snapshot = PlayerTypeReader.readSnapshot(statusView);
        String text = "Host Package: " + getPackageName()
                + "\nYouTube Version: " + PolyglotRuntime.getYouTubeVersion()
                + "\nRuntime Initialized: " + PolyglotRuntime.isInitialized()
                + " (calls=" + PolyglotRuntime.getInitCallCount() + ")"
                + "\nInit Source: " + PolyglotRuntime.getInitSource()
                + "\nPlayerType Snapshot: " + snapshot
                + "\nHook Counters: " + CaptionBridge.getDiagnosticCounters()
                + "\nLast Render: " + CaptionBridge.getLastRenderSummary()
                + "\nOrientation: " + getResources().getConfiguration().orientation;
        statusView.setText(text);
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                getResources().getDisplayMetrics()
        ));
    }
}
