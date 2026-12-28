package com.typefree.core.ime.trigger

import com.typefree.core.context.PersonalContextBus
import com.typefree.core.context.PersonalSlotCategory
import com.typefree.core.context.PersonalSlotSession
import com.typefree.core.context.RawPersonalSnippetInput
import com.typefree.core.context.SlotAffinityDomain
import com.typefree.core.spi.SystemClockProvider
import java.util.Locale

/**
 * Pure-JVM, zero-blocking passive post-commit trigger completion evaluator.
 *
 * Evaluates up to the last [MAX_CONTEXT_CHARS] characters on the active line before the cursor
 * after characters have already been committed to the host editor, supporting live ASCII/prefix
 * narrowing without intercepting Space, Enter, or number keys `1..9`.
 */
object PassiveTriggerCompleter {

    const val MAX_CONTEXT_CHARS: Int = 96
    const val MAX_CANDIDATES: Int = 12
    private const val MAX_PHRASE_FILTER_CHARS: Int = 16

    private val DEFAULT_URL_SITES: List<String> = listOf(
        "github.com",
        "google.com",
        "bilibili.com",
        "baidu.com",
        "zhihu.com",
        "qq.com",
        "163.com",
        "gitee.com",
        "taobao.com",
        "jd.com"
    )

    private val DEFAULT_TLD_SUFFIXES: List<String> = listOf(
        "com",
        "cn",
        "org",
        "net",
        "io",
        "dev",
        "ai",
        "cc"
    )

    private val SECOND_LEVEL_CC_PARENTS: Set<String> = setOf(
        "com",
        "edu",
        "gov",
        "org",
        "net"
    )

    private val COUNTRY_CODE_TLDS: List<String> = listOf(
        "cn",
        "hk",
        "tw",
        "uk",
        "jp"
    )

    /**
     * Strict email trigger regex:
     * - Preceded by start-of-line, whitespace, common punctuation/brackets, or a CJK character
     *   (never bare `@` at line start/after space, never `@@`, never `a@b@c`, never `@Override`).
     * - Local-part is 1..64 chars from `[A-Za-z0-9._%+-]` and verified to contain at least one letter/digit.
     * - Optional trailing filter suffix is 0..32 chars from `[A-Za-z0-9.-]`.
     */
    private val EMAIL_TRIGGER_REGEX = Regex(
        """(?:^|[\s,:;(<"'：，；（【\[\u4e00-\u9fff])([A-Za-z0-9._%+-]{1,64})@([A-Za-z0-9.-]{0,32})$"""
    )

    private val EMAIL_EXTRACTION_REGEX = Regex(
        """[A-Za-z0-9._%+-]+@([A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)+)"""
    )

    private val EXPLICIT_URL_TRIGGER_REGEX = Regex(
        """(?i)(?:^|[\s,:;(<"'：，；（【\[\u4e00-\u9fff])(https?://|www\.)([A-Za-z0-9.-]{0,48})$"""
    )

    private val URI_FIELD_DOT_TRIGGER_REGEX = Regex(
        """(?:^|[\s,:;(<"'：，；（【\[])([A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)*)\.([A-Za-z]{0,12})$"""
    )

