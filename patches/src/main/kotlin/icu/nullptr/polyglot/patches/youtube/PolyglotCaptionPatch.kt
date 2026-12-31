package icu.nullptr.polyglot.patches.youtube

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceFile
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.patch.resourceXmlOrNull
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import org.w3c.dom.Element
import java.util.logging.Logger
import javax.xml.parsers.DocumentBuilderFactory

private const val CAPTION_BRIDGE = "Licu/nullptr/polyglot/extension/CaptionBridge;"
private const val SETTINGS_HOST_CLASS = "Licu/nullptr/polyglot/extension/PolyglotSettingsHost;"
private const val LICENSE_ACTIVITY_DESCRIPTOR = "Lcom/google/android/libraries/social/licenses/LicenseActivity;"
private const val LICENSE_ACTIVITY_CLASS = "com.google.android.libraries.social.licenses.LicenseActivity"
private const val SETTINGS_INTENT_DATA = "polyglot_settings_intent"
private const val SETTINGS_ENTRY_KEY = "polyglot_settings_entry"
private const val SETTINGS_TITLE_KEY = "polyglot_settings_title"
private const val SETTINGS_ENTRY_TITLE_KEY = "polyglot_settings_entry_title"
private const val SETTINGS_ENTRY_SUMMARY_KEY = "polyglot_entry_summary_default"
private const val SETTINGS_ENTRY_ICON = "polyglot_outline_translate_24"
private const val BUNDLED_STRINGS_DEFAULT = "polyglot/values/strings.xml"
private const val BUNDLED_STRINGS_ZH = "polyglot/values-zh/strings.xml"
private const val BUNDLED_STRINGS_ZH_CN = "polyglot/values-zh-rCN/strings.xml"
private val ZH_VARIANT_RESOURCE_PATHS = listOf(
    "res/values-zh-rTW/strings.xml",
    "res/values-zh-rHK/strings.xml",
    "res/values-b+zh+Hant/strings.xml",
    "res/values-b+zh+Hant+TW/strings.xml",
    "res/values-b+zh+Hant+HK/strings.xml",
    "res/values-b+zh+Hans/strings.xml",
)
private const val BUNDLED_DRAWABLE_PREFIX = "polyglot/drawable/"

private val BUNDLED_DRAWABLE_NAMES = listOf(
    "polyglot_outline_bar_chart_24.xml",
    "polyglot_outline_bolt_24.xml",
    "polyglot_outline_bookmarks_24.xml",
    "polyglot_outline_bug_report_24.xml",
    "polyglot_outline_build_24.xml",
    "polyglot_outline_chat_24.xml",
    "polyglot_outline_check_circle_24.xml",
    "polyglot_outline_closed_caption_24.xml",
    "polyglot_outline_data_object_24.xml",
    "polyglot_outline_database_24.xml",
    "polyglot_outline_delete_24.xml",
    "polyglot_outline_delete_sweep_24.xml",
    "polyglot_outline_deployed_code_24.xml",
    "polyglot_outline_download_24.xml",
    "polyglot_outline_fast_forward_24.xml",
    "polyglot_outline_file_open_24.xml",
    "polyglot_outline_format_size_24.xml",
    "polyglot_outline_hourglass_24.xml",
    "polyglot_outline_key_24.xml",
    "polyglot_outline_language_24.xml",
    "polyglot_outline_linked_services_24.xml",
    "polyglot_outline_menu_book_24.xml",
    "polyglot_outline_network_check_24.xml",
    "polyglot_outline_ondemand_video_24.xml",
    "polyglot_outline_psychology_24.xml",
    "polyglot_outline_refresh_24.xml",
    "polyglot_outline_savings_24.xml",
    "polyglot_outline_thermostat_24.xml",
    "polyglot_outline_timer_24.xml",
    "polyglot_outline_translate_24.xml",
    "polyglot_outline_tune_24.xml",
    "polyglot_outline_upload_24.xml",
    "polyglot_outline_view_agenda_24.xml",
    "polyglot_outline_warning_24.xml",
)

