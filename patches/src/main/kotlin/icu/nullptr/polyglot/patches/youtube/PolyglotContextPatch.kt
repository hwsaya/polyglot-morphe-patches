package icu.nullptr.polyglot.patches.youtube

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import com.android.tools.smali.dexlib2.iface.ClassDef
import java.util.logging.Logger

private const val RUNTIME_CLASS = "Licu/nullptr/polyglot/extension/PolyglotRuntime;"

internal val polyglotContextPatch = patch {
    extendWith("extensions/polyglot.mpe")

    execute {
        val logger = Logger.getLogger("PolyglotContextPatch")
        val targetClassNames = linkedSetOf<String>()

        resourceXml("AndroidManifest.xml").use { manifest ->
            val packageName = manifest.root.attribute("package") ?: "com.google.android.youtube"
            val application = manifest.elements("application").firstOrNull()
                ?: throw PatchException("AndroidManifest.xml has no <application> element")

            for (activity in application.children("activity")) {
                val rawName = activity.attribute("android:name") ?: continue
                val hasLauncher = activity.children("intent-filter").any { filter ->
                    val hasMain = filter.children("action").any {
                        it.attribute("android:name") == "android.intent.action.MAIN"
                    }
                    val hasLauncherCat = filter.children("category").any {
                        it.attribute("android:name") == "android.intent.category.LAUNCHER"
                    }
                    hasMain && hasLauncherCat
                }
                if (hasLauncher || rawName.endsWith("WatchWhileActivity") || rawName.endsWith("Shell_HomeActivity")) {
                    targetClassNames += resolveFullClassName(packageName, rawName)
                }
            }

            for (alias in application.children("activity-alias")) {
                val targetActivity = alias.attribute("android:targetActivity") ?: continue
                val hasLauncher = alias.children("intent-filter").any { filter ->
                    val hasMain = filter.children("action").any {
                        it.attribute("android:name") == "android.intent.action.MAIN"
                    }
                    val hasLauncherCat = filter.children("category").any {
                        it.attribute("android:name") == "android.intent.category.LAUNCHER"
                    }
                    hasMain && hasLauncherCat
                }
                if (hasLauncher) {
                    targetClassNames += resolveFullClassName(packageName, targetActivity)
                }
            }
        }

        if (targetClassNames.isEmpty()) {
            throw PatchException("Could not resolve any launcher or main Activity from AndroidManifest.xml")
        }

        val hookedOnCreateClasses = linkedSetOf<String>()
        for (className in targetClassNames) {
            val descriptor = toSmaliDescriptor(className)
            val ownerWithOnCreate = findOnCreateOwnerInHierarchy(descriptor) ?: continue
            if (!hookedOnCreateClasses.add(ownerWithOnCreate.type)) {
                continue
            }
            val mutableClass = mutableClassDefBy(ownerWithOnCreate)
            val onCreate = mutableClass.methods.firstOrNull { method ->
                method.name == "onCreate"
                    && method.returnType == "V"
                    && method.parameterTypes == listOf("Landroid/os/Bundle;")
                    && method.implementation != null
            } ?: continue

            onCreate.addInstructions(
                0,
                "invoke-static { p0 }, $RUNTIME_CLASS->init(Landroid/content/Context;)V"
            )
            logger.info("[PolyglotYT] Hooked Context init on ${ownerWithOnCreate.type}->onCreate(Landroid/os/Bundle;)V (resolved from $className)")
        }

        if (hookedOnCreateClasses.isEmpty()) {
            throw PatchException(
                "Resolved manifest Activities $targetClassNames, but none had a hookable onCreate(Bundle) implementation"
            )
        }
    }
}

private fun resolveFullClassName(packageName: String, rawName: String): String {
    return when {
        rawName.startsWith(".") -> packageName + rawName
        !rawName.contains(".") -> "$packageName.$rawName"
        else -> rawName
    }
}

private fun toSmaliDescriptor(className: String): String {
    return "L" + className.replace('.', '/') + ";"
}

private fun findOnCreateOwnerInHierarchy(startDescriptor: String): ClassDef? {
    var currentType: String? = startDescriptor
    var depth = 0
    while (currentType != null && depth < 16) {
        val classDef = classDefByOrNull(currentType) ?: return null
        val hasOnCreate = classDef.methods.any { method ->
            method.name == "onCreate"
                && method.returnType == "V"
                && method.parameterTypes == listOf("Landroid/os/Bundle;")
                && method.implementation != null
        }
        if (hasOnCreate) {
            return classDef
        }
        currentType = classDef.superclass
        depth++
    }
    return null
}