    fun evaluate(
        contextBeforeCursor: String,
        personalSnippets: List<RawPersonalSnippetInput> = emptyList(),
        config: PassiveTriggerConfig = PassiveTriggerConfig(),
        isUriField: Boolean = false,
        isPasswordOrSecure: Boolean = false,
        preferredDomain: SlotAffinityDomain = SlotAffinityDomain.NEUTRAL,
        nowMillis: Long = SystemClockProvider.nowMs()
    ): PassiveTriggerMatchResult? {
        // Hard privacy circuit-breaker: zero evaluation and zero personal slot inspection in secure/password editors.
        if (isPasswordOrSecure || !config.enabled) {
            return null
        }
        if (contextBeforeCursor.isEmpty()) {
            return null
        }

        val capped = if (contextBeforeCursor.length > MAX_CONTEXT_CHARS) {
            contextBeforeCursor.substring(contextBeforeCursor.length - MAX_CONTEXT_CHARS)
        } else {
            contextBeforeCursor
        }
        val lineTail = capped.substringAfterLast('\n').substringAfterLast('\r')
        if (lineTail.isEmpty()) {
            return null
        }

        // Lazy turn-local personal slot session (built at most once if needed for user's own email/URL domains).
        var cachedSlotSession: PersonalSlotSession? = null
        fun slotSession(): PersonalSlotSession {
            val existing = cachedSlotSession
            if (existing != null) return existing
            val built = if (personalSnippets.isEmpty()) {
                PersonalSlotSession.EMPTY
            } else {
                PersonalContextBus.buildSession(
                    snippets = personalSnippets,
                    incognito = false,
                    preferredDomain = preferredDomain,
                    nowMillis = nowMillis
                )
            }
            cachedSlotSession = built
            return built
        }

        // 1. User custom rules always have highest priority when enabled.
        matchUserRules(lineTail, config)?.let { return it }

        // 2. @ Email domain completion
        if (BuiltInTriggerGroupId.EMAIL_SUFFIX in config.enabledBuiltInGroups) {
            matchEmailDomain(lineTail, config, ::slotSession)?.let { return it }
        }

        // 3. URL & domain / TLD completion
        if (BuiltInTriggerGroupId.URL_AND_TLD in config.enabledBuiltInGroups) {
            matchUrlDomain(lineTail, isUriField, ::slotSession)?.let { return it }
        }

        return null
    }

    private fun matchUserRules(
        lineTail: String,
        config: PassiveTriggerConfig
    ): PassiveTriggerMatchResult? {
        val activeRules = config.userRules
            .filter { !it.deleted && it.enabled && it.triggerPrefix.isNotBlank() && it.completions.isNotEmpty() }
        if (activeRules.isEmpty()) return null

        // Match longest triggerPrefix first while preserving user-defined ordering among ties.
        val sortedRules = activeRules.sortedByDescending { it.triggerPrefix.length }
        for (rule in sortedRules) {
            val prefix = rule.triggerPrefix
            val idx = lineTail.lastIndexOf(prefix)
            if (idx < 0) continue

            // If user rule starts with '@', require an email local-part before '@' when rule itself doesn't include one
            // so bare '@...' chat mentions at line start aren't hijacked unless the user typed an email local-part.
            if (prefix.startsWith("@")) {
                val beforeAt = lineTail.substring(0, idx)
                val lastChar = beforeAt.lastOrNull()
                if (lastChar == null || (!lastChar.isLetterOrDigit() && lastChar !in "._%+-")) {
                    continue
                }
            }

            val afterPrefix = lineTail.substring(idx + prefix.length)
            if (afterPrefix.length > MAX_PHRASE_FILTER_CHARS) continue

            val kind = inferUserRuleKind(prefix)
            val badge = defaultBadgeForKind(kind)
            val matched = filterAndBuildCandidates(
                rawCompletions = rule.completions,
                filterPrefix = afterPrefix,
                ruleKind = kind,
                badge = badge
            )
            if (matched.isNotEmpty()) {
                return PassiveTriggerMatchResult(
                    ruleKind = kind,
                    filterPrefix = afterPrefix,
                    replacePrefixLength = afterPrefix.length,
                    candidates = matched
                )
            }
        }
        return null
    }

