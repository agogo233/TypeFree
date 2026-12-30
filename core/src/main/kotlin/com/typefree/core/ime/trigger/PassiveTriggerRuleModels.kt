package com.typefree.core.ime.trigger

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.typefree.core.spi.SystemClockProvider
import java.util.Locale
import java.util.UUID
import kotlin.math.max

enum class PassiveTriggerRuleKind {
    EMAIL_DOMAIN,
    URL_DOMAIN,
    PHRASE_CONTINUATION
}

enum class BuiltInTriggerGroupId {
    EMAIL_SUFFIX,
    URL_AND_TLD;

    companion object {
        fun fromWireOrNull(raw: String?): BuiltInTriggerGroupId? {
            val clean = raw?.trim()?.uppercase(Locale.ROOT).orEmpty()
            if (clean.isEmpty()) return null
            return entries.firstOrNull { it.name == clean }
        }
    }
}

data class UserPassiveTriggerRule(
    val id: String = UUID.randomUUID().toString(),
    val triggerPrefix: String,
    val completions: List<String>,
    val enabled: Boolean = true,
    val updatedAtMs: Long = 0L,
    val deleted: Boolean = false
) {
    fun normalizedMergeKey(): String {
        val cleanId = id.trim()
        return cleanId.ifEmpty { "prefix:${triggerPrefix.trim()}" }
    }

    fun sanitized(): UserPassiveTriggerRule {
        val cleanId = id.trim().ifEmpty { UUID.randomUUID().toString() }
        val cleanPrefix = triggerPrefix.trim().take(48)
        val cleanCompletions = completions
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { it.take(240) }
            .distinct()
            .take(12)
        return UserPassiveTriggerRule(
            id = cleanId,
            triggerPrefix = cleanPrefix,
            completions = cleanCompletions,
            enabled = enabled,
            updatedAtMs = updatedAtMs.coerceAtLeast(0L),
            deleted = deleted
        )
    }
}

data class PassiveTriggerConfig(
    val enabled: Boolean = true,
    val enabledBuiltInGroups: Set<BuiltInTriggerGroupId> = BuiltInTriggerGroupId.entries.toSet(),
    val customEmailDomains: List<String> = emptyList(),
    val userRules: List<UserPassiveTriggerRule> = emptyList(),
    val disabledEmailDomains: Set<String> = emptySet(),
    val updatedAtMs: Long = 0L
) {
    val activeUserRules: List<UserPassiveTriggerRule>
        get() = userRules.filter { !it.deleted && it.triggerPrefix.isNotEmpty() && it.completions.isNotEmpty() }

    fun sanitized(): PassiveTriggerConfig {
        val cleanDisabled = disabledEmailDomains
            .mapNotNull { PassiveTriggerConfigCodec.normalizeEmailDomain(it) }
            .toCollection(LinkedHashSet())
        val cleanCustomDomains = customEmailDomains
            .mapNotNull { PassiveTriggerConfigCodec.normalizeEmailDomain(it) }
            .filter { it !in cleanDisabled }
            .distinct()
            .take(64)
        val dedupRules = LinkedHashMap<String, UserPassiveTriggerRule>()
        for (raw in userRules) {
            val clean = raw.sanitized()
            if (!clean.deleted && (clean.triggerPrefix.isEmpty() || clean.completions.isEmpty())) {
                continue
            }
            val key = clean.normalizedMergeKey()
            val prev = dedupRules[key]
            if (prev == null || clean.updatedAtMs >= prev.updatedAtMs) {
                dedupRules[key] = clean
            }
        }
        return PassiveTriggerConfig(
            enabled = enabled,
            enabledBuiltInGroups = enabledBuiltInGroups.toCollection(LinkedHashSet()),
            customEmailDomains = cleanCustomDomains,
            userRules = dedupRules.values.toList(),
            disabledEmailDomains = cleanDisabled,
            updatedAtMs = updatedAtMs.coerceAtLeast(0L)
        )
    }
}