private data class LifecycleGuardSpec(
    val name: String,
    val parameterTypes: List<String>,
    val returnType: String,
    val required: Boolean,
)

private val LICENSE_ACTIVITY_LIFECYCLE_SPECS = listOf(
    LifecycleGuardSpec("onSaveInstanceState", listOf("Landroid/os/Bundle;"), "V", required = true),
    LifecycleGuardSpec(
        "onSaveInstanceState",
        listOf("Landroid/os/Bundle;", "Landroid/os/PersistableBundle;"),
        "V",
        required = false,
    ),
    LifecycleGuardSpec("onRestoreInstanceState", listOf("Landroid/os/Bundle;"), "V", required = false),
    LifecycleGuardSpec(
        "onRestoreInstanceState",
        listOf("Landroid/os/Bundle;", "Landroid/os/PersistableBundle;"),
        "V",
        required = false,
    ),
    LifecycleGuardSpec("onPostCreate", listOf("Landroid/os/Bundle;"), "V", required = false),
    LifecycleGuardSpec("onStart", emptyList(), "V", required = false),
    LifecycleGuardSpec("onResume", emptyList(), "V", required = false),
    LifecycleGuardSpec("onPostResume", emptyList(), "V", required = false),
    LifecycleGuardSpec("onPause", emptyList(), "V", required = false),
    LifecycleGuardSpec("onStop", emptyList(), "V", required = false),
    LifecycleGuardSpec("onRestart", emptyList(), "V", required = false),
    LifecycleGuardSpec("onConfigurationChanged", listOf("Landroid/content/res/Configuration;"), "V", required = false),
    LifecycleGuardSpec("onNewIntent", listOf("Landroid/content/Intent;"), "V", required = false),
    LifecycleGuardSpec("onOptionsItemSelected", listOf("Landroid/view/MenuItem;"), "Z", required = false),
)

@Suppress("unused")
val polyglotCaptionPatch = patch(
    name = "PolyglotYT Captions",
    description = "Adds real-time bilingual subtitle translation to YouTube with OpenAI-compatible, " +
        "Microsoft Translator, and Google Translate backends, native settings UI, player toggle control, " +
        "and JSON config import/export. " +
        "WARNING: Conflicts with the official Morphe Captions patch's bilingual subtitles feature; " +
        "disable bilingual subtitles in official Morphe Captions when patching with both sources.",
) {
    compatibleWith(COMPATIBILITY_YOUTUBE)

    dependsOn(polyglotContextPatch)

    execute {
        val logger = Logger.getLogger("PolyglotCaptionPatch")
        val matches = CaptionFingerprintMatcher.resolveAll()

        logFingerprintAudit(logger, matches)

        hookTimelineBuild(matches.timelineBuild)
        matches.renderTextMethods.forEach { hookRenderText(it) }
        matches.overlayUpdateMethods.forEach { hookOverlayUpdate(it) }
        matches.trackStateMethods.forEach { hookTrackState(it) }

        val targetPackage = resolveManifestPackageName()
        injectPolyglotDrawables(logger)
        injectPolyglotStrings(logger)
        injectSettingsEntryXml(logger, targetPackage)
        hookLicenseActivityLifecycle(logger)
    }
}

private fun hookTimelineBuild(target: MatchedMethod) {
    val mutableClass = mutableClassDefBy(target.classDef)
    val mutableMethod = mutableClass.methods.first {
        it.name == target.method.name
            && it.parameterTypes == target.method.parameterTypes
            && it.returnType == target.method.returnType
    }
    val impl = mutableMethod.implementation ?: return
    val returnIndices = impl.instructions.withIndex()
        .filter { it.value.opcode == Opcode.RETURN_OBJECT }
        .map { it.index }
        .asReversed()

    for (index in returnIndices) {
        val returnReg = (impl.instructions[index] as OneRegisterInstruction).registerA
        mutableMethod.addInstructionsAtControlFlowLabel(
            index,
            "invoke-static { v$returnReg }, $CAPTION_BRIDGE->onTimelineBuilt(Ljava/lang/Object;)V",
        )
    }
}