    private fun matchEmailDomain(
        lineTail: String,
        config: PassiveTriggerConfig,
        sessionProvider: () -> PersonalSlotSession
    ): PassiveTriggerMatchResult? {
        val m = EMAIL_TRIGGER_REGEX.find(lineTail) ?: return null
        val localPart = m.groupValues[1]
        val filterPrefix = m.groupValues[2]

        // Require at least one ASCII letter or digit in local-part (rejects punctuation-only ".@", "--@", etc.)
        // and reject invalid consecutive/leading/trailing dots in local-part.
        if (localPart.none { it.isLetterOrDigit() } ||
            localPart.startsWith('.') ||
            localPart.endsWith('.') ||
            localPart.contains("..")
        ) {
            return null
        }

        val orderedDomains = LinkedHashSet<String>()
        val ownDomains = HashSet<String>()

        // 1. User's own email domains from PersonalContextBus EMAIL slots (deduped first)
        val session = sessionProvider()
        if (!session.isEmpty) {
            for (desc in session.descriptors) {
                if (desc.category != PersonalSlotCategory.EMAIL) continue
                val value = session.canonicalValueBySnippetId[desc.snippetId].orEmpty()
                for (em in EMAIL_EXTRACTION_REGEX.findAll(value)) {
                    val domain = PassiveTriggerConfigCodec.normalizeEmailDomain(em.groupValues[1])
                    if (domain != null) {
                        orderedDomains.add(domain)
                        ownDomains.add(domain)
                    }
                }
            }
        }

        // 2. User-configured & built-in email domains
        for (domain in PassiveTriggerConfigCodec.effectiveConfiguredEmailDomains(config)) {
            orderedDomains.add(domain)
        }

        if (orderedDomains.isEmpty()) return null

        val candidates = ArrayList<PassiveTriggerCandidate>(MAX_CANDIDATES)
        for (domain in orderedDomains) {
            if (!matchesFilterPrefix(domain, filterPrefix)) continue
            val badge = if (domain in ownDomains) "〔常用〕" else ""
            candidates.add(
                PassiveTriggerCandidate(
                    displayText = domain,
                    commitText = domain,
                    commentBadge = badge,
                    replacePrefixLength = filterPrefix.length,
                    ruleKind = PassiveTriggerRuleKind.EMAIL_DOMAIN
                )
            )
            if (candidates.size >= MAX_CANDIDATES) break
        }

        if (candidates.isEmpty()) return null
        return PassiveTriggerMatchResult(
            ruleKind = PassiveTriggerRuleKind.EMAIL_DOMAIN,
            filterPrefix = filterPrefix,
            replacePrefixLength = filterPrefix.length,
            candidates = candidates
        )
    }

