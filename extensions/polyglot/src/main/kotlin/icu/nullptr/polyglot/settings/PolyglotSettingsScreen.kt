package icu.nullptr.polyglot.settings

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import icu.nullptr.polyglot.core.PolyglotCore
import icu.nullptr.polyglot.extension.PlayerControlsController
import icu.nullptr.polyglot.util.logI
import icu.nullptr.polyglot.util.logW
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

object PolyglotSettingsScreen {
    private const val TAG = "SettingsScreen"
    const val REQUEST_CODE_IMPORT_CONFIG = 0x5047

    private val mainHandler = Handler(Looper.getMainLooper())
    private val screenKeyStack = ArrayList<String>()

    @Volatile
    private var activeActivityRef: WeakReference<Activity>? = null

    @Volatile
    private var activeListContainer: LinearLayout? = null

    @Volatile
    private var activeHeaderTitle: TextView? = null

    @Volatile
    private var activeDialogs: SettingsDialogs? = null

    @Volatile
    private var activeOnboardingDialog: AlertDialog? = null

    @Volatile
    private var activeBackCallback: Any? = null

    @Volatile
    private var onboardingShownInSession: Boolean = false

    @JvmStatic
    fun attach(activity: Activity, savedInstanceState: Bundle?) {
        activeActivityRef = WeakReference(activity)
        val isNight = isNightMode(activity)
        val bgColor = if (isNight) 0xFF0F0F0F.toInt() else 0xFFFFFFFF.toInt()
        val headerBg = if (isNight) 0xFF0F0F0F.toInt() else 0xFFFFFFFF.toInt()
        val primaryText = if (isNight) 0xFFFFFFFF.toInt() else 0xFF0F0F0F.toInt()

        @Suppress("DEPRECATION")
        activity.window?.let { window ->
            window.statusBarColor = bgColor
            window.navigationBarColor = bgColor
        }

        registerPredictiveBack(activity)

        val rootLayout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor)
            fitsSystemWindows = true
        }

        val headerBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(headerBg)
            minimumHeight = dp(activity, 56)
            setPadding(dp(activity, 8), dp(activity, 4), dp(activity, 16), dp(activity, 4))
        }

        val backButton = TextView(activity).apply {
            text = "\u2190"
            setTextColor(primaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            gravity = Gravity.CENTER
            minWidth = dp(activity, 48)
            minHeight = dp(activity, 48)
            applySelectableBackground(activity, this)
            setOnClickListener {
                if (!handleBackPressed(activity)) {
                    activity.finish()
                }
            }
        }
        headerBar.addView(backButton, LinearLayout.LayoutParams(dp(activity, 48), dp(activity, 48)))

        val headerTitle = TextView(activity).apply {
            text = ENTRY_TITLE
            setTextColor(primaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(activity, 12), 0, 0, 0)
        }
        headerBar.addView(
            headerTitle,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        activeHeaderTitle = headerTitle
        rootLayout.addView(
            headerBar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        val scrollView = ScrollView(activity).apply {
            setBackgroundColor(bgColor)
            isFillViewport = true
        }
        val listContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(activity, 4), 0, dp(activity, 24))
        }
        activeListContainer = listContainer
        scrollView.addView(
            listContainer,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        rootLayout.addView(
            scrollView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )

        activeDialogs = SettingsDialogs(
            dialogContextProvider = { activeActivityRef?.get() ?: activity },
            mainHandler = mainHandler,
            onSyncScreen = { syncScreen() },
            onRefreshSummaries = { syncScreen() },
            onPickImportFile = {
                val target = activeActivityRef?.get()
                if (target != null && isActivityAlive(target)) {
                    launchImportFilePicker(target)
                }
            },
        )

        if (savedInstanceState == null && screenKeyStack.isEmpty()) {
            screenKeyStack.add(PolyglotSettingsTree.root().key)
        } else if (screenKeyStack.isEmpty()) {
            screenKeyStack.add(PolyglotSettingsTree.root().key)
        }

        activity.setContentView(rootLayout)
        syncScreen()
        maybeShowOnboarding(activity)
    }

    @JvmStatic
    fun detach(activity: Activity) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { detach(activity) }
            return
        }
        if (activeActivityRef?.get() !== activity) {
            return
        }
        runCatching { activeOnboardingDialog?.dismiss() }
        activeOnboardingDialog = null
        runCatching { activeDialogs?.dismissActiveDialog() }
        unregisterPredictiveBack(activity)
        activeDialogs = null
        activeListContainer = null
        activeHeaderTitle = null
        activeActivityRef = null
        if (!activity.isChangingConfigurations && activity.isFinishing) {
            screenKeyStack.clear()
            onboardingShownInSession = false
        }
    }

    private fun registerPredictiveBack(activity: Activity) {
        if (Build.VERSION.SDK_INT >= 33) {
            runCatching {
                val callback = android.window.OnBackInvokedCallback {
                    if (!handleBackPressed(activity)) {
                        activity.finish()
                    }
                }
                activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    callback,
                )
                activeBackCallback = callback
            }
        }
    }

    private fun unregisterPredictiveBack(activity: Activity) {
        val cb = activeBackCallback ?: return
        activeBackCallback = null
        if (Build.VERSION.SDK_INT >= 33) {
            runCatching {
                activity.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(
                    cb as android.window.OnBackInvokedCallback,
                )
            }
        }
    }

    @JvmStatic
    fun handleBackPressed(activity: Activity): Boolean {
        if (!isActivityAlive(activity)) {
            return false
        }
        if (screenKeyStack.size > 1) {
            screenKeyStack.removeAt(screenKeyStack.lastIndex)
            syncScreen()
            return true
        }
        screenKeyStack.clear()
        return false
    }

    @JvmStatic
    fun onActivityResult(activity: Activity, requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        if (requestCode != REQUEST_CODE_IMPORT_CONFIG) {
            return false
        }
        if (!isActivityAlive(activity)) {
            return true
        }
        if (resultCode != Activity.RESULT_OK || data == null) {
            return true
        }
        val uri: Uri = data.data ?: return true
        val raw = runCatching {
            activity.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }.getOrNull()
        if (raw.isNullOrBlank()) {
            Toast.makeText(
                activity,
                PolyglotCore.res.getString("import_config_failed", "Unable to read selected file"),
                Toast.LENGTH_LONG,
            ).show()
            return true
        }
        activeDialogs?.importJsonText(raw)
        return true
    }

    private fun launchImportFilePicker(activity: Activity) {
        runCatching {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain", "*/*"))
            }
            @Suppress("DEPRECATION")
            activity.startActivityForResult(intent, REQUEST_CODE_IMPORT_CONFIG)
        }.onFailure { e ->
            logW(TAG, "Failed to open file picker", e)
            Toast.makeText(activity, "File picker unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    private fun maybeShowOnboarding(activity: Activity) {
        if (!PolyglotCore.isInitialized() || !isActivityAlive(activity)) return
        if (PolyglotCore.config.onboardingCompleted || onboardingShownInSession) return
        onboardingShownInSession = true
        val themeRes = if (isNightMode(activity)) {
            android.R.style.Theme_DeviceDefault_Dialog_Alert
        } else {
            android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        }
        val dialog = AlertDialog.Builder(android.view.ContextThemeWrapper(activity, themeRes))
            .setTitle(PolyglotCore.res.getString("onboarding_title"))
            .setMessage(PolyglotCore.res.getString("onboarding_message"))
            .setPositiveButton(PolyglotCore.res.getString("onboarding_done")) { _, _ ->
                PolyglotCore.config.onboardingCompleted = true
                logI(TAG, "Onboarding completed")
            }
            .setNegativeButton(PolyglotCore.res.getString("onboarding_skip")) { _, _ ->
                PolyglotCore.config.onboardingCompleted = true
                logI(TAG, "Onboarding skipped")
            }
            .setNeutralButton(PolyglotCore.res.getString("onboarding_import")) { _, _ ->
                PolyglotCore.config.onboardingCompleted = true
                activeDialogs?.handleAction(SettingsAction.ImportConfig)
            }
            .setOnCancelListener {
                PolyglotCore.config.onboardingCompleted = true
            }
            .create()
        dialog.setOnDismissListener {
            if (activeOnboardingDialog === dialog) {
                activeOnboardingDialog = null
            }
        }
        activeOnboardingDialog = dialog
        dialog.show()
    }

    private fun syncScreen() {
        val activity = activeActivityRef?.get() ?: return
        if (!isActivityAlive(activity)) return
        val container = activeListContainer ?: return
        if (!PolyglotCore.isInitialized()) return

        PlayerControlsController.refreshToggleVisuals()

        val rootScreen = PolyglotSettingsTree.root()
        val currentKey = screenKeyStack.lastOrNull() ?: rootScreen.key
        val screen = findScreenByKey(rootScreen, currentKey) ?: rootScreen

        activeHeaderTitle?.text = screen.title
        activity.title = screen.title
        container.removeAllViews()

        val isNight = isNightMode(activity)
        val primaryText = if (isNight) 0xFFFFFFFF.toInt() else 0xFF0F0F0F.toInt()
        val secondaryText = if (isNight) 0xFFAAAAAA.toInt() else 0xFF606060.toInt()
        val accentColor = if (isNight) 0xFF3EA6FF.toInt() else 0xFF065FD4.toInt()
        val iconTint = if (isNight) 0xFFEAEAEA.toInt() else 0xFF303030.toInt()

        for (node in screen.children) {
            if (!node.visible()) continue
            when (node) {
                is CategorySettingsNode -> {
                    container.addView(buildCategoryView(activity, node, accentColor))
                }
                is SwitchSettingsNode -> {
                    container.addView(buildSwitchRow(activity, node, primaryText, secondaryText, iconTint, accentColor))
                }
                is SettingsScreenNode -> {
                    container.addView(
                        buildStandardRow(activity, node, primaryText, secondaryText, iconTint) {
                            screenKeyStack.add(node.key)
                            syncScreen()
                        },
                    )
                }
                is SelectionSettingsNode -> {
                    container.addView(
                        buildStandardRow(activity, node, primaryText, secondaryText, iconTint) {
                            activeDialogs?.openSelectionDialog(node)
                        },
                    )
                }
                is TextSettingsNode -> {
                    container.addView(
                        buildStandardRow(activity, node, primaryText, secondaryText, iconTint) {
                            activeDialogs?.openTextInputDialog(node)
                        },
                    )
                }
                is ActionSettingsNode -> {
                    container.addView(
                        buildStandardRow(activity, node, primaryText, secondaryText, iconTint) {
                            activeDialogs?.handleAction(node.action)
                        },
                    )
                }
            }
        }
    }

    private fun buildCategoryView(
        activity: Activity,
        node: CategorySettingsNode,
        accentColor: Int,
    ): View =
        TextView(activity).apply {
            text = node.title
            setTextColor(accentColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(activity, 16), dp(activity, 18), dp(activity, 16), dp(activity, 6))
        }

    private fun buildSwitchRow(
        activity: Activity,
        node: SwitchSettingsNode,
        primaryText: Int,
        secondaryText: Int,
        iconTint: Int,
        accentColor: Int,
    ): View {
        val row = createRowContainer(activity)
        addIconView(activity, row, node.icon, iconTint)
        addTextColumn(activity, row, node.title, node.summary(), primaryText, secondaryText)
        val switchView = Switch(activity).apply {
            isChecked = node.checked()
            isFocusable = false
            isClickable = false
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(accentColor, 0xFFBDBDBD.toInt()),
            )
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(0x553EA6FF, 0x44888888),
            )
        }
        val switchLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            marginStart = dp(activity, 12)
        }
        row.addView(switchView, switchLp)
        row.setOnClickListener {
            val next = !node.checked()
            node.onChanged(next)
            syncScreen()
        }
        return row
    }

    private fun buildStandardRow(
        activity: Activity,
        node: SettingsNode,
        primaryText: Int,
        secondaryText: Int,
        iconTint: Int,
        onClick: () -> Unit,
    ): View {
        val row = createRowContainer(activity)
        addIconView(activity, row, node.icon, iconTint)
        addTextColumn(activity, row, node.title, node.summary(), primaryText, secondaryText)
        row.setOnClickListener { onClick() }
        return row
    }

    private fun createRowContainer(activity: Activity): LinearLayout =
        LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(activity, 60)
            setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 16), dp(activity, 12))
            isClickable = true
            isFocusable = true
            applySelectableBackground(activity, this)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }

    private fun addIconView(
        activity: Activity,
        row: LinearLayout,
        icon: SettingsIcon?,
        tintColor: Int,
    ) {
        val resId = icon?.let { PolyglotCore.getDrawableResId(it.drawableName) } ?: 0
        if (resId == 0) return
        val imageView = ImageView(activity).apply {
            setImageResource(resId)
            setColorFilter(tintColor, PorterDuff.Mode.SRC_IN)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val lp = LinearLayout.LayoutParams(dp(activity, 24), dp(activity, 24)).apply {
            marginEnd = dp(activity, 20)
        }
        row.addView(imageView, lp)
    }

    private fun addTextColumn(
        activity: Activity,
        row: LinearLayout,
        title: CharSequence,
        summary: CharSequence?,
        primaryText: Int,
        secondaryText: Int,
    ) {
        val textCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        val titleView = TextView(activity).apply {
            text = title
            setTextColor(primaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        textCol.addView(titleView)
        if (!summary.isNullOrBlank()) {
            val summaryView = TextView(activity).apply {
                text = summary
                setTextColor(secondaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(activity, 2), 0, 0)
            }
            textCol.addView(summaryView)
        }
        row.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    private fun findScreenByKey(root: SettingsScreenNode, key: String): SettingsScreenNode? {
        if (root.key == key) return root
        for (child in root.children) {
            if (child is SettingsScreenNode) {
                findScreenByKey(child, key)?.let { return it }
            }
        }
        return null
    }

    private fun applySelectableBackground(context: Context, view: View) {
        val out = TypedValue()
        if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, out, true) && out.resourceId != 0) {
            view.setBackgroundResource(out.resourceId)
        }
    }

    private fun isActivityAlive(activity: Activity): Boolean =
        !activity.isFinishing && !activity.isDestroyed

    private fun isNightMode(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).roundToInt()
}