private fun hookRenderText(target: MatchedMethod) {
    val mutableClass = mutableClassDefBy(target.classDef)
    val mutableMethod = mutableClass.methods.first {
        it.name == target.method.name
            && it.parameterTypes == target.method.parameterTypes
            && it.returnType == target.method.returnType
    }
    mutableMethod.addInstructions(
        0,
        """
            const-string t0, "${target.method.name}"
            invoke-static { p0, p1, t0 }, $CAPTION_BRIDGE->onCaptionRenderText(Landroid/view/View;Ljava/lang/CharSequence;Ljava/lang/String;)Ljava/lang/CharSequence;
            move-result-object p1
        """,
    )
}

private fun hookOverlayUpdate(target: MatchedMethod) {
    val mutableClass = mutableClassDefBy(target.classDef)
    val mutableMethod = mutableClass.methods.first {
        it.name == target.method.name
            && it.parameterTypes == target.method.parameterTypes
            && it.returnType == target.method.returnType
    }
    mutableMethod.addInstructions(
        0,
        "invoke-static { p0, p1 }, $CAPTION_BRIDGE->onCaptionOverlayUpdate(Landroid/view/View;Ljava/util/List;)V",
    )
}

private fun hookTrackState(target: MatchedMethod) {
    val mutableClass = mutableClassDefBy(target.classDef)
    val mutableMethod = mutableClass.methods.first {
        it.name == target.method.name
            && it.parameterTypes == target.method.parameterTypes
            && it.returnType == target.method.returnType
    }
    val trackReg = if (AccessFlags.STATIC.isSet(mutableMethod.accessFlags)) "p0" else "p1"
    mutableMethod.addInstructions(
        0,
        "invoke-static { $trackReg }, $CAPTION_BRIDGE->onCaptionTrackState(Ljava/lang/Object;)V",
    )
}

private fun resolveManifestPackageName(): String {
    return resourceXml("AndroidManifest.xml").use { manifest ->
        manifest.root.attribute("package") ?: "com.google.android.youtube"
    }
}

private fun injectPolyglotDrawables(logger: Logger) {
    val classLoader = CaptionFingerprintMatcher::class.java.classLoader
        ?: throw PatchException("Unable to resolve patch ClassLoader for bundled drawables")
    var injected = 0
    for (fileName in BUNDLED_DRAWABLE_NAMES) {
        val resourcePath = BUNDLED_DRAWABLE_PREFIX + fileName
        val bytes = classLoader.getResourceAsStream(resourcePath)?.use { it.readBytes() }
            ?: throw PatchException("Missing bundled drawable resource: $resourcePath")
        val targetFile = resourceFile("res/drawable/$fileName")
        targetFile.parentFile?.mkdirs()
        targetFile.writeBytes(bytes)
        injected++
    }
    logger.info("[PolyglotYT] Injected $injected polyglot_ vector drawables into res/drawable/")
}

private fun loadBundledStrings(resourcePath: String): List<Pair<String, String>> {
    val stream = CaptionFingerprintMatcher::class.java.classLoader?.getResourceAsStream(resourcePath)
        ?: return emptyList()
    val result = mutableListOf<Pair<String, String>>()
    stream.use { input ->
        val factory = DocumentBuilderFactory.newInstance()
        val doc = factory.newDocumentBuilder().parse(input)
        val nodes = doc.getElementsByTagName("string")
        for (i in 0 until nodes.length) {
            val element = nodes.item(i) as? Element ?: continue
            val name = element.getAttribute("name")?.trim().orEmpty()
            if (name.isEmpty()) continue
            result += name to (element.textContent ?: "")
        }
    }
    return result
}