    private fun matchUrlDomain(
        lineTail: String,
        isUriField: Boolean,
        sessionProvider: () -> PersonalSlotSession
    ): PassiveTriggerMatchResult? {
        val explicitMatch = EXPLICIT_URL_TRIGGER_REGEX.find(lineTail)
        if (explicitMatch != null) {
            val schemeOrWww = explicitMatch.groupValues[1]
            val tail = explicitMatch.groupValues[2]
            val isWwwPrefix = schemeOrWww.equals("www.", ignoreCase = true)

            // Normalize `https://www.<rest>` vs `https://<rest>` vs `www.<rest>`
            val hasNestedWww = !isWwwPrefix && tail.startsWith("www.", ignoreCase = true)
            val domainBody = if (hasNestedWww) tail.substring(4) else tail
            val stripWwwFromSites = isWwwPrefix || hasNestedWww

            if (domainBody.contains("..")) return null

            val personalSites = extractPersonalUrlSites(
                session = sessionProvider(),
                stripWww = stripWwwFromSites
            )

            // Subcase A: Domain already has a non-empty label followed by '.' -> TLD completion (e.g. `https://github.` or `https://github.i`)
            val lastDotIdx = domainBody.lastIndexOf('.')
            if (lastDotIdx > 0) {
                val hostBeforeDot = domainBody.substring(0, lastDotIdx)
                val tldFilter = domainBody.substring(lastDotIdx + 1)
                if (hostBeforeDot.any { it.isLetterOrDigit() } && tldFilter.all { it.isLetter() }) {
                    val tldCandidates = buildUrlDotCandidates(
                        hostBeforeDot = hostBeforeDot,
                        tldFilter = tldFilter,
                        personalSites = personalSites
                    )
                    if (tldCandidates.isNotEmpty()) {
                        return PassiveTriggerMatchResult(
                            ruleKind = PassiveTriggerRuleKind.URL_DOMAIN,
                            filterPrefix = tldFilter,
                            replacePrefixLength = tldFilter.length,
                            candidates = tldCandidates
                        )
                    }
                }
                return null
            }

            // Subcase B: Host prefix narrowing right after `https://`, `http://`, `https://www.`, or `www.`
            if (lastDotIdx == 0) return null // Invalid leading dot like `https://.`
            val sitePool = LinkedHashSet<String>().apply {
                addAll(personalSites)
                if (!stripWwwFromSites) {
                    add("www.")
                }
                addAll(DEFAULT_URL_SITES)
            }

            val candidates = ArrayList<PassiveTriggerCandidate>(MAX_CANDIDATES)
            val personalSet = personalSites.toHashSet()
            for (site in sitePool) {
                if (!matchesFilterPrefix(site, domainBody)) continue
                candidates.add(
                    PassiveTriggerCandidate(
                        displayText = site,
                        commitText = site,
                        commentBadge = if (site in personalSet) "〔常用〕" else "",
                        replacePrefixLength = domainBody.length,
                        ruleKind = PassiveTriggerRuleKind.URL_DOMAIN
                    )
                )
                if (candidates.size >= MAX_CANDIDATES) break
            }
            if (candidates.isNotEmpty()) {
                return PassiveTriggerMatchResult(
                    ruleKind = PassiveTriggerRuleKind.URL_DOMAIN,
                    filterPrefix = domainBody,
                    replacePrefixLength = domainBody.length,
                    candidates = candidates
                )
            }
            return null
        }

        // Subcase C: Host editor explicitly marked as URI field (e.g. browser address bar) and user typed `github.`
        if (isUriField) {
            val dotMatch = URI_FIELD_DOT_TRIGGER_REGEX.find(lineTail) ?: return null
            val hostBeforeDot = dotMatch.groupValues[1]
            val tldFilter = dotMatch.groupValues[2]
            if (hostBeforeDot.none { it.isLetter() } && hostBeforeDot.length < 2) {
                return null
            }
            val personalSites = extractPersonalUrlSites(sessionProvider(), stripWww = true)
            val tldCandidates = buildUrlDotCandidates(
                hostBeforeDot = hostBeforeDot,
                tldFilter = tldFilter,
                personalSites = personalSites
            )
            if (tldCandidates.isNotEmpty()) {
                return PassiveTriggerMatchResult(
                    ruleKind = PassiveTriggerRuleKind.URL_DOMAIN,
                    filterPrefix = tldFilter,
                    replacePrefixLength = tldFilter.length,
                    candidates = tldCandidates
                )
            }
        }

        return null
    }

    private fun buildUrlDotCandidates(
        hostBeforeDot: String,
        tldFilter: String,
        personalSites: List<String>
    ): List<PassiveTriggerCandidate> {
        val candidates = ArrayList<PassiveTriggerCandidate>(MAX_CANDIDATES)
        val seen = HashSet<String>()
        val hostDotPrefix = "$hostBeforeDot."

        for (site in personalSites) {
            if (site.startsWith(hostDotPrefix, ignoreCase = true) && site.length > hostDotPrefix.length) {
                val remainder = site.substring(hostDotPrefix.length)
                if (matchesFilterPrefix(remainder, tldFilter) && seen.add(remainder)) {
                    candidates.add(
                        PassiveTriggerCandidate(
                            displayText = remainder,
                            commitText = remainder,
                            commentBadge = "〔常用〕",
                            replacePrefixLength = tldFilter.length,
                            ruleKind = PassiveTriggerRuleKind.URL_DOMAIN
                        )
                    )
                }
            }
        }

        val lastLabel = hostBeforeDot.substringAfterLast('.').lowercase(Locale.ROOT)
        val hasPriorDot = hostBeforeDot.contains('.')
        val tldPool = if (hasPriorDot && lastLabel in SECOND_LEVEL_CC_PARENTS) {
            COUNTRY_CODE_TLDS + DEFAULT_TLD_SUFFIXES
        } else {
            DEFAULT_TLD_SUFFIXES
        }

        for (tld in tldPool) {
            if (!matchesFilterPrefix(tld, tldFilter)) continue
            if (!seen.add(tld)) continue
            candidates.add(
                PassiveTriggerCandidate(
                    displayText = tld,
                    commitText = tld,
                    commentBadge = "",
                    replacePrefixLength = tldFilter.length,
                    ruleKind = PassiveTriggerRuleKind.URL_DOMAIN
                )
            )
            if (candidates.size >= MAX_CANDIDATES) break
        }
        return candidates
    }

