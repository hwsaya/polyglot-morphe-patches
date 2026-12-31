package icu.nullptr.polyglot.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import icu.nullptr.polyglot.captions.TranslationScheduler
import icu.nullptr.polyglot.core.ConfigManager
import icu.nullptr.polyglot.core.PolyglotCore
import icu.nullptr.polyglot.translate.providers.OpenAICompatibleTranslator
import icu.nullptr.polyglot.util.logI
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class OpenAiPreset(
    val id: String,
    val name: String,
    val endpoint: String,
    val apiKey: String,
    val model: String,
    val thinking: String,
    val thinkingOffParams: String,
    val thinkingOnParams: String,
    val temperature: String,
    val legacySlot: Int = -1,
)

object ConfigTransfer {
    const val MAX_PRESET_COUNT = 20
    private const val TAG = "ConfigTransfer"
    private const val SCHEMA_VERSION = 1
    private val prettyGson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()
    private val fileTimeFormat = ThreadLocal.withInitial {
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    }

    fun loadPresets(): List<OpenAiPreset> {
        val raw = PolyglotCore.config.openAiPresetsJson
        if (raw.isBlank()) return emptyList()
        val parsed = ArrayList<OpenAiPreset>()
        val seenIds = HashSet<String>()
        runCatching {
            val array = JsonParser.parseString(raw).asJsonArray
            for ((index, el) in array.withIndex()) {
                if (parsed.size >= MAX_PRESET_COUNT) break
                if (!el.isJsonObject) continue
                val obj = el.asJsonObject
                val legacySlot = obj.optInt("slot", -1)
                val rawId = obj.optString("id").trim()
                val baseId = when {
                    rawId.isNotEmpty() -> rawId
                    legacySlot >= 0 -> "legacy_slot_$legacySlot"
                    else -> "legacy_idx_$index"
                }
                var uniqueId = baseId
                var suffix = 1
                while (!seenIds.add(uniqueId)) {
                    uniqueId = "${baseId}_${suffix++}"
                }
                val model = obj.optString("model")
                val name = obj.optString("name").trim().ifEmpty {
                    model.trim().ifEmpty { "Preset ${parsed.size + 1}" }
                }
                parsed.add(
                    OpenAiPreset(
                        id = uniqueId,
                        name = name,
                        endpoint = obj.optString("endpoint"),
                        apiKey = obj.optString("apiKey"),
                        model = model,
                        thinking = obj.optString("thinking"),
                        thinkingOffParams = obj.optString("thinkingOffParams"),
                        thinkingOnParams = obj.optString("thinkingOnParams"),
                        temperature = obj.optString("temperature"),
                        legacySlot = legacySlot,
                    ),
                )
            }
        }
        return parsed
    }

    fun addPresetFromCurrent(customName: String): OpenAiPreset? {
        val presets = loadPresets().toMutableList()
        if (presets.size >= MAX_PRESET_COUNT) return null
        val cfg = PolyglotCore.config
        val label = customName.trim().ifEmpty {
            cfg.openAiModel.trim().ifEmpty { "Preset ${presets.size + 1}" }
        }
        val created = OpenAiPreset(
            id = UUID.randomUUID().toString(),
            name = label,
            endpoint = cfg.openAiEndpoint,
            apiKey = cfg.openAiApiKey,
            model = cfg.openAiModel,
            thinking = cfg.openAiThinking,
            thinkingOffParams = cfg.openAiThinkingOffParams,
            thinkingOnParams = cfg.openAiThinkingOnParams,
            temperature = cfg.openAiTemperature,
        )
        presets.add(created)
        persistPresets(presets)
        logI(TAG, "Added OpenAI preset: id=${created.id}, name=$label, model=${cfg.openAiModel}")
        return created
    }

    fun overwritePresetWithCurrent(id: String, customName: String? = null): OpenAiPreset? {
        val presets = loadPresets().toMutableList()
        val index = presets.indexOfFirst { it.id == id }
        if (index < 0) return null
        val existing = presets[index]
        val cfg = PolyglotCore.config
        val label = customName?.trim()?.ifEmpty { null } ?: existing.name
        val updated = existing.copy(
            name = label,
            endpoint = cfg.openAiEndpoint,
            apiKey = cfg.openAiApiKey,
            model = cfg.openAiModel,
            thinking = cfg.openAiThinking,
            thinkingOffParams = cfg.openAiThinkingOffParams,
            thinkingOnParams = cfg.openAiThinkingOnParams,
            temperature = cfg.openAiTemperature,
        )
        presets[index] = updated
        persistPresets(presets)
        logI(TAG, "Overwrote OpenAI preset: id=$id, name=$label, model=${cfg.openAiModel}")
        return updated
    }

