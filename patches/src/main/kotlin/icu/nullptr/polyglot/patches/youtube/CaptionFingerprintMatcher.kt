package icu.nullptr.polyglot.patches.youtube

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.classDefByStrings
import app.morphe.patcher.patch.classDefForEach
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference

internal data class MatchedMethod(
    val classDef: ClassDef,
    val method: Method
) {
    fun signature(): String {
        val params = method.parameterTypes.joinToString("")
        return "${classDef.type}->${method.name}($params)${method.returnType}"
    }
}

internal data class CaptionFingerprintMatches(
    val addLineAnchor: MatchedMethod,
    val timelineBuild: MatchedMethod,
    val renderTextMethods: List<MatchedMethod>,
    val overlayUpdateMethods: List<MatchedMethod>,
    val trackClassDef: ClassDef,
    val trackStateMethods: List<MatchedMethod>
)

internal object CaptionFingerprintMatcher {
    private const val TIMELINE_ERROR_STRING = "subtitles are not given in non-decreasing start time order"
    private const val TRACK_AUTO_TRANSLATE_STRING = "AUTO_TRANSLATE_CAPTIONS_OPTION"
    private const val TRACK_MENU_ITEM_STRING = "menu_item_captions"

    private const val MAX_RENDER_TEXT_MATCHES = 12
    private const val MAX_OVERLAY_UPDATE_MATCHES = 12
    private const val MAX_TRACK_STATE_MATCHES = 8

    fun resolveAll(): CaptionFingerprintMatches {
        val (addLineAnchor, timelineBuild) = findCaptionTimelineBuildMethod()
        val renderTextMethods = findCaptionRenderTextMethods()
        val overlayUpdateMethods = findCaptionOverlayUpdateMethods()
        val trackClassDef = findCaptionTrackClassDef()
        val trackStateMethods = findCaptionTrackStateMethods(trackClassDef.type)

        return CaptionFingerprintMatches(
            addLineAnchor = addLineAnchor,
            timelineBuild = timelineBuild,
            renderTextMethods = renderTextMethods,
            overlayUpdateMethods = overlayUpdateMethods,
            trackClassDef = trackClassDef,
            trackStateMethods = trackStateMethods
        )
    }

    private fun findCaptionTimelineBuildMethod(): Pair<MatchedMethod, MatchedMethod> {
        val addLineMatches = mutableListOf<MatchedMethod>()
        for (classDef in classDefByStrings(TIMELINE_ERROR_STRING)) {
            if (isExcludedClass(classDef.type)) {
                continue
            }
            for (method in classDef.methods) {
                if (method.implementation == null || isConstructor(method)) {
                    continue
                }
                if (method.returnType == "V"
                    && method.parameterTypes == listOf("Ljava/lang/CharSequence;", "J", "J")
                    && methodContainsString(method, TIMELINE_ERROR_STRING)
                ) {
                    addLineMatches += MatchedMethod(classDef, method)
                }
            }
        }

        if (addLineMatches.size != 1) {
            throw PatchException(
                "Single-match assertion failed for addLineAnchor: expected 1, found ${addLineMatches.size}: " +
                    addLineMatches.joinToString { it.signature() }
            )
        }

        val addLineAnchor = addLineMatches.single()
        val timelineBuildMatches = mutableListOf<MatchedMethod>()
        for (method in addLineAnchor.classDef.methods) {
            if (method.implementation == null || isConstructor(method)) {
                continue
            }
            if (method.parameterTypes.isNotEmpty() || method.returnType == "V" || !method.returnType.startsWith("L")) {
                continue
            }
            val returnClass = classDefByOrNull(method.returnType) ?: continue
            val nonStaticListFieldCount = returnClass.fields.count { field ->
                !AccessFlags.STATIC.isSet(field.accessFlags) && field.type == "Ljava/util/List;"
            }
            if (nonStaticListFieldCount >= 3) {
                timelineBuildMatches += MatchedMethod(addLineAnchor.classDef, method)
            }
        }

        if (timelineBuildMatches.size != 1) {
            throw PatchException(
                "Single-match assertion failed for findCaptionTimelineBuildMethod: expected 1, found ${timelineBuildMatches.size}: " +
                    timelineBuildMatches.joinToString { it.signature() }
            )
        }

        return addLineAnchor to timelineBuildMatches.single()
    }