    private fun extractPersonalUrlSites(
        session: PersonalSlotSession,
        stripWww: Boolean
    ): List<String> {
        if (session.isEmpty) return emptyList()
        val out = LinkedHashSet<String>()
        for (desc in session.descriptors) {
            if (desc.category != PersonalSlotCategory.LINK_URL) continue
            val rawVal = session.canonicalValueBySnippetId[desc.snippetId]?.trim().orEmpty()
            if (rawVal.isEmpty() || rawVal.contains(' ')) continue
            var cleaned = rawVal
                .removePrefix("https://")
                .removePrefix("HTTPS://")
                .removePrefix("http://")
                .removePrefix("HTTP://")
            if (stripWww && cleaned.startsWith("www.", ignoreCase = true)) {
                cleaned = cleaned.substring(4)
            }
            cleaned = cleaned.trimEnd('/')
            if (cleaned.length in 3..96) {
                out.add(cleaned)
            }
        }
        return out.toList()
    }

    private fun filterAndBuildCandidates(
        rawCompletions: List<String>,
        filterPrefix: String,
        ruleKind: PassiveTriggerRuleKind,
        badge: String
    ): List<PassiveTriggerCandidate> {
        val out = ArrayList<PassiveTriggerCandidate>(rawCompletions.size.coerceAtMost(MAX_CANDIDATES))
        val seen = HashSet<String>()
        for (raw in rawCompletions) {
            val clean = raw.trim()
            if (clean.isEmpty() || !seen.add(clean)) continue
            if (!matchesFilterPrefix(clean, filterPrefix)) continue
            out.add(
                PassiveTriggerCandidate(
                    displayText = clean,
                    commitText = clean,
                    commentBadge = badge,
                    replacePrefixLength = filterPrefix.length,
                    ruleKind = ruleKind
                )
            )
            if (out.size >= MAX_CANDIDATES) break
        }
        return out
    }

    /**
     * Case-insensitive prefix matcher that auto-dismisses a candidate once [filterPrefix]
     * already equals [target] verbatim (exact case-sensitive completion already on screen).
     */
    private fun matchesFilterPrefix(target: String, filterPrefix: String): Boolean {
        if (filterPrefix.isEmpty()) return true
        if (target == filterPrefix) return false
        return target.startsWith(filterPrefix, ignoreCase = true)
    }

    private fun inferUserRuleKind(triggerPrefix: String): PassiveTriggerRuleKind {
        return when {
            triggerPrefix.startsWith("@") || triggerPrefix.endsWith("@") -> PassiveTriggerRuleKind.EMAIL_DOMAIN
            triggerPrefix.startsWith("http://", ignoreCase = true) ||
                triggerPrefix.startsWith("https://", ignoreCase = true) ||
                triggerPrefix.startsWith("www.", ignoreCase = true) -> PassiveTriggerRuleKind.URL_DOMAIN
            else -> PassiveTriggerRuleKind.PHRASE_CONTINUATION
        }
    }

    private fun defaultBadgeForKind(kind: PassiveTriggerRuleKind): String {
        return when (kind) {
            PassiveTriggerRuleKind.PHRASE_CONTINUATION -> "〔补全〕"
            PassiveTriggerRuleKind.EMAIL_DOMAIN,
            PassiveTriggerRuleKind.URL_DOMAIN -> ""
        }
    }
}
