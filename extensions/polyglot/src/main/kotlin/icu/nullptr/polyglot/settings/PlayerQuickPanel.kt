package icu.nullptr.polyglot.settings

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import icu.nullptr.polyglot.captions.CaptionPipeline
import icu.nullptr.polyglot.captions.TranslationScheduler
import icu.nullptr.polyglot.core.ConfigManager
import icu.nullptr.polyglot.core.PolyglotCore
import icu.nullptr.polyglot.extension.PlayerControlsController
import icu.nullptr.polyglot.translate.TokenUsageTracker
import icu.nullptr.polyglot.util.logI
import icu.nullptr.polyglot.util.logW
import kotlin.math.roundToInt

object PlayerQuickPanel {
    private const val TAG = "PlayerQuickPanel"

    @JvmStatic
    fun show(context: Context, onFallbackToSettings: Runnable) {
        if (!PolyglotCore.isInitialized()) {
            onFallbackToSettings.run()
            return
        }
        runCatching {
            showInternal(context, onFallbackToSettings)
        }.onFailure { e ->
            logW(TAG, "Unable to show player quick panel, falling back to settings", e)
            onFallbackToSettings.run()
        }
    }

    private fun showInternal(rawContext: Context, onOpenSettings: Runnable) {
        val baseContext = rawContext.findActivity() ?: rawContext
        val dialogContext = ContextThemeWrapper(baseContext, android.R.style.Theme_DeviceDefault_Dialog_Alert)

        val surfaceColor = 0xF2181818.toInt()
        val borderColor = 0x26FFFFFF
        val primaryColor = Color.WHITE
        val secondaryColor = 0xB3FFFFFF.toInt()
        val accentColor = 0xFF3EA6FF.toInt()
        val dividerColor = 0x24FFFFFF

        val dm = dialogContext.resources.displayMetrics
        val density = dm.density
        fun dp(value: Int): Int = (value * density + 0.5f).toInt()

        val root = LinearLayout(dialogContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(10))
        }

        val titleView = TextView(dialogContext).apply {
            text = PolyglotCore.res.getString("quick_menu_title")
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(primaryColor)
        }
        root.addView(titleView)

        val headerSummary = TextView(dialogContext).apply {
            text = quickMenuHeaderSummary()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(secondaryColor)
            setPadding(0, dp(3), 0, dp(10))
        }
        root.addView(headerSummary)