    private fun findCaptionRenderTextMethods(): List<MatchedMethod> {
        val matches = mutableListOf<MatchedMethod>()
        classDefForEach { classDef ->
            if (isExcludedClass(classDef.type)) {
                return@classDefForEach
            }
            if (!isSubclassOfView(classDef.type)) {
                return@classDefForEach
            }
            if (!hasNonStaticFieldInHierarchy(classDef, ::isAssignableToEditable)) {
                return@classDefForEach
            }
            for (method in classDef.methods) {
                val impl = method.implementation ?: continue
                if (isConstructor(method) || AccessFlags.STATIC.isSet(method.accessFlags)) {
                    continue
                }
                if (method.returnType == "V"
                    && method.parameterTypes == listOf("Ljava/lang/CharSequence;")
                    && impl.instructions.count() >= 2
                ) {
                    matches += MatchedMethod(classDef, method)
                }
            }
        }

        if (matches.isEmpty() || matches.size > MAX_RENDER_TEXT_MATCHES) {
            throw PatchException(
                "Multi-match bound assertion failed for findCaptionRenderTextMethods: expected 1..$MAX_RENDER_TEXT_MATCHES, found ${matches.size}: " +
                    matches.joinToString { it.signature() }
            )
        }
        return matches.sortedBy { it.signature() }
    }

    private fun findCaptionOverlayUpdateMethods(): List<MatchedMethod> {
        val matches = mutableListOf<MatchedMethod>()
        classDefForEach { classDef ->
            if (isExcludedClass(classDef.type)) {
                return@classDefForEach
            }
            if (!isSubclassOfView(classDef.type)) {
                return@classDefForEach
            }
            if (!hasNonStaticFieldInHierarchy(classDef, ::isAssignableToSparseArray)) {
                return@classDefForEach
            }
            for (method in classDef.methods) {
                val impl = method.implementation ?: continue
                if (isConstructor(method) || AccessFlags.STATIC.isSet(method.accessFlags)) {
                    continue
                }
                if (method.returnType == "V"
                    && method.parameterTypes == listOf("Ljava/util/List;")
                    && impl.instructions.count() >= 2
                ) {
                    matches += MatchedMethod(classDef, method)
                }
            }
        }

        if (matches.isEmpty() || matches.size > MAX_OVERLAY_UPDATE_MATCHES) {
            throw PatchException(
                "Multi-match bound assertion failed for findCaptionOverlayUpdateMethods: expected 1..$MAX_OVERLAY_UPDATE_MATCHES, found ${matches.size}: " +
                    matches.joinToString { it.signature() }
            )
        }
        return matches.sortedBy { it.signature() }
    }

    private fun findCaptionTrackClassDef(): ClassDef {
        val matchedClasses = linkedMapOf<String, ClassDef>()
        for (classDef in classDefByStrings(TRACK_AUTO_TRANSLATE_STRING)) {
            if (isExcludedClass(classDef.type)) {
                continue
            }
            val hasAnchorMethod = classDef.methods.any { method ->
                method.implementation != null
                    && !isConstructor(method)
                    && method.returnType == "Z"
                    && method.parameterTypes.isEmpty()
                    && methodContainsString(method, TRACK_AUTO_TRANSLATE_STRING)
            }
            if (hasAnchorMethod) {
                matchedClasses[classDef.type] = classDef
            }
        }

        if (matchedClasses.size != 1) {
            throw PatchException(
                "Single-match assertion failed for findCaptionTrackClassName: expected 1, found ${matchedClasses.size}: " +
                    matchedClasses.keys.joinToString()
            )
        }
        return matchedClasses.values.single()
    }