    fun renamePreset(id: String, newName: String): OpenAiPreset? {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return null
        val presets = loadPresets().toMutableList()
        val index = presets.indexOfFirst { it.id == id }
        if (index < 0) return null
        val updated = presets[index].copy(name = trimmed)
        presets[index] = updated
        persistPresets(presets)
        logI(TAG, "Renamed OpenAI preset: id=$id, name=$trimmed")
        return updated
    }

    fun applyPreset(id: String): OpenAiPreset? {
        val preset = loadPresets().firstOrNull { it.id == id } ?: return null
        val cfg = PolyglotCore.config
        cfg.openAiEndpoint = preset.endpoint
        if (preset.apiKey.isNotBlank()) {
            cfg.openAiApiKey = preset.apiKey
        }
        cfg.openAiModel = preset.model
        if (preset.thinking.isNotBlank()) {
            cfg.openAiThinking = preset.thinking
        }
        cfg.openAiThinkingOffParams = preset.thinkingOffParams
        cfg.openAiThinkingOnParams = preset.thinkingOnParams
        cfg.openAiTemperature = preset.temperature
        TranslationScheduler.onConfigChanged()
        logI(TAG, "Applied OpenAI preset: id=$id, name=${preset.name}, model=${preset.model}")
        return preset
    }

    fun deletePreset(id: String): OpenAiPreset? {
        val presets = loadPresets().toMutableList()
        val index = presets.indexOfFirst { it.id == id }
        if (index < 0) return null
        val removed = presets.removeAt(index)
        persistPresets(presets)
        logI(TAG, "Deleted OpenAI preset: id=$id, name=${removed.name}")
        return removed
    }

    fun isCurrentPreset(preset: OpenAiPreset): Boolean {
        val cfg = PolyglotCore.config
        val currentKey = cfg.openAiApiKey.trim()
        if (currentKey.isEmpty()) return false
        val presetKey = preset.apiKey.trim()
        if (presetKey.isNotEmpty() && presetKey != currentKey) return false
        return normalizeEndpoint(cfg.openAiEndpoint) == normalizeEndpoint(preset.endpoint) &&
            cfg.openAiModel.trim() == preset.model.trim() &&
            normalizeThinking(cfg.openAiThinking) == normalizeThinking(preset.thinking) &&
            cfg.openAiTemperature.trim() == preset.temperature.trim()
    }

    private fun normalizeEndpoint(raw: String): String =
        raw.trim().ifEmpty { OpenAICompatibleTranslator.DEFAULT_ENDPOINT }.trimEnd('/')

    private fun normalizeThinking(raw: String): String =
        raw.trim().ifEmpty { ConfigManager.THINKING_DEFAULT }

    private fun persistPresets(presets: List<OpenAiPreset>) {
        val array = JsonArray()
        for (preset in presets.take(MAX_PRESET_COUNT)) {
            array.add(
                JsonObject().apply {
                    addProperty("id", preset.id)
                    if (preset.legacySlot >= 0) {
                        addProperty("slot", preset.legacySlot)
                    }
                    addProperty("name", preset.name)
                    addProperty("endpoint", preset.endpoint)
                    addProperty("apiKey", preset.apiKey)
                    addProperty("model", preset.model)
                    addProperty("thinking", preset.thinking)
                    addProperty("thinkingOffParams", preset.thinkingOffParams)
                    addProperty("thinkingOnParams", preset.thinkingOnParams)
                    addProperty("temperature", preset.temperature)
                },
            )
        }
        PolyglotCore.config.openAiPresetsJson = array.toString()
    }