private fun injectPolyglotStrings(logger: Logger) {
    val defaultEntries = loadBundledStrings(BUNDLED_STRINGS_DEFAULT)
    var defaultInjected = 0
    resourceXml("res/values/strings.xml").use { strings ->
        if (strings.resourceOrNull(SETTINGS_TITLE_KEY) == null) {
            strings.root.appendChild("string") {
                setAttribute("name", SETTINGS_TITLE_KEY)
                text = "PolyglotYT"
            }
            defaultInjected++
        }
        if (strings.resourceOrNull(SETTINGS_ENTRY_TITLE_KEY) == null) {
            strings.root.appendChild("string") {
                setAttribute("name", SETTINGS_ENTRY_TITLE_KEY)
                text = "PolyglotYT"
            }
            defaultInjected++
        }
        for ((name, value) in defaultEntries) {
            if (strings.resourceOrNull(name) == null) {
                strings.root.appendChild("string") {
                    setAttribute("name", name)
                    text = value
                }
                defaultInjected++
            }
        }
    }

    val zhCnEntries = loadBundledStrings(BUNDLED_STRINGS_ZH_CN)
    var zhCnInjected = 0
    resourceXmlOrNull("res/values-zh-rCN/strings.xml")?.use { strings ->
        for ((name, value) in zhCnEntries) {
            if (strings.resourceOrNull(name) == null) {
                strings.root.appendChild("string") {
                    setAttribute("name", name)
                    text = value
                }
                zhCnInjected++
            }
        }
    }

    val zhGenericEntries = loadBundledStrings(BUNDLED_STRINGS_ZH)
    var zhGenericInjected = 0
    val existingZhGeneric = resourceXmlOrNull("res/values-zh/strings.xml")
    if (existingZhGeneric != null) {
        existingZhGeneric.use { strings ->
            for ((name, value) in zhGenericEntries) {
                if (strings.resourceOrNull(name) == null) {
                    strings.root.appendChild("string") {
                        setAttribute("name", name)
                        text = value
                    }
                    zhGenericInjected++
                }
            }
        }
    } else {
        val rawBytes = CaptionFingerprintMatcher::class.java.classLoader
            ?.getResourceAsStream(BUNDLED_STRINGS_ZH)
            ?.use { it.readBytes() }
            ?: throw PatchException("Missing bundled string resource: $BUNDLED_STRINGS_ZH")
        val targetFile = resourceFile("res/values-zh/strings.xml")
        targetFile.parentFile?.mkdirs()
        targetFile.writeBytes(rawBytes)
        zhGenericInjected = zhGenericEntries.size
    }

    val variantSummary = mutableListOf<String>()
    for (variantPath in ZH_VARIANT_RESOURCE_PATHS) {
        var count = 0
        resourceXmlOrNull(variantPath)?.use { strings ->
            for ((name, value) in zhGenericEntries) {
                if (strings.resourceOrNull(name) == null) {
                    strings.root.appendChild("string") {
                        setAttribute("name", name)
                        text = value
                    }
                    count++
                }
            }
        }
        if (count > 0) {
            variantSummary += "$variantPath=$count"
        }
    }

    logger.info(
        "[PolyglotYT] Injected polyglot_ strings " +
            "(default=$defaultInjected, zh=$zhGenericInjected, zh-rCN=$zhCnInjected, variants=$variantSummary)",
    )
}