data class PassiveTriggerCandidate(
    val displayText: String,
    val commitText: String,
    val commentBadge: String = "",
    val replacePrefixLength: Int = 0,
    val ruleKind: PassiveTriggerRuleKind = PassiveTriggerRuleKind.PHRASE_CONTINUATION
)

data class PassiveTriggerMatchResult(
    val ruleKind: PassiveTriggerRuleKind,
    val filterPrefix: String,
    val replacePrefixLength: Int,
    val candidates: List<PassiveTriggerCandidate>
)

object PassiveTriggerConfigCodec {
    const val SHARED_PREF_KEY: String = "passive_triggers_v1"
    const val SCHEMA_V1: String = "typefree.passive_triggers.v1"
    private const val MAX_TOMBSTONES: Int = 128

    val DEFAULT_EMAIL_DOMAINS: List<String> = listOf(
        "gmail.com",
        "qq.com",
        "163.com",
        "outlook.com",
        "icloud.com",
        "foxmail.com",
        "126.com",
        "139.com",
        "hotmail.com",
        "sina.com"
    )

    private val EMAIL_DOMAIN_VALID_REGEX = Regex("""^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$""")

    private val gson: Gson = GsonBuilder().disableHtmlEscaping().create()

    fun normalizeEmailDomain(raw: String?): String? {
        val clean = raw?.trim()
            ?.removePrefix("@")
            ?.trim()
            ?.lowercase(Locale.ROOT)
            .orEmpty()
        if (clean.length !in 3..96) return null
        if (!EMAIL_DOMAIN_VALID_REGEX.matches(clean)) return null
        return clean
    }

    /**
     * Parses the right-hand completion input field into an ordered candidate list.
     * - Multi-line text splits strictly by line breaks so individual lines can preserve commas.
     * - Single-line text splits by ASCII/full-width commas or pipe separators (`|`, `｜`).
     */
    fun parseCompletionsInput(rawInput: String?): List<String> {
        val raw = rawInput?.replace("\r\n", "\n")?.replace('\r', '\n').orEmpty()
        if (raw.isBlank()) return emptyList()
        val parts = if (raw.contains('\n')) {
            raw.split('\n')
        } else {
            raw.split(',', '，', '|', '｜')
        }
        return parts
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(12)
    }

    fun formatCompletionsForSingleLine(completions: List<String>): String {
        return completions.joinToString("，")
    }

    fun effectiveConfiguredEmailDomains(config: PassiveTriggerConfig): List<String> {
        val clean = config.sanitized()
        val out = LinkedHashSet<String>()
        for (custom in clean.customEmailDomains) {
            if (custom !in clean.disabledEmailDomains) {
                out.add(custom)
            }
        }
        for (builtIn in DEFAULT_EMAIL_DOMAINS) {
            if (builtIn !in clean.disabledEmailDomains) {
                out.add(builtIn)
            }
        }
        return out.toList()
    }

    fun encodeJson(config: PassiveTriggerConfig): String {
        val clean = config.sanitized()
        val root = JsonObject().apply {
            addProperty("schema", SCHEMA_V1)
            addProperty("enabled", clean.enabled)
            add("enabledBuiltInGroups", JsonArray().apply {
                clean.enabledBuiltInGroups.forEach { add(it.name) }
            })
            add("customEmailDomains", JsonArray().apply {
                clean.customEmailDomains.forEach { add(it) }
            })
            add("disabledEmailDomains", JsonArray().apply {
                clean.disabledEmailDomains.forEach { add(it) }
            })
            add("userRules", JsonArray().apply {
                clean.userRules.forEach { rule ->
                    add(JsonObject().apply {
                        addProperty("id", rule.id)
                        addProperty("triggerPrefix", rule.triggerPrefix)
                        add("completions", JsonArray().apply {
                            rule.completions.forEach { add(it) }
                        })
                        addProperty("enabled", rule.enabled)
                        addProperty("updatedAtMs", rule.updatedAtMs)
                        addProperty("deleted", rule.deleted)
                    })
                }
            })
            addProperty("updatedAtMs", clean.updatedAtMs)
        }
        return gson.toJson(root)
    }

