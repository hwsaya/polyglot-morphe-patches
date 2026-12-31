package icu.nullptr.polyglot.extension;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.net.Uri;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.WeakHashMap;

import icu.nullptr.polyglot.captions.CaptionPipeline;
import icu.nullptr.polyglot.captions.TranslationScheduler;
import icu.nullptr.polyglot.core.PolyglotCore;
import icu.nullptr.polyglot.settings.PlayerQuickPanel;

public final class PlayerControlsController {
    private static final String SUBTITLE_BUTTON_PRIMARY = "player_subtitle_button";
    private static final String SUBTITLE_BUTTON_FALLBACK = "subtitle_button";
    private static final String TOGGLE_BUTTON_TAG = "polyglot_player_toggle_button";
    private static final String ICON_DRAWABLE_NAME = "polyglot_outline_translate_24";
    private static final String ENTRY_TITLE = "PolyglotYT";
    private static final long SCAN_COOLDOWN_MS = 300L;

    private static volatile int cachedPrimarySubtitleId = -1;
    private static volatile int cachedFallbackSubtitleId = -1;

    private static final WeakHashMap<Activity, ActivityBindState> ACTIVITY_STATES = new WeakHashMap<>();
    private static final Set<View> BOUND_CC_BUTTONS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<ImageButton> TOGGLE_BUTTONS = Collections.newSetFromMap(new WeakHashMap<>());

    private static final class ActivityBindState {
        final boolean isSettingsActivity;
        final WeakReference<View> decorRef;
        WeakReference<View> ccRef;
        WeakReference<ImageButton> toggleRef;
        long lastScanAtMs;
        boolean pendingScan;
        Runnable trailingScanRunnable;
        ViewTreeObserver.OnGlobalLayoutListener layoutListener;

