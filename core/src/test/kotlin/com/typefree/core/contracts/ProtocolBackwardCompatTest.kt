package com.typefree.core.contracts

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.typefree.core.offline.LocalModelDescriptor
import com.typefree.core.offline.LocalModelRecord
import com.typefree.core.offline.LocalModelRegistrySnapshot
import com.typefree.core.offline.OfflineModelConfigData
import com.typefree.core.offline.PendingOfflineRestore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.IdentityHashMap
import kotlin.reflect.KClass
import kotlin.reflect.full.memberProperties
import kotlin.reflect.jvm.isAccessible

/**
 * WP-E2: Reflection-backed Gson + Kotlin non-null backward compatibility gate for `:core-oss`.
 *
 * Ensures legacy minimal JSON (`"{}"`) deserialized via production Gson never yields `null`
 * in any Kotlin non-null property (`!prop.returnType.isMarkedNullable`) due to Gson falling
 * back to `sun.misc.Unsafe.allocateInstance`.
 */
class ProtocolBackwardCompatTest {

    private val productionGson: Gson = GsonBuilder().disableHtmlEscaping().create()

    private data class DeliberatelyBrokenUnsafeModel(
        val requiredTitle: String,
        val defaultTags: List<String> = emptyList()
    )

    @Test
    fun `scanner self check catches Gson Unsafe null violation on broken model without zero arg ctor`() {
        val broken = productionGson.fromJson("{}", DeliberatelyBrokenUnsafeModel::class.java)
        val violations = scanNonNullViolations(broken, "DeliberatelyBrokenUnsafeModel")
        assertTrue(
            "Expected reflection scanner to detect non-null fields left null by Gson Unsafe, got: $violations",
            violations.any { it.contains("requiredTitle") } && violations.any { it.contains("defaultTags") }
        )
    }

    @Test
    fun `all core-oss offline protocol models deserialize empty json without null non-null fields`() {
        val classes: List<KClass<*>> = listOf(
            LocalModelDescriptor::class,
            LocalModelRecord::class,
            LocalModelRegistrySnapshot::class,
            OfflineModelConfigData::class,
            PendingOfflineRestore::class
        )

        val allViolations = mutableListOf<String>()
        for (kClass in classes) {
            val instance = productionGson.fromJson("{}", kClass.java)
            if (instance == null) {
                allViolations += "${kClass.simpleName}: fromJson(\"{}\") returned null"
                continue
            }
            allViolations += scanNonNullViolations(instance, kClass.simpleName ?: kClass.java.name)
        }

        // Also validate nested map record deserialization inside LocalModelRegistrySnapshot
        val nestedSnapshot = productionGson.fromJson(
            """{"records":{"legacy_model":{}}}""",
            LocalModelRegistrySnapshot::class.java
        )
        allViolations += scanNonNullViolations(nestedSnapshot, "LocalModelRegistrySnapshot(nested)")

        assertTrue(
            "Found Gson Unsafe non-null violations in :core-oss models:\n${allViolations.joinToString("\n")}",
            allViolations.isEmpty()
        )

        // Verify non-zero Kotlin defaults survive empty JSON deserialization (proves zero-arg ctor used, not Unsafe)
        val record = productionGson.fromJson("{}", LocalModelRecord::class.java)
        assertEquals(1, record.installedVersion)
        assertEquals(1, record.promptTemplateVersion)
        val desc = productionGson.fromJson("{}", LocalModelDescriptor::class.java)
        assertEquals(1, desc.promptTemplateVersion)
        assertEquals(1, desc.minEngineVersion)
    }

    companion object {
        fun scanNonNullViolations(root: Any?, rootPath: String): List<String> {
            val violations = mutableListOf<String>()
            val visited = IdentityHashMap<Any, Boolean>()

            fun visit(value: Any?, path: String) {
                if (value == null) return
                if (value is Enum<*> || value is String || value is Number || value is Boolean || value is Char) {
                    return
                }
                if (visited.containsKey(value)) return
                visited[value] = true

                val kClass = value::class
                val qName = kClass.qualifiedName ?: return
                if (!qName.startsWith("com.typefree.")) return

                for (prop in kClass.memberProperties) {
                    prop.isAccessible = true
                    val fieldPath = "$path.${prop.name}"
                    val propResult = runCatching { prop.getter.call(value) }
                    if (propResult.isFailure) {
                        violations += "$fieldPath: getter threw ${propResult.exceptionOrNull()}"
                        continue
                    }
                    val propVal = propResult.getOrNull()
                    if (!prop.returnType.isMarkedNullable && propVal == null) {
                        violations += "$fieldPath: non-null Kotlin property (${prop.returnType}) deserialized as null"
                        continue
                    }
                    if (propVal == null) continue

                    when (propVal) {
                        is Collection<*> -> {
                            val elemType = prop.returnType.arguments.firstOrNull()?.type
                            val elemNonNull = elemType != null && !elemType.isMarkedNullable
                            propVal.forEachIndexed { idx, elem ->
                                if (elemNonNull && elem == null) {
                                    violations += "$fieldPath[$idx]: non-null collection element is null"
                                } else {
                                    visit(elem, "$fieldPath[$idx]")
                                }
                            }
                        }
                        is Map<*, *> -> {
                            val keyType = prop.returnType.arguments.getOrNull(0)?.type
                            val valType = prop.returnType.arguments.getOrNull(1)?.type
                            val keyNonNull = keyType != null && !keyType.isMarkedNullable
                            val valNonNull = valType != null && !valType.isMarkedNullable
                            for ((k, v) in propVal) {
                                if (keyNonNull && k == null) {
                                    violations += "$fieldPath.<key>: non-null map key is null"
                                } else {
                                    visit(k, "$fieldPath.key($k)")
                                }
                                if (valNonNull && v == null) {
                                    violations += "$fieldPath[$k]: non-null map value is null"
                                } else {
                                    visit(v, "$fieldPath[$k]")
                                }
                            }
                        }
                        else -> visit(propVal, fieldPath)
                    }
                }
            }

            visit(root, rootPath)
            return violations
        }
    }
}
