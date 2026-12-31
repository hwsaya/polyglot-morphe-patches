package icu.nullptr.polyglot.extension;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.net.Uri;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import icu.nullptr.polyglot.captions.CaptionPipeline;
import icu.nullptr.polyglot.captions.TranslationScheduler;
import icu.nullptr.polyglot.core.PolyglotCore;
import icu.nullptr.polyglot.settings.PlayerQuickPanel;

public final class PlayerControlsController {
    private static final String[] SUBTITLE_BUTTON_IDS = new String[]{
            "player_subtitle_button",
            "subtitle_button"
    };
    private static final String TOGGLE_BUTTON_TAG = "polyglot_player_toggle_button";
    private static final String ICON_DRAWABLE_NAME = "polyglot_outline_translate_24";
    private static final String ENTRY_TITLE = "PolyglotYT";

    private static final Set<View> BOUND_CC_BUTTONS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<View> OBSERVED_ROOTS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<ImageButton> TOGGLE_BUTTONS = Collections.newSetFromMap(new WeakHashMap<>());

    private PlayerControlsController() {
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
            decor.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                tryBindInRoot(decor);
                updateSettingsEntrySubtitleInRoot(decor);
            });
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

    public static void refreshToggleVisuals() {
        boolean enabled = PolyglotCore.isInitialized() && PolyglotCore.INSTANCE.getConfig().getEnabled();
        synchronized (TOGGLE_BUTTONS) {
            for (ImageButton btn : TOGGLE_BUTTONS) {
                if (btn != null) {
                    applyToggleVisual(btn, enabled);
                }
            }
        }
    }

    public static void updateSettingsEntrySubtitle(@NonNull Activity activity) {
        Window window = activity.getWindow();
        if (window == null) {
            return;
        }
        View decor = window.getDecorView();
        if (decor != null) {
            decor.post(() -> updateSettingsEntrySubtitleInRoot(decor));
        }
    }

    private static void updateSettingsEntrySubtitleInRoot(@NonNull View root) {
        if (!PolyglotCore.isInitialized()) {
            return;
        }
        String activityName = root.getContext() != null ? root.getContext().getClass().getName() : "";
        if (!activityName.toLowerCase().contains("settings")) {
            return;
        }
        String subtitle = PolyglotCore.getEntrySubtitle();
        updateEntrySubtitleRecursive(root, subtitle);
    }

    private static void updateEntrySubtitleRecursive(@NonNull View view, @NonNull String subtitle) {
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            View titleView = group.findViewById(android.R.id.title);
            View summaryView = group.findViewById(android.R.id.summary);
            if (titleView instanceof TextView && summaryView instanceof TextView) {
                CharSequence titleText = ((TextView) titleView).getText();
                if (titleText != null && ENTRY_TITLE.equals(titleText.toString())) {
                    TextView summaryTv = (TextView) summaryView;
                    if (!subtitle.equals(String.valueOf(summaryTv.getText()))) {
                        summaryTv.setText(subtitle);
                    }
                    if (summaryTv.getVisibility() != View.VISIBLE) {
                        summaryTv.setVisibility(View.VISIBLE);
                    }
                    return;
                }
            }
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child != null) {
                    updateEntrySubtitleRecursive(child, subtitle);
                }
            }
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
                bindLongClickOnCc(button, name);
                tryInjectToggleButton(button);
                return;
            }
        }
    }

    private static void bindLongClickOnCc(@NonNull View button, @NonNull String resName) {
        boolean newlyBound;
        synchronized (BOUND_CC_BUTTONS) {
            newlyBound = BOUND_CC_BUTTONS.add(button);
        }
        if (!newlyBound) {
            return;
        }
        button.setLongClickable(true);
        button.setOnLongClickListener(v -> {
            PolyglotRuntime.logI("[PlayerControls] Long-press CC triggered on " + resName);
            PlayerQuickPanel.show(v.getContext(), () -> openSettingsHost(v.getContext()));
            return true;
        });
        PolyglotRuntime.logI("[PlayerControls] Bound long-press settings entry to " + resName);
    }

    private static void tryInjectToggleButton(@NonNull View ccButton) {
        ViewParent parent = ccButton.getParent();
        if (!(parent instanceof LinearLayout)) {
            return;
        }
        LinearLayout bar = (LinearLayout) parent;
        if (bar.findViewWithTag(TOGGLE_BUTTON_TAG) != null) {
            return;
        }
        int iconResId = PolyglotCore.getDrawableResId(ICON_DRAWABLE_NAME);
        if (iconResId == 0) {
            return;
        }
        try {
            Context ctx = ccButton.getContext();
            ImageButton toggleBtn = new ImageButton(ctx);
            toggleBtn.setTag(TOGGLE_BUTTON_TAG);
            toggleBtn.setImageResource(iconResId);
            toggleBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            toggleBtn.setContentDescription(PolyglotCore.INSTANCE.getRes().getString("player_toggle_desc"));
            TypedValue out = new TypedValue();
            if (ctx.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, out, true) && out.resourceId != 0) {
                toggleBtn.setBackgroundResource(out.resourceId);
            } else {
                toggleBtn.setBackgroundColor(Color.TRANSPARENT);
            }
            toggleBtn.setPadding(
                    ccButton.getPaddingLeft(),
                    ccButton.getPaddingTop(),
                    ccButton.getPaddingRight(),
                    ccButton.getPaddingBottom()
            );

            LinearLayout.LayoutParams lp;
            ViewGroup.LayoutParams ccLp = ccButton.getLayoutParams();
            if (ccLp instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams src = (LinearLayout.LayoutParams) ccLp;
                lp = new LinearLayout.LayoutParams(src.width, src.height);
                lp.gravity = src.gravity;
                lp.setMargins(src.leftMargin, src.topMargin, src.rightMargin, src.bottomMargin);
            } else {
                int size = ccLp != null && ccLp.width > 0 ? ccLp.width : dp(ctx, 44);
                int height = ccLp != null && ccLp.height > 0 ? ccLp.height : dp(ctx, 44);
                lp = new LinearLayout.LayoutParams(size, height);
            }

            boolean enabled = PolyglotCore.isInitialized() && PolyglotCore.INSTANCE.getConfig().getEnabled();
            applyToggleVisual(toggleBtn, enabled);

            toggleBtn.setOnClickListener(v -> {
                if (!PolyglotCore.isInitialized()) {
                    return;
                }
                boolean next = !PolyglotCore.INSTANCE.getConfig().getEnabled();
                PolyglotCore.INSTANCE.getConfig().setEnabled(next);
                TranslationScheduler.INSTANCE.onEnabledChanged(next);
                CaptionPipeline.reapplyVisibleStyle();
                refreshToggleVisuals();
                String toastText = PolyglotCore.INSTANCE.getRes().getString(
                        next ? "player_toggle_on" : "player_toggle_off"
                );
                Toast.makeText(v.getContext(), toastText, Toast.LENGTH_SHORT).show();
                PolyglotRuntime.logI("[PlayerControls] Toggled bilingual subtitles: enabled=" + next);
            });
            toggleBtn.setOnLongClickListener(v -> {
                PlayerQuickPanel.show(v.getContext(), () -> openSettingsHost(v.getContext()));
                return true;
            });

            int ccIndex = bar.indexOfChild(ccButton);
            if (ccIndex < 0) {
                return;
            }
            bar.addView(toggleBtn, ccIndex, lp);
            synchronized (TOGGLE_BUTTONS) {
                TOGGLE_BUTTONS.add(toggleBtn);
            }
            PolyglotRuntime.logI("[PlayerControls] Injected Polyglot toggle button beside CC (index=" + ccIndex + ")");
        } catch (Throwable t) {
            PolyglotRuntime.logW("[PlayerControls] Toggle injection skipped, falling back to long-press CC: " + t.getMessage());
        }
    }

    private static void applyToggleVisual(@NonNull ImageButton btn, boolean enabled) {
        btn.setColorFilter(enabled ? Color.WHITE : Color.parseColor("#88FFFFFF"), PorterDuff.Mode.SRC_IN);
        btn.setAlpha(enabled ? 1.0f : 0.45f);
    }

    public static void openSettingsHost(@NonNull Context context) {
        try {
            Intent intent = new Intent();
            intent.setClassName(context.getPackageName(), PolyglotSettingsHost.HOST_ACTIVITY_CLASS);
            intent.setData(Uri.parse(PolyglotSettingsHost.SETTINGS_INTENT_DATA));
            if (!(context instanceof Activity)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            PolyglotRuntime.logI("[PlayerControls] Opening " + PolyglotSettingsHost.HOST_ACTIVITY_CLASS);
            context.startActivity(intent);
        } catch (Throwable t) {
            PolyglotRuntime.logE("[PlayerControls] Failed to launch settings host", t);
        }
    }

    private static int dp(@NonNull Context context, int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                context.getResources().getDisplayMetrics()
        ));
    }
}
