package icu.nullptr.polyglot.patches.youtube

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.patch.resourceXmlOrNull
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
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
private const val BUNDLED_STRINGS_DEFAULT = "polyglot/values/strings.xml"
private const val BUNDLED_STRINGS_ZH_CN = "polyglot/values-zh-rCN/strings.xml"

private data class LifecycleGuardSpec(
    val name: String,
    val parameterTypes: List<String>,
    val returnType: String,
    val required: Boolean
)

private val LICENSE_ACTIVITY_LIFECYCLE_SPECS = listOf(
    LifecycleGuardSpec("onSaveInstanceState", listOf("Landroid/os/Bundle;"), "V", required = true),
    LifecycleGuardSpec(
        "onSaveInstanceState",
        listOf("Landroid/os/Bundle;", "Landroid/os/PersistableBundle;"),
        "V",
        required = false
    ),
    LifecycleGuardSpec("onRestoreInstanceState", listOf("Landroid/os/Bundle;"), "V", required = false),
    LifecycleGuardSpec(
        "onRestoreInstanceState",
        listOf("Landroid/os/Bundle;", "Landroid/os/PersistableBundle;"),
        "V",
        required = false
    ),
    LifecycleGuardSpec("onPostCreate", listOf("Landroid/os/Bundle;"), "V", required = false),
    LifecycleGuardSpec("onStart", emptyList(), "V", required = false),
    LifecycleGuardSpec("onResume", emptyList(), "V", required = false),
    LifecycleGuardSpec("onPostResume", emptyList(), "V", required = false),
    LifecycleGuardSpec("onPause", emptyList(), "V", required = false),
    LifecycleGuardSpec("onStop", emptyList(), "V", required = false),
    LifecycleGuardSpec("onRestart", emptyList(), "V", required = false),
    LifecycleGuardSpec("onDestroy", emptyList(), "V", required = false),
    LifecycleGuardSpec("onBackPressed", emptyList(), "V", required = false),
    LifecycleGuardSpec("onConfigurationChanged", listOf("Landroid/content/res/Configuration;"), "V", required = false),
    LifecycleGuardSpec("onNewIntent", listOf("Landroid/content/Intent;"), "V", required = false),
    LifecycleGuardSpec("onOptionsItemSelected", listOf("Landroid/view/MenuItem;"), "Z", required = false)
)

@Suppress("unused")
val polyglotCaptionSpikePatch = patch(
    name = "PolyglotYT Captions (Phase 1 Core)",
    description = "Phase 1 core decoupling build for PolyglotYT bilingual subtitles: " +
        "ports caption pipeline, scheduler, SharedPreferences config, and translation engine (stubbed in Phase 1), " +
        "with PlayerType reflection reading and LicenseActivity settings host. " +
        "WARNING: Conflicts with the official Morphe Captions patch's bilingual subtitles feature; " +
        "disable bilingual subtitles in official Morphe Captions when patching with both sources."
) {
    compatibleWith(COMPATIBILITY_YOUTUBE)

    dependsOn(polyglotContextPatch)

    execute {
        val logger = Logger.getLogger("PolyglotCaptionSpikePatch")
        val matches = CaptionFingerprintMatcher.resolveAll()

        logFingerprintAudit(logger, matches)

        hookTimelineBuild(matches.timelineBuild)
        matches.renderTextMethods.forEach { hookRenderText(it) }
        matches.overlayUpdateMethods.forEach { hookOverlayUpdate(it) }
        matches.trackStateMethods.forEach { hookTrackState(it) }

        val targetPackage = resolveManifestPackageName()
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
            "invoke-static { v$returnReg }, $CAPTION_BRIDGE->onTimelineBuilt(Ljava/lang/Object;)V"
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
        "invoke-static { p0, p1 }, $CAPTION_BRIDGE->onCaptionRenderText(Landroid/view/View;Ljava/lang/CharSequence;)V"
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
        "invoke-static { p0, p1 }, $CAPTION_BRIDGE->onCaptionOverlayUpdate(Landroid/view/View;Ljava/util/List;)V"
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
        "invoke-static { $trackReg }, $CAPTION_BRIDGE->onCaptionTrackState(Ljava/lang/Object;)V"
    )
}

private fun resolveManifestPackageName(): String {
    return resourceXml("AndroidManifest.xml").use { manifest ->
        manifest.root.attribute("package") ?: "com.google.android.youtube"
    }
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

    val zhEntries = loadBundledStrings(BUNDLED_STRINGS_ZH_CN)
    var zhInjected = 0
    resourceXmlOrNull("res/values-zh-rCN/strings.xml")?.use { strings ->
        for ((name, value) in zhEntries) {
            if (strings.resourceOrNull(name) == null) {
                strings.root.appendChild("string") {
                    setAttribute("name", name)
                    text = value
                }
                zhInjected++
            }
        }
    }
    logger.info("[PolyglotYT] Injected polyglot_ strings (default=$defaultInjected, zh-rCN=$zhInjected)")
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
            "Settings XML assertion failed: neither res/xml/settings_fragment_cairo.xml nor res/xml/settings_fragment.xml was found"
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
            "Single-match assertion failed for LicenseActivity class: expected 1, found ${licenseClasses.size}"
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
            "Single-match assertion failed for LicenseActivity.onCreate(Bundle): expected 1, found ${onCreateMatches.size}"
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
        """
    )
    logger.info("[PolyglotYT] Guarded $LICENSE_ACTIVITY_DESCRIPTOR->onCreate(Landroid/os/Bundle;)V (super=$superClass)")

    for (spec in LICENSE_ACTIVITY_LIFECYCLE_SPECS) {
        guardLifecycleMethod(mutableClass, superClass, spec, logger)
    }
}

private fun guardLifecycleMethod(
    mutableClass: MutableClass,
    superClass: String,
    spec: LifecycleGuardSpec,
    logger: Logger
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
                "Single-match assertion failed for required LicenseActivity.$sig: expected 1, found 0"
            )
        }
        logger.info("[PolyglotYT] Skipped LicenseActivity.$sig (not overridden in target APK)")
        return
    }

    if (matches.size != 1) {
        throw PatchException(
            "Single-match assertion failed for LicenseActivity.$sig: expected 1, found ${matches.size}"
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
    sb.appendLine("[PolyglotYT] Phase 1 Fingerprint Audit (YouTube ${packageMetadata.versionName})")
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