private fun injectSettingsEntryXml(logger: Logger, targetPackage: String) {
    var injectedCount = 0

    resourceXmlOrNull("res/xml/settings_fragment_cairo.xml")?.use { xml ->
        val alreadyExists = xml.elements("Preference").any {
            it.attribute("android:key") == SETTINGS_ENTRY_KEY
        }
        if (!alreadyExists) {
            xml.root.insertChild(0, "PreferenceCategory") {
                setAttribute("android:title", "@string/$SETTINGS_TITLE_KEY")
                setAttribute("android:layout", "@layout/preference_group_title")
                appendChild("Preference") {
                    setAttribute("android:key", SETTINGS_ENTRY_KEY)
                    setAttribute("android:title", "@string/$SETTINGS_ENTRY_TITLE_KEY")
                    setAttribute("android:summary", "@string/$SETTINGS_ENTRY_SUMMARY_KEY")
                    setAttribute("android:icon", "@drawable/$SETTINGS_ENTRY_ICON")
                    setAttribute("android:layout", "@layout/preference_with_icon")
                    appendChild("intent") {
                        setAttribute("android:data", SETTINGS_INTENT_DATA)
                        setAttribute("android:targetClass", LICENSE_ACTIVITY_CLASS)
                        setAttribute("android:targetPackage", targetPackage)
                    }
                }
            }
        }
        injectedCount++
        logger.info("[PolyglotYT] Injected PolyglotYT settings entry into res/xml/settings_fragment_cairo.xml")
    }

    resourceXmlOrNull("res/xml/settings_fragment.xml")?.use { xml ->
        val alreadyExists = xml.elements("Preference").any {
            it.attribute("android:key") == SETTINGS_ENTRY_KEY
        }
        if (!alreadyExists) {
            xml.root.insertChild(0, "Preference") {
                setAttribute("android:key", SETTINGS_ENTRY_KEY)
                setAttribute("android:title", "@string/$SETTINGS_ENTRY_TITLE_KEY")
                setAttribute("android:summary", "@string/$SETTINGS_ENTRY_SUMMARY_KEY")
                setAttribute("android:icon", "@drawable/$SETTINGS_ENTRY_ICON")
                appendChild("intent") {
                    setAttribute("android:data", SETTINGS_INTENT_DATA)
                    setAttribute("android:targetClass", LICENSE_ACTIVITY_CLASS)
                    setAttribute("android:targetPackage", targetPackage)
                }
            }
        }
        injectedCount++
        logger.info("[PolyglotYT] Injected PolyglotYT settings entry into res/xml/settings_fragment.xml")
    }

    if (injectedCount < 1) {
        throw PatchException(
            "Settings XML assertion failed: neither res/xml/settings_fragment_cairo.xml nor res/xml/settings_fragment.xml was found",
        )
    }
}

private fun hookLicenseActivityLifecycle(logger: Logger) {
    val licenseClasses = mutableListOf<ClassDef>()
    classDefForEach { classDef ->
        if (classDef.type == LICENSE_ACTIVITY_DESCRIPTOR) {
            licenseClasses += classDef
        }
    }

    if (licenseClasses.size != 1) {
        throw PatchException(
            "Single-match assertion failed for LicenseActivity class: expected 1, found ${licenseClasses.size}",
        )
    }

    val licenseClass = licenseClasses.single()
    val superClass = licenseClass.superclass ?: "Landroid/app/Activity;"

    val declaredSummary = licenseClass.methods
        .filter { it.name != "<init>" && it.name != "<clinit>" }
        .joinToString { "${it.name}(${it.parameterTypes.joinToString("")})${it.returnType}" }
    logger.info("[PolyglotYT] LicenseActivity (super=$superClass) declared methods: [$declaredSummary]")

    val onCreateMatches = licenseClass.methods.filter { method ->
        method.name == "onCreate"
            && method.returnType == "V"
            && method.parameterTypes == listOf("Landroid/os/Bundle;")
            && method.implementation != null
    }
    if (onCreateMatches.size != 1) {
        throw PatchException(
            "Single-match assertion failed for LicenseActivity.onCreate(Bundle): expected 1, found ${onCreateMatches.size}",
        )
    }

    val mutableClass = mutableClassDefBy(licenseClass)
    val onCreateMethod = mutableClass.methods.first {
        it.name == "onCreate"
            && it.returnType == "V"
            && it.parameterTypes == listOf("Landroid/os/Bundle;")
    }
    onCreateMethod.addInstructions(
        0,
        """
            invoke-static { p0 }, $SETTINGS_HOST_CLASS->shouldIntercept(Landroid/app/Activity;)Z
            move-result t0
            if-eqz t0, :polyglot_passthrough
            invoke-super { p0, p1 }, $superClass->onCreate(Landroid/os/Bundle;)V
            invoke-static { p0, p1 }, $SETTINGS_HOST_CLASS->attach(Landroid/app/Activity;Landroid/os/Bundle;)V
            return-void
            :polyglot_passthrough
            nop
        """,
    )
    logger.info("[PolyglotYT] Guarded $LICENSE_ACTIVITY_DESCRIPTOR->onCreate(Landroid/os/Bundle;)V (super=$superClass)")

    for (spec in LICENSE_ACTIVITY_LIFECYCLE_SPECS) {
        guardLifecycleMethod(mutableClass, superClass, spec, logger)
    }

    ensureOnDestroyHook(mutableClass, superClass, logger)
    ensureOnBackPressedHook(mutableClass, superClass, logger)
    ensureOnActivityResultHook(mutableClass, superClass, logger)
}

