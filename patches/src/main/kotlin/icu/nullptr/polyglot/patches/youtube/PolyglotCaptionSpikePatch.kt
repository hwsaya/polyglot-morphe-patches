package icu.nullptr.polyglot.patches.youtube

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import java.util.logging.Logger

private const val CAPTION_BRIDGE = "Licu/nullptr/polyglot/extension/CaptionBridge;"
private const val SETTINGS_ACTIVITY_NAME = "icu.nullptr.polyglot.extension.PolyglotSettingsActivity"

@Suppress("unused")
val polyglotCaptionSpikePatch = patch(
    name = "PolyglotYT Captions (Phase 0 Spike)",
    description = "Phase 0 spike verification for PolyglotYT bilingual subtitle hooks, " +
        "PlayerType reflection reading, and standalone PolyglotSettingsActivity injection. " +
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

        injectSettingsActivityManifest(logger)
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

private fun injectSettingsActivityManifest(logger: Logger) {
    resourceXml("AndroidManifest.xml").use { manifest ->
        val application = manifest.elements("application").first()
        val alreadyDeclared = application.children("activity").any {
            it.attribute("android:name") == SETTINGS_ACTIVITY_NAME
        }
        if (!alreadyDeclared) {
            application.appendChild("activity") {
                setAttribute("android:name", SETTINGS_ACTIVITY_NAME)
                setAttribute("android:exported", "false")
                setAttribute(
                    "android:configChanges",
                    "orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden|keyboard"
                )
                setAttribute("android:theme", "@android:style/Theme.DeviceDefault.NoActionBar")
            }
            logger.info("[PolyglotYT] Injected $SETTINGS_ACTIVITY_NAME into AndroidManifest.xml")
        }
    }
}

private fun logFingerprintAudit(logger: Logger, matches: CaptionFingerprintMatches) {
    val sb = StringBuilder()
    sb.appendLine("[PolyglotYT] Phase 0 Fingerprint Audit (YouTube ${packageMetadata.versionName})")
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