        ActivityBindState(boolean isSettingsActivity, @NonNull View decor) {
            this.isSettingsActivity = isSettingsActivity;
            this.decorRef = new WeakReference<>(decor);
        }
    }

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
        ActivityBindState state;
        boolean newlyRegistered = false;
        synchronized (ACTIVITY_STATES) {
            state = ACTIVITY_STATES.get(activity);
            if (state == null) {
                boolean isSettings = activity.getClass().getName().toLowerCase(Locale.ROOT).contains("settings");
                state = new ActivityBindState(isSettings, decor);
                ACTIVITY_STATES.put(activity, state);
                newlyRegistered = true;
            }
        }
        final ActivityBindState finalState = state;
        if (newlyRegistered) {
            finalState.trailingScanRunnable = () -> {
                View targetDecor = finalState.decorRef.get();
                if (targetDecor == null || !targetDecor.isAttachedToWindow()) {
                    finalState.pendingScan = false;
                    return;
                }
                if (finalState.pendingScan) {
                    finalState.pendingScan = false;
                    runScanNow(targetDecor, finalState);
                }
            };
            finalState.layoutListener = () -> {
                if (finalState.isSettingsActivity) {
                    updateSettingsEntrySubtitleInRoot(decor);
                    return;
                }
                scheduleOrRunScan(decor, finalState);
            };
            decor.getViewTreeObserver().addOnGlobalLayoutListener(finalState.layoutListener);
        }
        if (finalState.isSettingsActivity) {
            updateSettingsEntrySubtitleInRoot(decor);
        } else {
            scheduleOrRunScan(decor, finalState);
        }
    }

    public static void onActivityDestroyed(@NonNull Activity activity) {
        ActivityBindState state;
        synchronized (ACTIVITY_STATES) {
            state = ACTIVITY_STATES.remove(activity);
        }
        if (state == null) {
            return;
        }
        state.pendingScan = false;
        View decor = state.decorRef.get();
        if (decor != null) {
            if (state.trailingScanRunnable != null) {
                decor.removeCallbacks(state.trailingScanRunnable);
            }
            if (state.layoutListener != null) {
                ViewTreeObserver vto = decor.getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.removeOnGlobalLayoutListener(state.layoutListener);
                }
            }
        }
        state.ccRef = null;
        state.toggleRef = null;
        state.trailingScanRunnable = null;
        state.layoutListener = null;
    }

    public static void tryAttachFromAnyView(@Nullable View view) {
        if (view == null) {
            return;
        }
        Activity activity = findActivity(view.getContext());
        if (activity != null) {
            ActivityBindState state;
            synchronized (ACTIVITY_STATES) {
                state = ACTIVITY_STATES.get(activity);
            }
            if (state != null) {
                View decor = state.decorRef.get();
                if (decor != null && !state.isSettingsActivity) {
                    scheduleOrRunScan(decor, state);
                    return;
                }
            }
        }
        View root = view.getRootView();
        if (root != null) {
            tryBindInRoot(root, null);
        }
    }

    private static void scheduleOrRunScan(@NonNull View decor, @NonNull ActivityBindState state) {
        if (isBoundCacheValid(state)) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        long elapsed = now - state.lastScanAtMs;
        if (elapsed >= SCAN_COOLDOWN_MS) {
            state.pendingScan = false;
            runScanNow(decor, state);
            return;
        }
        if (!state.pendingScan && state.trailingScanRunnable != null) {
            state.pendingScan = true;
            long delay = Math.max(1L, SCAN_COOLDOWN_MS - elapsed);
            decor.postDelayed(state.trailingScanRunnable, delay);
        }
    }

    private static void runScanNow(@NonNull View decor, @NonNull ActivityBindState state) {
        state.lastScanAtMs = SystemClock.uptimeMillis();
        tryBindInRoot(decor, state);
    }

    private static boolean isBoundCacheValid(@NonNull ActivityBindState state) {
        View cc = state.ccRef != null ? state.ccRef.get() : null;
        if (cc == null || !cc.isAttachedToWindow() || !cc.isShown()) {
            return false;
        }
        ImageButton toggle = state.toggleRef != null ? state.toggleRef.get() : null;
        if (toggle == null || !toggle.isAttachedToWindow()) {
            return false;
        }
        ViewParent ccParent = cc.getParent();
        return ccParent != null && toggle.getParent() == ccParent;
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
        if (!activity.getClass().getName().toLowerCase(Locale.ROOT).contains("settings")) {
            return;
        }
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

    private static int resolveHostId(@NonNull String entryName, boolean isPrimary) {
        int cached = isPrimary ? cachedPrimarySubtitleId : cachedFallbackSubtitleId;
        if (cached != -1) {
            return cached;
        }
        Context hostCtx = PolyglotRuntime.getAppContext();
        if (hostCtx == null) {
            return 0;
        }
        int resolved = hostCtx.getResources().getIdentifier(entryName, "id", hostCtx.getPackageName());
        if (isPrimary) {
            cachedPrimarySubtitleId = resolved;
        } else {
            cachedFallbackSubtitleId = resolved;
        }
        return resolved;
    }

    private static void tryBindInRoot(@NonNull View root, @Nullable ActivityBindState state) {
        int primaryId = resolveHostId(SUBTITLE_BUTTON_PRIMARY, true);
        if (primaryId != 0) {
            View button = root.findViewById(primaryId);
            if (button != null) {
                bindLongClickOnCc(button, SUBTITLE_BUTTON_PRIMARY);
                ImageButton toggle = tryInjectToggleButton(button);
                if (state != null) {
                    state.ccRef = new WeakReference<>(button);
                    state.toggleRef = toggle != null ? new WeakReference<>(toggle) : null;
                }
                return;
            }
        }
        int fallbackId = resolveHostId(SUBTITLE_BUTTON_FALLBACK, false);
        if (fallbackId != 0) {
            View button = root.findViewById(fallbackId);
            if (button != null) {
                bindLongClickOnCc(button, SUBTITLE_BUTTON_FALLBACK);
                ImageButton toggle = tryInjectToggleButton(button);
                if (state != null) {
                    state.ccRef = new WeakReference<>(button);
                    state.toggleRef = toggle != null ? new WeakReference<>(toggle) : null;
                }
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

    @Nullable
    private static ImageButton tryInjectToggleButton(@NonNull View ccButton) {
        ViewParent parent = ccButton.getParent();
        if (!(parent instanceof LinearLayout)) {
            return null;
        }
        LinearLayout bar = (LinearLayout) parent;
        View existing = bar.findViewWithTag(TOGGLE_BUTTON_TAG);
        if (existing instanceof ImageButton) {
            return (ImageButton) existing;
        }
        int iconResId = PolyglotCore.getDrawableResId(ICON_DRAWABLE_NAME);
        if (iconResId == 0) {
            return null;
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
                return null;
            }
            bar.addView(toggleBtn, ccIndex, lp);
            synchronized (TOGGLE_BUTTONS) {
                TOGGLE_BUTTONS.add(toggleBtn);
            }
            PolyglotRuntime.logI("[PlayerControls] Injected Polyglot toggle button beside CC (index=" + ccIndex + ")");
            return toggleBtn;
        } catch (Throwable t) {
            PolyglotRuntime.logW("[PlayerControls] Toggle injection skipped, falling back to long-press CC: " + t.getMessage());
            return null;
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

    @Nullable
    private static Activity findActivity(@Nullable Context context) {
        Context current = context;
        while (current != null) {
            if (current instanceof Activity) {
                return (Activity) current;
            }
            if (current instanceof ContextWrapper) {
                current = ((ContextWrapper) current).getBaseContext();
            } else {
                return null;
            }
        }
        return null;
    }

    private static int dp(@NonNull Context context, int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                context.getResources().getDisplayMetrics()
        ));
    }
}