private fun ensureOnDestroyHook(
    mutableClass: MutableClass,
    superClass: String,
    logger: Logger,
) {
    val existing = mutableClass.methods.firstOrNull { method ->
        method.name == "onDestroy"
            && method.parameterTypes.isEmpty()
            && method.returnType == "V"
            && method.implementation != null
    }
    if (existing != null) {
        existing.addInstructions(
            0,
            """
                const-string t0, "onDestroy"
                invoke-static { p0, t0 }, $SETTINGS_HOST_CLASS->shouldGuardLifecycle(Landroid/app/Activity;Ljava/lang/String;)Z
                move-result t0
                if-eqz t0, :polyglot_passthrough
                invoke-static { p0 }, $SETTINGS_HOST_CLASS->onDestroy(Landroid/app/Activity;)V
                invoke-super { p0 }, $superClass->onDestroy()V
                return-void
                :polyglot_passthrough
                nop
            """,
        )
        logger.info("[PolyglotYT] Guarded existing $LICENSE_ACTIVITY_DESCRIPTOR->onDestroy()V (super=$superClass)")
        return
    }

    val synthesized = ImmutableMethod(
        mutableClass.type,
        "onDestroy",
        emptyList(),
        "V",
        AccessFlags.PROTECTED.value,
        null,
        null,
        ImmutableMethodImplementation(2, emptyList(), null, null),
    ).toMutable()
    synthesized.addInstructions(
        0,
        """
            const-string v0, "onDestroy"
            invoke-static { p0, v0 }, $SETTINGS_HOST_CLASS->shouldGuardLifecycle(Landroid/app/Activity;Ljava/lang/String;)Z
            move-result v0
            if-eqz v0, :polyglot_passthrough
            invoke-static { p0 }, $SETTINGS_HOST_CLASS->onDestroy(Landroid/app/Activity;)V
            :polyglot_passthrough
            invoke-super { p0 }, $superClass->onDestroy()V
            return-void
        """,
    )
    mutableClass.methods.add(synthesized)
    logger.info("[PolyglotYT] Added $LICENSE_ACTIVITY_DESCRIPTOR->onDestroy()V hook (super=$superClass)")
}

private fun ensureOnBackPressedHook(
    mutableClass: MutableClass,
    superClass: String,
    logger: Logger,
) {
    val existing = mutableClass.methods.firstOrNull { method ->
        method.name == "onBackPressed"
            && method.parameterTypes.isEmpty()
            && method.returnType == "V"
            && method.implementation != null
    }
    if (existing != null) {
        existing.addInstructions(
            0,
            """
                const-string t0, "onBackPressed"
                invoke-static { p0, t0 }, $SETTINGS_HOST_CLASS->shouldGuardLifecycle(Landroid/app/Activity;Ljava/lang/String;)Z
                move-result t0
                if-eqz t0, :polyglot_passthrough
                invoke-static { p0 }, $SETTINGS_HOST_CLASS->onBackPressed(Landroid/app/Activity;)Z
                move-result t0
                if-nez t0, :polyglot_back_handled
                invoke-super { p0 }, $superClass->onBackPressed()V
                :polyglot_back_handled
                return-void
                :polyglot_passthrough
                nop
            """,
        )
        logger.info("[PolyglotYT] Guarded existing $LICENSE_ACTIVITY_DESCRIPTOR->onBackPressed()V")
        return
    }

    val synthesized = ImmutableMethod(
        mutableClass.type,
        "onBackPressed",
        emptyList(),
        "V",
        AccessFlags.PUBLIC.value,
        null,
        null,
        ImmutableMethodImplementation(2, emptyList(), null, null),
    ).toMutable()
    synthesized.addInstructions(
        0,
        """
            invoke-static { p0 }, $SETTINGS_HOST_CLASS->onBackPressed(Landroid/app/Activity;)Z
            move-result v0
            if-nez v0, :polyglot_back_handled
            invoke-super { p0 }, $superClass->onBackPressed()V
            :polyglot_back_handled
            return-void
        """,
    )
    mutableClass.methods.add(synthesized)
    logger.info("[PolyglotYT] Added $LICENSE_ACTIVITY_DESCRIPTOR->onBackPressed()V hook")
}