    fun decodeJson(rawJson: String?): PassiveTriggerConfig {
        val text = rawJson?.trim().orEmpty()
        if (text.isEmpty() || text == "null" || text == "{}") {
            return PassiveTriggerConfig()
        }
        return runCatching {
            val root = JsonParser.parseString(text)?.takeIf { it.isJsonObject }?.asJsonObject
                ?: return@runCatching PassiveTriggerConfig()

            // Support canonical JSON keys + self-healing recovery of pre-ProGuard R8 short field keys (a..f)
            val enabledVal = root.optBool("enabled") ?: root.optBool("a")
            val rawGroupsArr = root.optArray("enabledBuiltInGroups") ?: root.optArray("b")
            val rawCustomDomainsArr = root.optArray("customEmailDomains") ?: root.optArray("c")
            val rawDisabledDomainsArr = root.optArray("disabledEmailDomains") ?: root.optArray("d")
            val rawRulesArr = root.optArray("userRules") ?: root.optArray("e")
            val updatedAtVal = root.optLong("updatedAtMs") ?: root.optLong("f") ?: 0L

            val groups = if (rawGroupsArr == null) {
                BuiltInTriggerGroupId.entries.toSet()
            } else {
                rawGroupsArr.toStringList()
                    .mapNotNull { BuiltInTriggerGroupId.fromWireOrNull(it) }
                    .toCollection(LinkedHashSet())
            }

            val rules = ArrayList<UserPassiveTriggerRule>()
            if (rawRulesArr != null) {
                for (el in rawRulesArr) {
                    val obj = el?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                    val id = (obj.optString("id") ?: obj.optString("a"))?.trim().orEmpty()
                    val prefix = (obj.optString("triggerPrefix") ?: obj.optString("b"))?.trim().orEmpty()
                    val completionsArr = obj.optArray("completions") ?: obj.optArray("c")
                    val completions = completionsArr?.toStringList().orEmpty()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    val ruleEnabled = (obj.optBool("enabled") ?: obj.optBool("d")) != false
                    val ruleUpdatedAt = ((obj.optLong("updatedAtMs") ?: obj.optLong("e")) ?: 0L).coerceAtLeast(0L)
                    val deleted = (obj.optBool("deleted") ?: obj.optBool("f")) == true
                    if (!deleted && (prefix.isEmpty() || completions.isEmpty())) {
                        continue
                    }
                    rules.add(
                        UserPassiveTriggerRule(
                            id = id.ifEmpty { UUID.randomUUID().toString() },
                            triggerPrefix = prefix,
                            completions = completions,
                            enabled = ruleEnabled,
                            updatedAtMs = ruleUpdatedAt,
                            deleted = deleted
                        )
                    )
                }
            }

            PassiveTriggerConfig(
                enabled = enabledVal != false,
                enabledBuiltInGroups = groups,
                customEmailDomains = rawCustomDomainsArr?.toStringList().orEmpty().mapNotNull { normalizeEmailDomain(it) },
                userRules = rules,
                disabledEmailDomains = rawDisabledDomainsArr?.toStringList().orEmpty().mapNotNull { normalizeEmailDomain(it) }.toSet(),
                updatedAtMs = updatedAtVal.coerceAtLeast(0L)
            ).sanitized()
        }.getOrElse {
            PassiveTriggerConfig()
        }
    }

    private fun JsonObject.optElement(key: String): JsonElement? =
        get(key)?.takeIf { !it.isJsonNull }

