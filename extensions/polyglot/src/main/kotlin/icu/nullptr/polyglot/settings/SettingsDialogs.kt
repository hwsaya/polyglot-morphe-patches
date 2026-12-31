package icu.nullptr.polyglot.settings

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Typeface
import android.os.Handler
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import icu.nullptr.polyglot.core.PolyglotCore
import icu.nullptr.polyglot.translate.ConnectivityTestResult
import icu.nullptr.polyglot.translate.ConnectivityTester
import icu.nullptr.polyglot.translate.TokenUsageTracker
import icu.nullptr.polyglot.translate.TranslationCache
import icu.nullptr.polyglot.util.FileLogger
import java.net.URL
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

internal class SettingsDialogs(
    private val dialogContextProvider: () -> Context,
    private val mainHandler: Handler,
    private val onSyncScreen: () -> Unit,
    private val onRefreshSummaries: () -> Unit,
    private val onPickImportFile: (() -> Unit)? = null,
) {
    private val connectivityTestRunning = AtomicBoolean(false)

    @Volatile
    private var activeDialog: AlertDialog? = null

    fun dismissActiveDialog() {
        val current = activeDialog ?: return
        activeDialog = null
        runCatching { current.dismiss() }
    }

    fun openSelectionDialog(node: SelectionSettingsNode) {
        val labels = node.options.map { it.label as CharSequence }.toTypedArray()
        val checkedIndex = node.options.indexOfFirst { it.value == node.selectedValue() }
        showTracked(
            AlertDialog.Builder(themedDialogContext())
                .setTitle(node.title)
                .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                    val option = node.options.getOrNull(which) ?: return@setSingleChoiceItems
                    if (option.value != node.selectedValue()) {
                        node.onSelected(option.value)
                        onSyncScreen()
                    } else {
                        onRefreshSummaries()
                    }
                    dialog.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    fun openTextInputDialog(node: TextSettingsNode) {
        val dialogContext = themedDialogContext()
        val input = EditText(dialogContext).apply {
            inputType = node.inputType
            if (node.multiLine) {
                configureMultilineEditText(this, dialogContext, minLineCount = 1)
            } else {
                setSingleLine(true)
                maxLines = 1
            }
            setText(node.value())
            setSelection(text?.length ?: 0)
        }
        val container = wrapInputInContainer(dialogContext, input)
        val dialog = showTracked(
            AlertDialog.Builder(dialogContext)
                .setTitle(node.title)
                .setView(container)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    node.onSubmitted(input.text?.toString().orEmpty())
                    onSyncScreen()
                }
                .setNegativeButton(android.R.string.cancel, null),
        ) ?: return
        input.requestFocus()
        applySoftInputResize(dialog)
    }

    fun handleAction(action: SettingsAction) {
        when (action) {
            SettingsAction.TestConnectivity -> testConnectivity()
            SettingsAction.ClearCache -> clearLocalCache()
            SettingsAction.ShowTokenUsage -> showTokenUsageDialog()
            SettingsAction.ExportLog -> exportDebugLog()
            SettingsAction.ClearLog -> clearDebugLog()
            SettingsAction.ManagePresets -> openPresetsDialog()
            SettingsAction.ExportConfig -> openExportConfigDialog()
            SettingsAction.ImportConfig -> openImportConfigDialog()
        }
    }

    private fun openPresetsDialog() {
        val dialogContext = themedDialogContext()
        val presets = ConfigTransfer.loadPresets()
        val isNight = isNightMode(dialogContext)
        val primaryColor = if (isNight) 0xFFEAEAEA.toInt() else 0xFF1F1F1F.toInt()
        val secondaryColor = if (isNight) 0xFFA8A8A8.toInt() else 0xFF666666.toInt()
        val badgeColor = if (isNight) 0xFF8AB4F8.toInt() else 0xFF1A73E8.toInt()
        val dividerColor = if (isNight) 0x29FFFFFF else 0x1F000000

        val density = dialogContext.resources.displayMetrics.density
        val padH = (20 * density).roundToInt()
        val padV = (12 * density).roundToInt()
        val dividerH = maxOf(1, (1 * density).roundToInt())

        val listContainer = LinearLayout(dialogContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (6 * density).roundToInt(), 0, (4 * density).roundToInt())
        }

        var listDialog: AlertDialog? = null

        if (presets.isEmpty()) {
            listContainer.addView(
                TextView(dialogContext).apply {
                    text = PolyglotCore.res.getString("presets_dialog_empty_hint")
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(secondaryColor)
                    setPadding(padH, (18 * density).roundToInt(), padH, (18 * density).roundToInt())
                },
            )
        } else {
            val selectableBg = TypedValue()
            val hasSelectableBg = dialogContext.theme.resolveAttribute(
                android.R.attr.selectableItemBackground,
                selectableBg,
                true,
            )
            presets.forEachIndexed { index, preset ->
                val row = LinearLayout(dialogContext).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(padH, padV, padH, padV)
                    isClickable = true
                    isFocusable = true
                    if (hasSelectableBg && selectableBg.resourceId != 0) {
                        setBackgroundResource(selectableBg.resourceId)
                    }
                    setOnClickListener {
                        listDialog?.dismiss()
                        openPresetActionDialog(preset)
                    }
                }

                val titleBuilder = SpannableStringBuilder(preset.name)
                if (ConfigTransfer.isCurrentPreset(preset)) {
                    val badge = "  ${PolyglotCore.res.getString("preset_current_badge")}"
                    val start = titleBuilder.length
                    titleBuilder.append(badge)
                    titleBuilder.setSpan(
                        ForegroundColorSpan(badgeColor),
                        start,
                        titleBuilder.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                    titleBuilder.setSpan(
                        RelativeSizeSpan(0.82f),
                        start,
                        titleBuilder.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                    titleBuilder.setSpan(
                        StyleSpan(Typeface.BOLD),
                        start,
                        titleBuilder.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }

                val titleView = TextView(dialogContext).apply {
                    text = titleBuilder
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(primaryColor)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                row.addView(titleView)

                val modelText = preset.model.trim().ifEmpty { "-" }
                val hostText = extractEndpointHost(preset.endpoint)
                val subtitleText = if (hostText.isNotEmpty()) "$modelText · $hostText" else modelText
                val subtitleView = TextView(dialogContext).apply {
                    text = subtitleText
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setTextColor(secondaryColor)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, (3 * density).roundToInt(), 0, 0)
                }
                row.addView(subtitleView)

                listContainer.addView(
                    row,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )

                if (index < presets.lastIndex) {
                    val divider = View(dialogContext).apply {
                        setBackgroundColor(dividerColor)
                    }
                    listContainer.addView(
                        divider,
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            dividerH,
                        ).apply {
                            marginStart = padH
                            marginEnd = padH
                        },
                    )
                }
            }
        }

        val scrollView = ScrollView(dialogContext).apply {
            addView(
                listContainer,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }

        listDialog = showTracked(
            AlertDialog.Builder(dialogContext)
                .setTitle(PolyglotCore.res.getString("openai_presets_title"))
                .setView(scrollView)
                .setPositiveButton(PolyglotCore.res.getString("preset_action_add_new")) { _, _ ->
                    if (presets.size >= ConfigTransfer.MAX_PRESET_COUNT) {
                        Toast.makeText(
                            baseContext(),
                            PolyglotCore.res.getString("preset_limit_reached_toast", ConfigTransfer.MAX_PRESET_COUNT),
                            Toast.LENGTH_SHORT,
                        ).show()
                    } else {
                        openAddPresetDialog()
                    }
                }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    private fun openPresetActionDialog(preset: OpenAiPreset) {
        val applyLabel = PolyglotCore.res.getString("preset_action_apply")
        val overwriteLabel = PolyglotCore.res.getString("preset_action_overwrite_current")
        val renameLabel = PolyglotCore.res.getString("preset_action_rename")
        val deleteLabel = PolyglotCore.res.getString("preset_action_delete")
        val actions = arrayOf<CharSequence>(applyLabel, overwriteLabel, renameLabel, deleteLabel)

        showTracked(
            AlertDialog.Builder(themedDialogContext())
                .setTitle(preset.name)
                .setItems(actions) { _, which ->
                    when (actions[which].toString()) {
                        applyLabel -> {
                            val applied = ConfigTransfer.applyPreset(preset.id)
                            if (applied != null) {
                                Toast.makeText(
                                    baseContext(),
                                    PolyglotCore.res.getString("preset_applied_toast", applied.name),
                                    Toast.LENGTH_SHORT,
                                ).show()
                                onSyncScreen()
                            }
                        }
                        overwriteLabel -> {
                            val updated = ConfigTransfer.overwritePresetWithCurrent(preset.id)
                            if (updated != null) {
                                Toast.makeText(
                                    baseContext(),
                                    PolyglotCore.res.getString("preset_overwritten_toast", updated.name),
                                    Toast.LENGTH_SHORT,
                                ).show()
                                onSyncScreen()
                            }
                        }
                        renameLabel -> openRenamePresetDialog(preset)
                        deleteLabel -> confirmDeletePreset(preset)
                    }
                }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    private fun openAddPresetDialog() {
        val dialogContext = themedDialogContext()
        val defaultName = PolyglotCore.config.openAiModel.trim().ifEmpty {
            "Preset ${ConfigTransfer.loadPresets().size + 1}"
        }
        val input = EditText(dialogContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSingleLine(true)
            setText(defaultName)
            setSelection(text?.length ?: 0)
        }
        val dialog = showTracked(
            AlertDialog.Builder(dialogContext)
                .setTitle(PolyglotCore.res.getString("preset_add_name_prompt"))
                .setView(wrapInputInContainer(dialogContext, input))
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    val created = ConfigTransfer.addPresetFromCurrent(input.text?.toString().orEmpty())
                    if (created != null) {
                        Toast.makeText(
                            baseContext(),
                            PolyglotCore.res.getString("preset_added_toast", created.name),
                            Toast.LENGTH_SHORT,
                        ).show()
                        onSyncScreen()
                    } else {
                        Toast.makeText(
                            baseContext(),
                            PolyglotCore.res.getString("preset_limit_reached_toast", ConfigTransfer.MAX_PRESET_COUNT),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                .setNegativeButton(android.R.string.cancel, null),
        ) ?: return
        input.requestFocus()
        applySoftInputResize(dialog)
    }

    private fun openRenamePresetDialog(preset: OpenAiPreset) {
        val dialogContext = themedDialogContext()
        val input = EditText(dialogContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSingleLine(true)
            setText(preset.name)
            setSelection(text?.length ?: 0)
        }
        val dialog = showTracked(
            AlertDialog.Builder(dialogContext)
                .setTitle(PolyglotCore.res.getString("preset_rename_prompt"))
                .setView(wrapInputInContainer(dialogContext, input))
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    val renamed = ConfigTransfer.renamePreset(preset.id, input.text?.toString().orEmpty())
                    if (renamed != null) {
                        Toast.makeText(
                            baseContext(),
                            PolyglotCore.res.getString("preset_renamed_toast", renamed.name),
                            Toast.LENGTH_SHORT,
                        ).show()
                        onSyncScreen()
                    }
                }
                .setNegativeButton(android.R.string.cancel, null),
        ) ?: return
        input.requestFocus()
        applySoftInputResize(dialog)
    }

    private fun confirmDeletePreset(preset: OpenAiPreset) {
        showTracked(
            AlertDialog.Builder(themedDialogContext())
                .setTitle(PolyglotCore.res.getString("preset_action_delete"))
                .setMessage(PolyglotCore.res.getString("preset_delete_confirm_message", preset.name))
                .setPositiveButton(PolyglotCore.res.getString("preset_action_delete")) { _, _ ->
                    val removed = ConfigTransfer.deletePreset(preset.id)
                    if (removed != null) {
                        Toast.makeText(
                            baseContext(),
                            PolyglotCore.res.getString("preset_deleted_toast", removed.name),
                            Toast.LENGTH_SHORT,
                        ).show()
                        onSyncScreen()
                    }
                }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    private fun extractEndpointHost(endpoint: String): String {
        val trimmed = endpoint.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching { URL(trimmed).host.orEmpty() }.getOrDefault("")
    }

    private fun openExportConfigDialog() {
        val options = arrayOf<CharSequence>(
            PolyglotCore.res.getString("export_config_safe_option"),
            PolyglotCore.res.getString("export_config_full_option"),
        )
        showTracked(
            AlertDialog.Builder(themedDialogContext())
                .setTitle(PolyglotCore.res.getString("export_config_title"))
                .setItems(options) { _, which ->
                    if (which == 1) {
                        confirmExportWithSecrets()
                    } else {
                        exportConfig(includeSecrets = false)
                    }
                }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    private fun confirmExportWithSecrets() {
        showTracked(
            AlertDialog.Builder(themedDialogContext())
                .setTitle(PolyglotCore.res.getString("export_secret_warning_title"))
                .setMessage(PolyglotCore.res.getString("export_secret_warning_message"))
                .setPositiveButton(PolyglotCore.res.getString("export_secret_confirm")) { _, _ ->
                    exportConfig(includeSecrets = true)
                }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    private fun exportConfig(includeSecrets: Boolean) {
        val appContext = baseContext().applicationContext
        Thread(
            {
                val result = ConfigTransfer.exportToClipboardAndDownloads(
                    context = appContext,
                    includeSecrets = includeSecrets,
                )
                mainHandler.post {
                    if (!isContextAlive(baseContext())) return@post
                    result.onSuccess { path ->
                        val msgRes = if (includeSecrets) {
                            "export_config_success_full"
                        } else {
                            "export_config_success_safe"
                        }
                        Toast.makeText(
                            baseContext(),
                            PolyglotCore.res.getString(msgRes, path),
                            Toast.LENGTH_LONG,
                        ).show()
                    }.onFailure { error ->
                        val reason = error.message ?: "Unknown error"
                        Toast.makeText(
                            baseContext(),
                            PolyglotCore.res.getString("export_config_failed", reason),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            },
            EXPORT_CONFIG_THREAD_NAME,
        ).apply { isDaemon = true }.start()
    }

    fun importJsonText(raw: String) {
        ConfigTransfer.importFromJson(raw)
            .onSuccess { count ->
                if (!isContextAlive(baseContext())) return
                Toast.makeText(
                    baseContext(),
                    PolyglotCore.res.getString("import_config_success", count),
                    Toast.LENGTH_SHORT,
                ).show()
                onSyncScreen()
            }
            .onFailure { error ->
                if (!isContextAlive(baseContext())) return
                val reason = error.message ?: "Invalid JSON"
                Toast.makeText(
                    baseContext(),
                    PolyglotCore.res.getString("import_config_failed", reason),
                    Toast.LENGTH_LONG,
                ).show()
            }
    }

    private fun openImportConfigDialog() {
        val dialogContext = themedDialogContext()
        val prefill = ConfigTransfer.readClipboardJsonOrEmpty(baseContext())
        val input = EditText(dialogContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            configureMultilineEditText(this, dialogContext, minLineCount = 2)
            hint = PolyglotCore.res.getString("import_config_hint")
            if (prefill.isNotEmpty()) {
                setText(prefill)
                setSelection(prefill.length)
            }
        }
        val builder = AlertDialog.Builder(dialogContext)
            .setTitle(PolyglotCore.res.getString("import_config_title"))
            .setView(wrapInputInContainer(dialogContext, input))
            .setPositiveButton(android.R.string.ok) { _, _ ->
                importJsonText(input.text?.toString().orEmpty())
            }
            .setNegativeButton(android.R.string.cancel, null)
        if (onPickImportFile != null) {
            builder.setNeutralButton(PolyglotCore.res.getString("import_from_file")) { _, _ ->
                onPickImportFile.invoke()
            }
        }
        val dialog = showTracked(builder) ?: return
        input.requestFocus()
        applySoftInputResize(dialog)
    }

    private fun clearLocalCache() {
        val stats = TranslationCache.stats()
        if (stats.entryCount <= 0L) {
            Toast.makeText(
                baseContext(),
                PolyglotCore.res.getString("local_cache_empty"),
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        val sizeText = formatBytes(stats.sizeBytes)
        showTracked(
            AlertDialog.Builder(themedDialogContext())
                .setTitle(PolyglotCore.res.getString("clear_local_cache"))
                .setMessage(
                    PolyglotCore.res.getString(
                        "clear_local_cache_confirm_message",
                        stats.entryCount,
                        sizeText,
                    ),
                )
                .setPositiveButton(PolyglotCore.res.getString("confirm_clear_action")) { _, _ ->
                    val cleared = TranslationCache.clear()
                    Toast.makeText(
                        baseContext(),
                        PolyglotCore.res.getString("clear_local_cache_done", cleared),
                        Toast.LENGTH_SHORT,
                    ).show()
                    onSyncScreen()
                }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    private fun showTokenUsageDialog() {
        showTracked(
            AlertDialog.Builder(themedDialogContext())
                .setTitle(PolyglotCore.res.getString("token_usage_title"))
                .setMessage(PromptSettings.tokenUsageDetailMessage())
                .setPositiveButton(android.R.string.ok, null)
                .setNeutralButton(PolyglotCore.res.getString("token_usage_reset")) { _, _ ->
                    confirmResetTokenUsage()
                },
        )
    }

    private fun confirmResetTokenUsage() {
        showTracked(
            AlertDialog.Builder(themedDialogContext())
                .setTitle(PolyglotCore.res.getString("token_usage_reset"))
                .setMessage(PolyglotCore.res.getString("token_usage_reset_confirm_message"))
                .setPositiveButton(PolyglotCore.res.getString("token_usage_reset")) { _, _ ->
                    TokenUsageTracker.reset()
                    Toast.makeText(
                        baseContext(),
                        PolyglotCore.res.getString("token_usage_reset_done"),
                        Toast.LENGTH_SHORT,
                    ).show()
                    onRefreshSummaries()
                }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    private fun exportDebugLog() {
        val appContext = baseContext().applicationContext
        Thread(
            {
                val result = FileLogger.exportToDownloads(appContext)
                mainHandler.post {
                    if (!isContextAlive(baseContext())) return@post
                    result.onSuccess { path ->
                        Toast.makeText(
                            baseContext(),
                            PolyglotCore.res.getString("export_debug_log_success", path),
                            Toast.LENGTH_LONG,
                        ).show()
                    }.onFailure { error ->
                        val reason = error.message ?: "Unknown error"
                        Toast.makeText(
                            baseContext(),
                            PolyglotCore.res.getString("export_debug_log_failed", reason),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            },
            EXPORT_LOG_THREAD_NAME,
        ).apply { isDaemon = true }.start()
    }

    private fun clearDebugLog() {
        val stats = FileLogger.stats()
        if (!stats.exists) {
            Toast.makeText(
                baseContext(),
                PolyglotCore.res.getString("debug_log_empty"),
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        val sizeText = formatBytes(stats.sizeBytes)
        showTracked(
            AlertDialog.Builder(themedDialogContext())
                .setTitle(PolyglotCore.res.getString("clear_debug_log"))
                .setMessage(PolyglotCore.res.getString("clear_debug_log_confirm_message", sizeText))
                .setPositiveButton(PolyglotCore.res.getString("confirm_clear_action")) { _, _ ->
                    FileLogger.clear()
                    Toast.makeText(
                        baseContext(),
                        PolyglotCore.res.getString("clear_debug_log_done"),
                        Toast.LENGTH_SHORT,
                    ).show()
                    onSyncScreen()
                }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    private fun testConnectivity() {
        if (!connectivityTestRunning.compareAndSet(false, true)) {
            Toast.makeText(
                baseContext(),
                PolyglotCore.res.getString("connectivity_test_running"),
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        Toast.makeText(
            baseContext(),
            PolyglotCore.res.getString("connectivity_test_running"),
            Toast.LENGTH_SHORT,
        ).show()
        Thread(
            {
                val result = ConnectivityTester.testCurrentProvider()
                mainHandler.post {
                    connectivityTestRunning.set(false)
                    if (!isContextAlive(baseContext())) return@post
                    showConnectivityTestResult(result)
                    onRefreshSummaries()
                }
            },
            CONNECTIVITY_TEST_THREAD_NAME,
        ).apply { isDaemon = true }.start()
    }

    private fun showConnectivityTestResult(result: ConnectivityTestResult) {
        val (title, message) = when (result) {
            is ConnectivityTestResult.Success -> {
                val response = result.response.compactForDialog().ifBlank { "OK" }
                PolyglotCore.res.getString("connectivity_test_success_title") to
                    PolyglotCore.res.getString("connectivity_test_success_message", response)
            }
            is ConnectivityTestResult.Failure ->
                PolyglotCore.res.getString("connectivity_test_failed_title") to result.message.compactForDialog()
        }
        showTracked(
            AlertDialog.Builder(themedDialogContext())
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(android.R.string.ok, null),
        )
    }

    private fun showTracked(builder: AlertDialog.Builder): AlertDialog? {
        if (!isContextAlive(baseContext())) return null
        val dialog = builder.show()
        activeDialog = dialog
        dialog.setOnDismissListener {
            if (activeDialog === dialog) {
                activeDialog = null
            }
        }
        return dialog
    }

    @Suppress("DEPRECATION")
    private fun applySoftInputResize(dialog: AlertDialog) {
        dialog.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
        )
    }

    private fun isContextAlive(context: Context): Boolean {
        val activity = unwrapActivity(context) ?: return true
        return !activity.isFinishing && !activity.isDestroyed
    }

    private fun unwrapActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return current as? Activity
    }

    private fun String.compactForDialog(): String =
        replace(Regex("\\s+"), " ")
            .trim()
            .let { text ->
                if (text.length <= MAX_CONNECTIVITY_RESULT_LENGTH) text
                else text.take(MAX_CONNECTIVITY_RESULT_LENGTH) + "..."
            }

    private fun baseContext(): Context = dialogContextProvider()

    private fun isNightMode(context: Context): Boolean {
        val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return uiMode == Configuration.UI_MODE_NIGHT_YES
    }

    private fun themedDialogContext(): Context {
        val base = baseContext()
        val themeRes = if (isNightMode(base)) {
            android.R.style.Theme_DeviceDefault_Dialog_Alert
        } else {
            android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        }
        return ContextThemeWrapper(base, themeRes)
    }

    private fun configureMultilineEditText(
        input: EditText,
        context: Context,
        minLineCount: Int,
    ) {
        val dm = context.resources.displayMetrics
        val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val maxLineCount = if (isLandscape) 5 else 10
        val maxHeightPx = (dm.heightPixels * (if (isLandscape) 0.28f else 0.34f)).roundToInt()
        input.setSingleLine(false)
        input.minLines = minLineCount
        input.maxLines = maxLineCount
        input.maxHeight = maxHeightPx
        input.gravity = Gravity.TOP or Gravity.START
        input.isVerticalScrollBarEnabled = true
        input.scrollBarStyle = View.SCROLLBARS_INSIDE_INSET
        input.overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        input.setOnTouchListener { v, _ ->
            if (v.canScrollVertically(-1) || v.canScrollVertically(1)) {
                v.parent?.requestDisallowInterceptTouchEvent(true)
            }
            false
        }
    }

    private fun wrapInputInContainer(context: Context, input: EditText): FrameLayout {
        val density = context.resources.displayMetrics.density
        val horizontalPadding = (20 * density).roundToInt()
        val topPadding = (8 * density).roundToInt()
        return FrameLayout(context).apply {
            setPadding(horizontalPadding, topPadding, horizontalPadding, 0)
            addView(
                input,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
    }

    private fun formatBytes(bytes: Long): String =
        when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        }

    private companion object {
        const val CONNECTIVITY_TEST_THREAD_NAME = "PolyglotYT-ConnectivityTest"
        const val EXPORT_CONFIG_THREAD_NAME = "PolyglotYT-ExportConfig"
        const val EXPORT_LOG_THREAD_NAME = "PolyglotYT-ExportLog"
        const val MAX_CONNECTIVITY_RESULT_LENGTH = 1000
    }
}