private fun ensureOnActivityResultHook(
    mutableClass: MutableClass,
    superClass: String,
    logger: Logger,
) {
    val paramTypes = listOf("I", "I", "Landroid/content/Intent;")
    val existing = mutableClass.methods.firstOrNull { method ->
        method.name == "onActivityResult"
            && method.parameterTypes == paramTypes
            && method.returnType == "V"
            && method.implementation != null
    }
    if (existing != null) {
        existing.addInstructions(
            0,
            """
                const-string t0, "onActivityResult"
                invoke-static { p0, t0 }, $SETTINGS_HOST_CLASS->shouldGuardLifecycle(Landroid/app/Activity;Ljava/lang/String;)Z
                move-result t0
                if-eqz t0, :polyglot_passthrough
                invoke-static { p0, p1, p2, p3 }, $SETTINGS_HOST_CLASS->onActivityResult(Landroid/app/Activity;IILandroid/content/Intent;)Z
                move-result t0
                if-nez t0, :polyglot_result_handled
                invoke-super { p0, p1, p2, p3 }, $superClass->onActivityResult(IILandroid/content/Intent;)V
                :polyglot_result_handled
                return-void
                :polyglot_passthrough
                nop
            """,
        )
        logger.info("[PolyglotYT] Guarded existing $LICENSE_ACTIVITY_DESCRIPTOR->onActivityResult(IILandroid/content/Intent;)V")
        return
    }

    val synthesized = ImmutableMethod(
        mutableClass.type,
        "onActivityResult",
        listOf(
            ImmutableMethodParameter("I", null, "requestCode"),
            ImmutableMethodParameter("I", null, "resultCode"),
            ImmutableMethodParameter("Landroid/content/Intent;", null, "data"),
        ),
        "V",
        AccessFlags.PROTECTED.value,
        null,
        null,
        ImmutableMethodImplementation(5, emptyList(), null, null),
    ).toMutable()
    synthesized.addInstructions(
        0,
        """
            invoke-static { p0, p1, p2, p3 }, $SETTINGS_HOST_CLASS->onActivityResult(Landroid/app/Activity;IILandroid/content/Intent;)Z
            move-result v0
            if-nez v0, :polyglot_result_handled
            invoke-super { p0, p1, p2, p3 }, $superClass->onActivityResult(IILandroid/content/Intent;)V
            :polyglot_result_handled
            return-void
        """,
    )
    mutableClass.methods.add(synthesized)
    logger.info("[PolyglotYT] Added $LICENSE_ACTIVITY_DESCRIPTOR->onActivityResult(IILandroid/content/Intent;)V hook")
}