    private fun findCaptionTrackStateMethods(trackClassType: String): List<MatchedMethod> {
        val matches = mutableListOf<MatchedMethod>()
        for (classDef in classDefByStrings(TRACK_MENU_ITEM_STRING)) {
            if (isExcludedClass(classDef.type)) {
                continue
            }
            for (method in classDef.methods) {
                val impl = method.implementation ?: continue
                if (isConstructor(method)) {
                    continue
                }
                if (method.returnType == "V"
                    && method.parameterTypes == listOf(trackClassType)
                    && methodContainsString(method, TRACK_MENU_ITEM_STRING)
                    && impl.instructions.count() >= 2
                ) {
                    matches += MatchedMethod(classDef, method)
                }
            }
        }

        if (matches.isEmpty() || matches.size > MAX_TRACK_STATE_MATCHES) {
            throw PatchException(
                "Multi-match bound assertion failed for findCaptionTrackStateMethods: expected 1..$MAX_TRACK_STATE_MATCHES, found ${matches.size}: " +
                    matches.joinToString { it.signature() }
            )
        }
        return matches.sortedBy { it.signature() }
    }

    private fun methodContainsString(method: Method, target: String): Boolean {
        val impl = method.implementation ?: return false
        for (instruction in impl.instructions) {
            if (instruction.opcode == Opcode.CONST_STRING || instruction.opcode == Opcode.CONST_STRING_JUMBO) {
                val ref = (instruction as? ReferenceInstruction)?.reference as? StringReference
                if (ref?.string == target) {
                    return true
                }
            }
        }
        return false
    }

    private fun isConstructor(method: Method): Boolean {
        return method.name == "<init>" || method.name == "<clinit>"
    }

    private fun isExcludedClass(classType: String): Boolean {
        return classType.startsWith("Landroid/")
            || classType.startsWith("Landroidx/")
            || classType.startsWith("Lcom/google/android/material/")
            || classType.startsWith("Licu/nullptr/polyglot/")
            || classType.startsWith("Lapp/morphe/")
    }

    private fun isSubclassOfView(classType: String): Boolean {
        var current: String? = classType
        var depth = 0
        while (current != null && depth < 24) {
            if (isKnownAndroidViewType(current)) {
                return true
            }
            val classDef = classDefByOrNull(current) ?: return false
            current = classDef.superclass
            depth++
        }
        return false
    }

    private fun isKnownAndroidViewType(type: String): Boolean {
        if (type == "Landroid/view/View;" || type == "Landroid/view/ViewGroup;") {
            return true
        }
        if (type == "Landroid/view/SurfaceView;" || type == "Landroid/view/TextureView;") {
            return true
        }
        if (type.startsWith("Landroid/widget/")) {
            return true
        }
        if (type == "Landroid/webkit/WebView;") {
            return true
        }
        return false
    }

    private fun hasNonStaticFieldInHierarchy(startClass: ClassDef, typePredicate: (String) -> Boolean): Boolean {
        var current: ClassDef? = startClass
        var depth = 0
        while (current != null && depth < 16) {
            val found = current.fields.any { field ->
                !AccessFlags.STATIC.isSet(field.accessFlags) && typePredicate(field.type)
            }
            if (found) {
                return true
            }
            val superType = current.superclass ?: return false
            current = classDefByOrNull(superType)
            depth++
        }
        return false
    }

    private fun isAssignableToEditable(type: String): Boolean {
        if (type == "Landroid/text/Editable;" || type == "Landroid/text/SpannableStringBuilder;") {
            return true
        }
        var current: String? = type
        var depth = 0
        while (current != null && depth < 16) {
            if (current == "Landroid/text/Editable;" || current == "Landroid/text/SpannableStringBuilder;") {
                return true
            }
            val classDef = classDefByOrNull(current) ?: return false
            if (classDef.interfaces.any { it == "Landroid/text/Editable;" }) {
                return true
            }
            current = classDef.superclass
            depth++
        }
        return false
    }

    private fun isAssignableToSparseArray(type: String): Boolean {
        if (type == "Landroid/util/SparseArray;") {
            return true
        }
        var current: String? = type
        var depth = 0
        while (current != null && depth < 16) {
            if (current == "Landroid/util/SparseArray;") {
                return true
            }
            val classDef = classDefByOrNull(current) ?: return false
            current = classDef.superclass
            depth++
        }
        return false
    }
}