        val contentContainer = LinearLayout(dialogContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(4))
        }

        var dialog: AlertDialog? = null

        fun addDivider() {
            contentContainer.addView(
                View(dialogContext).apply {
                    setBackgroundColor(dividerColor)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        maxOf(1, dp(1)),
                    ).apply {
                        topMargin = dp(6)
                        bottomMargin = dp(6)
                    }
                },
            )
        }

        fun addSectionHeader(key: String, first: Boolean = false) {
            if (!first) {
                addDivider()
            }
            contentContainer.addView(
                TextView(dialogContext).apply {
                    text = PolyglotCore.res.getString(key)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(accentColor)
                    setPadding(dp(6), dp(4), dp(6), dp(4))
                },
            )
        }

        fun addActionRow(
            title: String,
            subtitle: String? = null,
            active: Boolean = false,
            onClick: (subtitleView: TextView?) -> Unit,
        ) {
            val row = LinearLayout(dialogContext).apply {
                orientation = LinearLayout.VERTICAL
                isClickable = true
                isFocusable = true
                setPadding(dp(8), dp(9), dp(8), dp(9))
                val outValue = TypedValue()
                if (dialogContext.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true) && outValue.resourceId != 0) {
                    setBackgroundResource(outValue.resourceId)
                }
            }
            val titleText = if (active) {
                "$title  [${PolyglotCore.res.getString("quick_menu_current_badge")}]"
            } else {
                title
            }
            val rowTitle = TextView(dialogContext).apply {
                text = titleText
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                setTextColor(if (active) accentColor else primaryColor)
                if (active) setTypeface(typeface, Typeface.BOLD)
            }
            row.addView(rowTitle)

            val rowSubtitle = if (subtitle != null) {
                TextView(dialogContext).apply {
                    text = subtitle
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setTextColor(secondaryColor)
                    setPadding(0, dp(2), 0, 0)
                }.also { row.addView(it) }
            } else {
                null
            }

            row.setOnClickListener { onClick(rowSubtitle) }
            contentContainer.addView(row)
        }

        addSectionHeader("quick_menu_section_general", first = true)
        addActionRow(
            title = PolyglotCore.res.getString("enable_module"),
            subtitle = SettingsOptions.enabledSummary(PolyglotCore.config.enabled),
        ) { subtitleView ->
            val next = !PolyglotCore.config.enabled
            PolyglotCore.config.enabled = next
            TranslationScheduler.onEnabledChanged(next)
            CaptionPipeline.reapplyVisibleStyle()
            PlayerControlsController.refreshToggleVisuals()
            subtitleView?.text = SettingsOptions.enabledSummary(next)
            logI(TAG, "Quick panel toggled enabled=$next")
        }

        addActionRow(
            title = PolyglotCore.res.getString("target_language"),
            subtitle = SettingsOptions.languageLabel(PolyglotCore.config.targetLanguage),
        ) { subtitleView ->
            showTargetLanguagePicker(dialogContext) { selectedCode ->
                subtitleView?.text = SettingsOptions.languageLabel(selectedCode)
                headerSummary.text = quickMenuHeaderSummary()
            }
        }

        addSectionHeader("quick_menu_section_subtitle_mode")
        val currentMode = PolyglotCore.config.subtitleMode
        for (option in SettingsOptions.subtitleMode) {
            addActionRow(
                title = option.label,
                active = option.value == currentMode,
            ) {
                if (PolyglotCore.config.subtitleMode != option.value) {
                    PolyglotCore.config.subtitleMode = option.value
                    CaptionPipeline.reapplyVisibleStyle()
                    logI(TAG, "Quick panel changed subtitleMode=${option.value}")
                }
                dialog?.dismiss()
            }
        }

        addSectionHeader("quick_menu_section_appearance")
        if (PolyglotCore.config.subtitleMode != ConfigManager.SUBTITLE_TRANSLATION_ONLY) {
            addActionRow(
                title = PolyglotCore.res.getString("bilingual_style_enabled"),
                subtitle = SettingsOptions.enabledSummary(PolyglotCore.config.bilingualStyleEnabled),
            ) { subtitleView ->
                val next = !PolyglotCore.config.bilingualStyleEnabled
                PolyglotCore.config.bilingualStyleEnabled = next
                subtitleView?.text = SettingsOptions.enabledSummary(next)
                CaptionPipeline.reapplyVisibleStyle()
                logI(TAG, "Quick panel toggled bilingualStyleEnabled=$next")
            }
        }
        addActionRow(
            title = PolyglotCore.res.getString("subtitle_center_align_enabled"),
            subtitle = SettingsOptions.enabledSummary(PolyglotCore.config.subtitleCenterAlignEnabled),
        ) { subtitleView ->
            val next = !PolyglotCore.config.subtitleCenterAlignEnabled
            PolyglotCore.config.subtitleCenterAlignEnabled = next
            subtitleView?.text = SettingsOptions.enabledSummary(next)
            CaptionPipeline.reapplyVisibleStyle()
            logI(TAG, "Quick panel toggled subtitleCenterAlignEnabled=$next")
        }

        if (PolyglotCore.config.provider == ConfigManager.PROVIDER_OPENAI) {
            val presets = ConfigTransfer.loadPresets()
            if (presets.isNotEmpty()) {
                addSectionHeader("quick_menu_section_presets")
                val currentEndpoint = PolyglotCore.config.openAiEndpoint.trim()
                val currentModel = PolyglotCore.config.openAiModel.trim()
                for (preset in presets) {
                    val isCurrent = preset.model.trim() == currentModel &&
                        preset.endpoint.trim() == currentEndpoint
                    addActionRow(
                        title = preset.name,
                        subtitle = preset.model.ifBlank { preset.endpoint },
                        active = isCurrent,
                    ) {
                        ConfigTransfer.applyPreset(preset.id)
                        PlayerControlsController.refreshToggleVisuals()
                        logI(TAG, "Quick panel applied preset=${preset.name} model=${preset.model}")
                        dialog?.dismiss()
                    }
                }
            }
        }

        val isLandscape = dialogContext.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val maxScrollHeight = (dm.heightPixels * (if (isLandscape) 0.56f else 0.60f)).roundToInt()
        val scrollView = MaxHeightScrollView(dialogContext, maxScrollHeight).apply {
            isVerticalScrollBarEnabled = true
            addView(
                contentContainer,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        root.addView(
            scrollView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        val footerBar = LinearLayout(dialogContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }

        val openSettingsBtn = TextView(dialogContext).apply {
            text = PolyglotCore.res.getString("quick_menu_open_settings")
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(accentColor)
            setPadding(dp(10), dp(10), dp(12), dp(10))
            isClickable = true
            isFocusable = true
            val outValue = TypedValue()
            if (dialogContext.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true) && outValue.resourceId != 0) {
                setBackgroundResource(outValue.resourceId)
            }
            setOnClickListener {
                dialog?.dismiss()
                onOpenSettings.run()
            }
        }
        footerBar.addView(
            openSettingsBtn,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )

        val closeBtn = TextView(dialogContext).apply {
            text = PolyglotCore.res.getString("quick_menu_close")
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(secondaryColor)
            setPadding(dp(14), dp(10), dp(10), dp(10))
            isClickable = true
            isFocusable = true
            val outValue = TypedValue()
            if (dialogContext.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true) && outValue.resourceId != 0) {
                setBackgroundResource(outValue.resourceId)
            }
            setOnClickListener {
                dialog?.dismiss()
            }
        }
        footerBar.addView(
            closeBtn,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        root.addView(footerBar)

        val built = AlertDialog.Builder(dialogContext)
            .setView(root)
            .setCancelable(true)
            .create()
        built.setCanceledOnTouchOutside(true)
        dialog = built
        built.show()

        built.window?.let { window ->
            val bg = GradientDrawable().apply {
                setColor(surfaceColor)
                cornerRadius = dp(16).toFloat()
                setStroke(maxOf(1, dp(1)), borderColor)
            }
            window.setBackgroundDrawable(bg)
            window.setDimAmount(0.45f)
            val targetWidth = minOf((dm.widthPixels * 0.90f).roundToInt(), dp(380))
            window.setLayout(targetWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    private fun showTargetLanguagePicker(
        dialogContext: Context,
        onChanged: (String) -> Unit,
    ) {
        val options = SettingsOptions.targetLanguages
        val labels = options.map { it.label as CharSequence }.toTypedArray()
        val checkedIndex = options.indexOfFirst { it.value == PolyglotCore.config.targetLanguage }
        val picker = AlertDialog.Builder(dialogContext)
            .setTitle(PolyglotCore.res.getString("target_language"))
            .setSingleChoiceItems(labels, checkedIndex) { d, which ->
                val selected = options.getOrNull(which) ?: return@setSingleChoiceItems
                if (PolyglotCore.config.targetLanguage != selected.value) {
                    PolyglotCore.config.targetLanguage = selected.value
                    TranslationScheduler.onConfigChanged()
                    logI(TAG, "Quick panel changed targetLanguage=${selected.value}")
                }
                onChanged(selected.value)
                d.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        picker.setCanceledOnTouchOutside(true)
        picker.show()
    }

    private fun quickMenuHeaderSummary(): String {
        val snap = TokenUsageTracker.snapshot()
        val todayCompact = TokenUsageTracker.formatCompact(snap.today.totalTokens)
        val activeEngine = if (PolyglotCore.config.provider == ConfigManager.PROVIDER_OPENAI) {
            PolyglotCore.config.openAiModel.trim().ifEmpty { SettingsOptions.providerLabel(PolyglotCore.config.provider) }
        } else {
            SettingsOptions.providerLabel(PolyglotCore.config.provider)
        }
        return PolyglotCore.res.getString("quick_menu_header_summary", activeEngine, todayCompact)
    }

    private tailrec fun Context.findActivity(): Activity? =
        when (this) {
            is Activity -> this
            is ContextWrapper -> baseContext?.findActivity()
            else -> null
        }

    private class MaxHeightScrollView(
        context: Context,
        private val maxHeightPx: Int,
    ) : ScrollView(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val clampedHeightSpec = MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST)
            super.onMeasure(widthMeasureSpec, clampedHeightSpec)
        }
    }
}