    private fun JsonObject.optString(key: String): String? =
        optElement(key)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asString }.getOrNull() }

    private fun JsonObject.optBool(key: String): Boolean? =
        optElement(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }
            ?.let { runCatching { it.asBoolean }.getOrNull() }

    private fun JsonObject.optLong(key: String): Long? =
        optElement(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }
            ?.let { runCatching { it.asLong }.getOrNull() }

    private fun JsonObject.optArray(key: String): JsonArray? =
        optElement(key)?.takeIf { it.isJsonArray }?.asJsonArray

    private fun JsonArray.toStringList(): List<String> {
        val out = ArrayList<String>(size())
        for (el in this) {
            if (el != null && !el.isJsonNull && el.isJsonPrimitive) {
                runCatching { el.asString }.getOrNull()?.let { out.add(it) }
            }
        }
        return out
    }

    /**
     * Item-granular idempotent merger across heterogeneous devices:
     * - Top-level switches (`enabled`, `enabledBuiltInGroups`, `disabledEmailDomains`) follow LWW by `updatedAtMs`.
     * - `customEmailDomains` merges via order-preserving union minus active `disabledEmailDomains`.
     * - `userRules` merges per item by `id` + `updatedAtMs`, honoring `deleted` tombstones.
     */
    fun mergeConfigs(
        remote: PassiveTriggerConfig,
        local: PassiveTriggerConfig,
        localNewerOrEqual: Boolean = true,
        nowEpochMs: Long = SystemClockProvider.nowMs()
    ): PassiveTriggerConfig {
        val cleanRemote = remote.sanitized()
        val cleanLocal = local.sanitized()
        val preferLocalScalar = when {
            cleanLocal.updatedAtMs != cleanRemote.updatedAtMs -> cleanLocal.updatedAtMs > cleanRemote.updatedAtMs
            else -> localNewerOrEqual
        }
        val primary = if (preferLocalScalar) cleanLocal else cleanRemote
        val secondary = if (preferLocalScalar) cleanRemote else cleanLocal

        val mergedCustomDomains = LinkedHashSet<String>().apply {
            addAll(primary.customEmailDomains)
            addAll(secondary.customEmailDomains)
            removeAll(primary.disabledEmailDomains)
        }.toList()

        val mergedRulesMap = LinkedHashMap<String, UserPassiveTriggerRule>()
        val orderedInputs = if (preferLocalScalar) {
            cleanRemote.userRules + cleanLocal.userRules
        } else {
            cleanLocal.userRules + cleanRemote.userRules
        }
        for (item in orderedInputs) {
            val key = item.normalizedMergeKey()
            val existing = mergedRulesMap[key]
            if (existing == null) {
                mergedRulesMap[key] = item
            } else {
                val pickIncoming = when {
                    item.updatedAtMs != existing.updatedAtMs -> item.updatedAtMs > existing.updatedAtMs
                    else -> preferLocalScalar
                }
                if (pickIncoming) {
                    mergedRulesMap[key] = item
                }
            }
        }

        val activeRules = mergedRulesMap.values.filter { !it.deleted }
        val tombstones = mergedRulesMap.values
            .filter { it.deleted }
            .sortedByDescending { it.updatedAtMs }
            .take(MAX_TOMBSTONES)

        val maxRuleTs = mergedRulesMap.values.maxOfOrNull { it.updatedAtMs } ?: 0L
        val mergedTs = max(max(cleanLocal.updatedAtMs, cleanRemote.updatedAtMs), maxRuleTs)
            .let { if (it > 0L) it else nowEpochMs.coerceAtLeast(0L) }

        return PassiveTriggerConfig(
            enabled = primary.enabled,
            enabledBuiltInGroups = primary.enabledBuiltInGroups,
            customEmailDomains = mergedCustomDomains,
            userRules = activeRules + tombstones,
            disabledEmailDomains = primary.disabledEmailDomains,
            updatedAtMs = mergedTs
        ).sanitized()
    }
}