    fun exportJsonString(includeSecrets: Boolean = false): String {
        val cfg = PolyglotCore.config
        val root = JsonObject().apply {
            addProperty("schemaVersion", SCHEMA_VERSION)
            addProperty("enabled", cfg.enabled)
            addProperty("provider", cfg.provider)
            addProperty("targetLanguage", cfg.targetLanguage)
            addProperty("skipLanguages", cfg.skipLanguages)
            addProperty("subtitleMode", cfg.subtitleMode)
            addProperty("bilingualStyleEnabled", cfg.bilingualStyleEnabled)
            addProperty("subtitleCenterAlignEnabled", cfg.subtitleCenterAlignEnabled)
            addProperty("watchPageOnlyEnabled", cfg.watchPageOnlyEnabled)
            addProperty("requestTimeoutMs", cfg.requestTimeoutMs)
            addProperty("maxRetries", cfg.maxRetries)
            addProperty("microsoftEndpoint", cfg.microsoftEndpoint)
            if (includeSecrets) {
                addProperty("microsoftApiKey", cfg.microsoftApiKey)
            }
            addProperty("microsoftRegion", cfg.microsoftRegion)
            addProperty("openAiEndpoint", cfg.openAiEndpoint)
            if (includeSecrets) {
                addProperty("openAiApiKey", cfg.openAiApiKey)
            }
            addProperty("openAiModel", cfg.openAiModel)
            addProperty("openAiTranslationMode", cfg.openAiTranslationMode)
            addProperty("probeLines", cfg.probeLines)
            addProperty("debounceMs", cfg.debounceMs)
            addProperty("batchSize", cfg.batchSize)
            addProperty("prefetchChunks", cfg.prefetchChunks)
            addProperty("localCacheEnabled", cfg.localCacheEnabled)
            addProperty("debugLogEnabled", cfg.debugLogEnabled)
            addProperty("openAiTemperature", cfg.openAiTemperature)
            addProperty("glossaryEnabled", cfg.glossaryEnabled)
            addProperty("glossaryText", cfg.glossaryText)
            addProperty("dailyTokenBudget", cfg.dailyTokenBudget)
            addProperty("openAiSystemPrompt", cfg.openAiSystemPrompt)
            addProperty("openAiUserPrompt", cfg.openAiUserPrompt)
            addProperty("openAiBatchPrompt", cfg.openAiBatchPrompt)
            addProperty("openAiThinking", cfg.openAiThinking)
            addProperty("openAiThinkingOffParams", cfg.openAiThinkingOffParams)
            addProperty("openAiThinkingOnParams", cfg.openAiThinkingOnParams)
            if (cfg.openAiPresetsJson.isNotBlank()) {
                exportPresetsElement(cfg.openAiPresetsJson, includeSecrets)?.let {
                    add("openAiPresets", it)
                }
            }
        }
        return prettyGson.toJson(root)
    }

    private fun exportPresetsElement(raw: String, includeSecrets: Boolean): JsonArray? =
        runCatching {
            val source = JsonParser.parseString(raw).asJsonArray
            if (includeSecrets) return@runCatching source
            JsonArray().apply {
                for (el in source) {
                    if (!el.isJsonObject) continue
                    val copy = el.asJsonObject.deepCopy()
                    copy.remove("apiKey")
                    add(copy)
                }
            }
        }.getOrNull()