private fun guardLifecycleMethod(
    mutableClass: MutableClass,
    superClass: String,
    spec: LifecycleGuardSpec,
    logger: Logger,
) {
    val sig = "${spec.name}(${spec.parameterTypes.joinToString("")})${spec.returnType}"
    val matches = mutableClass.methods.filter { method ->
        method.name == spec.name
            && method.parameterTypes == spec.parameterTypes
            && method.returnType == spec.returnType
            && method.implementation != null
    }

    if (matches.isEmpty()) {
        if (spec.required) {
            throw PatchException(
                "Single-match assertion failed for required LicenseActivity.$sig: expected 1, found 0",
            )
        }
        logger.info("[PolyglotYT] Skipped LicenseActivity.$sig (not overridden in target APK)")
        return
    }

    if (matches.size != 1) {
        throw PatchException(
            "Single-match assertion failed for LicenseActivity.$sig: expected 1, found ${matches.size}",
        )
    }

    val targetMethod = matches.single()
    val paramSig = spec.parameterTypes.joinToString("")
    val smali = when {
        spec.name == "onOptionsItemSelected" && spec.returnType == "Z" && spec.parameterTypes.size == 1 -> """
            const-string t0, "${spec.name}"
            invoke-static { p0, t0 }, $SETTINGS_HOST_CLASS->shouldGuardLifecycle(Landroid/app/Activity;Ljava/lang/String;)Z
            move-result t0
            if-eqz t0, :polyglot_passthrough
            invoke-static { p0, p1 }, $SETTINGS_HOST_CLASS->onOptionsItemSelected(Landroid/app/Activity;Landroid/view/MenuItem;)Z
            move-result t0
            if-eqz t0, :polyglot_super_options
            const/4 t0, 0x1
            return t0
            :polyglot_super_options
            invoke-super { p0, p1 }, $superClass->${spec.name}($paramSig)${spec.returnType}
            move-result t0
            return t0
            :polyglot_passthrough
            nop
        """
        spec.returnType == "V" && spec.parameterTypes.isEmpty() -> """
            const-string t0, "${spec.name}"
            invoke-static { p0, t0 }, $SETTINGS_HOST_CLASS->shouldGuardLifecycle(Landroid/app/Activity;Ljava/lang/String;)Z
            move-result t0
            if-eqz t0, :polyglot_passthrough
            invoke-super { p0 }, $superClass->${spec.name}()V
            return-void
            :polyglot_passthrough
            nop
        """
        spec.returnType == "V" && spec.parameterTypes.size == 1 -> """
            const-string t0, "${spec.name}"
            invoke-static { p0, t0 }, $SETTINGS_HOST_CLASS->shouldGuardLifecycle(Landroid/app/Activity;Ljava/lang/String;)Z
            move-result t0
            if-eqz t0, :polyglot_passthrough
            invoke-super { p0, p1 }, $superClass->${spec.name}($paramSig)V
            return-void
            :polyglot_passthrough
            nop
        """
        spec.returnType == "V" && spec.parameterTypes.size == 2 -> """
            const-string t0, "${spec.name}"
            invoke-static { p0, t0 }, $SETTINGS_HOST_CLASS->shouldGuardLifecycle(Landroid/app/Activity;Ljava/lang/String;)Z
            move-result t0
            if-eqz t0, :polyglot_passthrough
            invoke-super { p0, p1, p2 }, $superClass->${spec.name}($paramSig)V
            return-void
            :polyglot_passthrough
            nop
        """
        else -> throw PatchException("Unsupported lifecycle guard signature: $sig")
    }

    targetMethod.addInstructions(0, smali)
    logger.info("[PolyglotYT] Guarded $LICENSE_ACTIVITY_DESCRIPTOR->$sig (super=$superClass)")
}

private fun logFingerprintAudit(logger: Logger, matches: CaptionFingerprintMatches) {
    val sb = StringBuilder()
    sb.appendLine("[PolyglotYT] Fingerprint Audit (YouTube ${packageMetadata.versionName})")
    sb.appendLine("  [1a] addLineAnchor (1): ${matches.addLineAnchor.signature()}")
    sb.appendLine("  [1b] timelineBuild (1): ${matches.timelineBuild.signature()}")
    sb.appendLine("  [2]  renderText (${matches.renderTextMethods.size}):")
    matches.renderTextMethods.forEach { sb.appendLine("       - ${it.signature()}") }
    sb.appendLine("  [3]  overlayUpdate (${matches.overlayUpdateMethods.size}):")
    matches.overlayUpdateMethods.forEach { sb.appendLine("       - ${it.signature()}") }
    sb.appendLine("  [4a] trackClass (1): ${matches.trackClassDef.type}")
    sb.appendLine("  [4b] trackState (${matches.trackStateMethods.size}):")
    matches.trackStateMethods.forEach { sb.appendLine("       - ${it.signature()}") }
    logger.info(sb.toString())
}
