package icu.nullptr.polyglot.captions

import android.text.Editable
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

internal object ReflectionFieldCache {
    private val editableFieldClassCache = ConcurrentHashMap<Class<*>, Boolean>()
    private val instanceFieldsCache = ConcurrentHashMap<Class<*>, List<Field>>()

    fun hasEditableInstanceField(clazz: Class<*>): Boolean {
        editableFieldClassCache[clazz]?.let { return it }
        val found = getInstanceFields(clazz).any { field ->
            Editable::class.java.isAssignableFrom(field.type)
        }
        editableFieldClassCache[clazz] = found
        return found
    }

    fun getInstanceFields(clazz: Class<*>): List<Field> {
        instanceFieldsCache[clazz]?.let { return it }
        val collected = ArrayList<Field>()
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            val declared = runCatching { current.declaredFields }.getOrNull()
            if (declared != null) {
                for (field in declared) {
                    if (Modifier.isStatic(field.modifiers)) continue
                    runCatching { field.isAccessible = true }
                    collected.add(field)
                }
            }
            current = current.superclass
        }
        val immutable = Collections.unmodifiableList(collected)
        instanceFieldsCache[clazz] = immutable
        return immutable
    }

    fun instanceFieldValues(instance: Any): List<Any?> {
        val fields = getInstanceFields(instance.javaClass)
        val values = ArrayList<Any?>(fields.size)
        for (field in fields) {
            val value = runCatching { field.get(instance) }.getOrNull()
            values.add(value)
        }
        return values
    }

    fun instanceStringValues(instance: Any): List<String> {
        val fields = getInstanceFields(instance.javaClass)
        val values = ArrayList<String>()
        for (field in fields) {
            if (field.type != String::class.java) continue
            val value = runCatching { field.get(instance) as? String }.getOrNull()?.trim()
            if (!value.isNullOrEmpty()) {
                values.add(value)
            }
        }
        return values
    }
}