    fun exportToClipboardAndDownloads(
        context: Context,
        includeSecrets: Boolean = false,
    ): Result<String> {
        val json = exportJsonString(includeSecrets = includeSecrets)
        runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("PolyglotYT Config", json))
        }
        val suffix = if (includeSecrets) "_full" else ""
        val fileName = "PolyglotYT_config_${fileTimeFormat.get()?.format(Date()) ?: System.currentTimeMillis()}$suffix.json"
        val bytes = json.toByteArray(Charsets.UTF_8)
        return runCatching {
            val savedPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/json")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("MediaStore insert returned null")
                try {
                    resolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: throw IllegalStateException("Unable to open MediaStore output stream")
                    val completed = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                    resolver.update(uri, completed, null, null)
                } catch (e: Throwable) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw e
                }
                "Download/$fileName"
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val target = if (dir != null && (dir.exists() || dir.mkdirs())) {
                    File(dir, fileName)
                } else {
                    File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, fileName)
                }
                target.writeBytes(bytes)
                target.absolutePath
            }
            logI(TAG, "Exported config (includeSecrets=$includeSecrets) to $savedPath")
            savedPath
        }
    }

    fun readClipboardJsonOrEmpty(context: Context): String {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
        val text = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
        return if (text.startsWith("{") && text.endsWith("}")) text else ""
    }

    fun importFromJson(raw: String): Result<Int> =
        runCatching {
            val trimmed = raw.trim()
            require(trimmed.isNotEmpty()) { "Empty JSON input" }
            val parsed = JsonParser.parseString(trimmed)
            require(parsed != null && parsed.isJsonObject) { "Root must be a JSON object" }
            val root = parsed.asJsonObject

            val enabled = root.optBoolOrNull("enabled")
            val provider = root.optStringOrNull("provider")?.also { p ->
                require(
                    p == ConfigManager.PROVIDER_GOOGLE ||
                        p == ConfigManager.PROVIDER_MICROSOFT ||
                        p == ConfigManager.PROVIDER_OPENAI,
                ) { "Unsupported provider: $p" }
            }
            val targetLanguage = root.optStringOrNull("targetLanguage")
            val skipLanguages = root.optStringOrNull("skipLanguages")
            val subtitleMode = root.optStringOrNull("subtitleMode")
            val bilingualStyleEnabled = root.optBoolOrNull("bilingualStyleEnabled")
            val subtitleCenterAlignEnabled = root.optBoolOrNull("subtitleCenterAlignEnabled")
            val watchPageOnlyEnabled = root.optBoolOrNull("watchPageOnlyEnabled")
            val requestTimeoutMs = root.optIntOrNull("requestTimeoutMs")?.coerceAtLeast(3_000)
            val maxRetries = root.optIntOrNull("maxRetries")?.coerceIn(0, 5)
            val microsoftEndpoint = root.optStringOrNull("microsoftEndpoint")
            val microsoftApiKey = root.optStringOrNull("microsoftApiKey")
            val microsoftRegion = root.optStringOrNull("microsoftRegion")
            val openAiEndpoint = root.optStringOrNull("openAiEndpoint")
            val openAiApiKey = root.optStringOrNull("openAiApiKey")
            val openAiModel = root.optStringOrNull("openAiModel")
            val openAiTranslationMode = root.optStringOrNull("openAiTranslationMode")
            val probeLines = root.optIntOrNull("probeLines")?.coerceIn(0, 10)
            val debounceMs = root.optLongOrNull("debounceMs")?.coerceAtLeast(0L)
            val batchSize = root.optIntOrNull("batchSize")?.coerceIn(5, 50)
            val prefetchChunks = root.optIntOrNull("prefetchChunks")?.coerceIn(0, 3)
            val localCacheEnabled = root.optBoolOrNull("localCacheEnabled")
            val debugLogEnabled = root.optBoolOrNull("debugLogEnabled")
            val openAiTemperature = root.optStringOrNull("openAiTemperature")
            val glossaryEnabled = root.optBoolOrNull("glossaryEnabled")
            val glossaryText = root.optStringOrNull("glossaryText")
            val dailyTokenBudget = root.optLongOrNull("dailyTokenBudget")?.coerceAtLeast(0L)
            val openAiSystemPrompt = root.optStringOrNull("openAiSystemPrompt")
            val openAiUserPrompt = root.optStringOrNull("openAiUserPrompt")
            val openAiBatchPrompt = root.optStringOrNull("openAiBatchPrompt")
            val openAiThinking = root.optStringOrNull("openAiThinking")
            val openAiThinkingOffParams = root.optStringOrNull("openAiThinkingOffParams")
            val openAiThinkingOnParams = root.optStringOrNull("openAiThinkingOnParams")
            val mergedPresetsJson = root.get("openAiPresets")
                ?.takeIf { it.isJsonArray }
                ?.asJsonArray
                ?.let { mergeImportedPresets(it).toString() }

            var applied = 0
            val cfg = PolyglotCore.config
            val committed = cfg.commitBatch {
                enabled?.let { putBoolean("enabled", it); applied++ }
                provider?.let { putString("translator_provider", it); applied++ }
                targetLanguage?.let { putString("target_language", it); applied++ }
                skipLanguages?.let { putString("skip_languages", it); applied++ }
                subtitleMode?.let { putString("bilingual_order", it); applied++ }
                bilingualStyleEnabled?.let { putBoolean("bilingual_style_enabled", it); applied++ }
                subtitleCenterAlignEnabled?.let { putBoolean("subtitle_center_align_enabled", it); applied++ }
                watchPageOnlyEnabled?.let { putBoolean("watch_page_only_enabled", it); applied++ }
                requestTimeoutMs?.let { putInt("request_timeout_ms", it); applied++ }
                maxRetries?.let { putInt("max_retries", it); applied++ }
                microsoftEndpoint?.let { putString("microsoft_endpoint", it); applied++ }
                microsoftApiKey?.let { putString("microsoft_api_key", it); applied++ }
                microsoftRegion?.let { putString("microsoft_region", it); applied++ }
                openAiEndpoint?.let { putString("openai_endpoint", it); applied++ }
                openAiApiKey?.let { putString("openai_api_key", it); applied++ }
                openAiModel?.let { putString("openai_model", it); applied++ }
                openAiTranslationMode?.let { putString("openai_translation_mode", it); applied++ }
                probeLines?.let { putInt("probe_lines", it); applied++ }
                debounceMs?.let { putLong("debounce_ms", it); applied++ }
                batchSize?.let { putInt("batch_size", it); applied++ }
                prefetchChunks?.let { putInt("prefetch_chunks", it); applied++ }
                localCacheEnabled?.let { putBoolean("local_cache_enabled", it); applied++ }
                debugLogEnabled?.let { putBoolean("debug_log_enabled", it); applied++ }
                openAiTemperature?.let { putString("openai_temperature", it); applied++ }
                glossaryEnabled?.let { putBoolean("glossary_enabled", it); applied++ }
                glossaryText?.let { putString("glossary_text", it); applied++ }
                dailyTokenBudget?.let { putLong("daily_token_budget", it); applied++ }
                openAiSystemPrompt?.let { putString("openai_system_prompt", it); applied++ }
                openAiUserPrompt?.let { putString("openai_user_prompt", it); applied++ }
                openAiBatchPrompt?.let { putString("openai_batch_prompt", it); applied++ }
                openAiThinking?.let { putString("openai_thinking", it); applied++ }
                openAiThinkingOffParams?.let { putString("openai_thinking_off_params", it); applied++ }
                openAiThinkingOnParams?.let { putString("openai_thinking_on_params", it); applied++ }
                mergedPresetsJson?.let { putString("openai_presets_json", it); applied++ }
                require(applied > 0) { "No valid configuration fields found" }
            }
            require(committed) { "SharedPreferences commit failed" }
            if (provider != null) {
                require(cfg.provider == provider) { "Post-import read-back mismatch for provider" }
            }
            if (targetLanguage != null) {
                require(cfg.targetLanguage == targetLanguage) { "Post-import read-back mismatch for targetLanguage" }
            }
            if (openAiModel != null) {
                require(cfg.openAiModel == openAiModel) { "Post-import read-back mismatch for openAiModel" }
            }
            TranslationScheduler.onConfigChanged()
            logI(TAG, "Imported $applied configuration field(s) (read-back verified)")
            applied
        }

    private fun mergeImportedPresets(incoming: JsonArray): JsonArray {
        val existing = loadPresets()
        val existingById = existing.associateBy { it.id }
        val existingByLegacySlot = existing.filter { it.legacySlot >= 0 }.associateBy { it.legacySlot }
        val seenIds = HashSet<String>()
        return JsonArray().apply {
            for (el in incoming) {
                if (size() >= MAX_PRESET_COUNT) break
                if (!el.isJsonObject) continue
                val copy = el.asJsonObject.deepCopy()
                val legacySlot = copy.optInt("slot", -1)
                val rawId = copy.optString("id").trim()
                val resolvedId = when {
                    rawId.isNotEmpty() -> rawId
                    legacySlot >= 0 -> "legacy_slot_$legacySlot"
                    else -> UUID.randomUUID().toString()
                }
                var uniqueId = resolvedId
                var suffix = 1
                while (!seenIds.add(uniqueId)) {
                    uniqueId = "${resolvedId}_${suffix++}"
                }
                copy.addProperty("id", uniqueId)
                val incomingKey = copy.optString("apiKey")
                if (incomingKey.isBlank()) {
                    val incomingEndpoint = normalizeEndpoint(copy.optString("endpoint"))
                    val localMatch = existingById[resolvedId]?.takeIf {
                        it.apiKey.isNotBlank() && normalizeEndpoint(it.endpoint) == incomingEndpoint
                    } ?: legacySlot.takeIf { it >= 0 }?.let { slot ->
                        existingByLegacySlot[slot]?.takeIf {
                            it.apiKey.isNotBlank() && normalizeEndpoint(it.endpoint) == incomingEndpoint
                        }
                    }
                    if (localMatch != null) {
                        copy.addProperty("apiKey", localMatch.apiKey)
                    }
                }
                add(copy)
            }
        }
    }

    private fun JsonObject.optString(key: String): String = optStringOrNull(key).orEmpty()

    private fun JsonObject.optStringOrNull(key: String): String? =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString

    private fun JsonObject.optInt(key: String, default: Int): Int = optIntOrNull(key) ?: default

    private fun JsonObject.optIntOrNull(key: String): Int? =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asInt }.getOrNull()

    private fun JsonObject.optLongOrNull(key: String): Long? =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asLong }.getOrNull()

    private fun JsonObject.optBoolOrNull(key: String): Boolean? =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asBoolean }.getOrNull()
}
