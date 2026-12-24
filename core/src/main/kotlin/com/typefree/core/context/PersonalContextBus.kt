package com.typefree.core.context

import com.typefree.core.ime.enhancer.SnippetTemplateExpander
import com.typefree.core.spi.SystemClockProvider
import java.time.ZoneId
import java.util.Locale

data class RawPersonalSnippetInput(
    val id: String,
    val title: String,
    val voiceTriggers: String = "",
    val shortcutCode: String = "",
    val content: String,
    val enabled: Boolean = true,
    val allowAiSlot: Boolean = true
)

enum class PersonalSlotSafety {
    AI_SLOT_SAFE,
    AI_FORBIDDEN
}

enum class PersonalSlotCategory(
    val labelZh: String,
    val labelEn: String
) {
    EMAIL("邮箱", "Email"),
    PHONE("电话", "Phone"),
    ADDRESS("地址", "Address"),
    WECHAT_IM("社交账号", "IM Handle"),
    INVOICE_TAX("开票资料", "Invoice/Tax"),
    LINK_URL("链接主页", "Link/URL"),
    SIGNOFF("落款署名", "Sign-off"),
    CUSTOM_FACT("常用资料", "Saved Info")
}

enum class SlotAffinityDomain(
    val hintZh: String,
    val hintEn: String
) {
    WORK("工作/商务", "Work"),
    PERSONAL("个人/私下", "Personal"),
    NEUTRAL("", "")
}

data class PersonalSlotDescriptor(
    val snippetId: String,
    val placeholderToken: String,
    val displayTitle: String,
    val category: PersonalSlotCategory,
    val affinityDomain: SlotAffinityDomain,
    val triggerKeywords: Set<String> = emptySet()
)

data class PersonalSlotAlternative(
    val snippetId: String,
    val placeholderToken: String,
    val displayTitle: String,
    val expandedValue: String,
    val affinityDomain: SlotAffinityDomain
)

data class ActiveSlotSwitchGroup(
    val category: PersonalSlotCategory,
    val activeSnippetId: String,
    val activeDisplayTitle: String,
    val activeExpandedValue: String,
    val alternatives: List<PersonalSlotAlternative>
)

data class SpokenSlotMentionMatch(
    val matchedSpan: String,
    val spanStart: Int,
    val spanEnd: Int,
    val descriptor: PersonalSlotDescriptor,
    val expandedValue: String
)

data class SemanticSnippetCandidateMatch(
    val snippetId: String,
    val displayTitle: String,
    val expandedText: String,
    val cursorLeftOffset: Int,
    val category: PersonalSlotCategory,
    val score: Int
)

/**
 * Turn-scoped in-memory personal slot session holding zero-plaintext [descriptors] for cloud prompts
 * and local-only [slotTokenToExpandedContent] mappings for on-device restoration and 1-tap slot switching.
 */
data class PersonalSlotSession(
    val descriptors: List<PersonalSlotDescriptor> = emptyList(),
    val slotTokenToExpandedContent: Map<String, String> = emptyMap(),
    val canonicalValueBySnippetId: Map<String, String> = emptyMap(),
    val preferredDomain: SlotAffinityDomain = SlotAffinityDomain.NEUTRAL
) {
    val isEmpty: Boolean
        get() = descriptors.isEmpty() || canonicalValueBySnippetId.isEmpty()

    fun restorePlaceholders(text: String): String {
        if (text.isEmpty() || slotTokenToExpandedContent.isEmpty() || !text.contains('[')) {
            return text
        }
        var out = text
        for ((token, expanded) in slotTokenToExpandedContent) {
            if (expanded.isNotEmpty() && out.contains(token)) {
                out = out.replace(token, expanded)
            }
        }
        return out
    }

    /**
     * Detects which personal slots are currently materialized inside [restoredText] and returns
     * switchable same-category alternatives (e.g. `工作邮箱 ⇄ 切换为个人邮箱`) for 0ms local draft swapping.
     */
    fun detectAppliedSlotSwitches(restoredText: String): List<ActiveSlotSwitchGroup> {
        if (restoredText.isBlank() || descriptors.size < 2) return emptyList()
        val byCategory = descriptors.groupBy { it.category }
        val groups = ArrayList<ActiveSlotSwitchGroup>(2)

        for ((category, items) in byCategory) {
            if (items.size < 2) continue
            // Match longest expanded value first to avoid substring collisions
            val resolvedPairs = items.mapNotNull { desc ->
                val value = canonicalValueBySnippetId[desc.snippetId]?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                desc to value
            }.sortedByDescending { it.second.length }

            if (resolvedPairs.size < 2) continue
            val activePair = resolvedPairs.firstOrNull { (_, value) -> restoredText.contains(value) }
                ?: continue
            val (activeDesc, activeVal) = activePair
            val alternatives = resolvedPairs
                .filter { (desc, value) -> desc.snippetId != activeDesc.snippetId && value != activeVal }
                .map { (desc, value) ->
                    PersonalSlotAlternative(
                        snippetId = desc.snippetId,
                        placeholderToken = desc.placeholderToken,
                        displayTitle = desc.displayTitle,
                        expandedValue = value,
                        affinityDomain = desc.affinityDomain
                    )
                }
            if (alternatives.isNotEmpty()) {
                groups.add(
                    ActiveSlotSwitchGroup(
                        category = category,
                        activeSnippetId = activeDesc.snippetId,
                        activeDisplayTitle = activeDesc.displayTitle,
                        activeExpandedValue = activeVal,
                        alternatives = alternatives
                    )
                )
            }
        }
        return groups
    }

    companion object {
        val EMPTY = PersonalSlotSession()

        fun swapAppliedSlotValue(
            currentText: String,
            fromValue: String,
            toValue: String
        ): String {
            if (currentText.isEmpty() || fromValue.isEmpty() || fromValue == toValue) return currentText
            return currentText.replace(fromValue, toValue)
        }
    }
}

/**
 * Pure on-device Personal Context & Zero-Plaintext Slot Bus (`PersonalContextBus` / `SemanticSlotCatalog`).
 *
 * Guarantees:
 * 1. Hard-isolates high-risk credentials (passwords, API keys, JWT/PEM secrets, 18-digit GB11643 ID cards,
 *    Luhn bank cards, OTPs) and desktop `$ddcmd(...)` / local path macros (`AI_FORBIDDEN`): they never
 *    enter cloud prompts, slot catalogs, auto-restoration maps, or keyboard semantic suggestions.
 * 2. Emits only symbolic `[我的槽位:<标题>]` catalog tokens to LLMs (`<available_user_slots>`), keeping raw
 *    personal emails, phone numbers, addresses, tax IDs, and sign-offs 100% local in memory.
 * 3. Aligns slot ordering with relationship context (`WORK` vs `PERSONAL`) and provides 0ms local
 *    multi-slot switching + universal keyboard semantic candidate matching across all input schemas.
 */
object PersonalContextBus {

    const val MAX_PROMPT_SLOTS: Int = 12
    private const val MAX_CUSTOM_FACT_CONTENT_LEN: Int = 360

    private val ID_CARD_WEIGHTS = intArrayOf(7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2)
    private val ID_CARD_CHECK_CHARS = charArrayOf('1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2')
    private val VALID_PROVINCE_CODES = setOf(
        11, 12, 13, 14, 15,
        21, 22, 23,
        31, 32, 33, 34, 35, 36, 37,
        41, 42, 43, 44, 45, 46,
        50, 51, 52, 53, 54,
        61, 62, 63, 64, 65,
        71, 81, 82, 91
    )

    private val SECRET_KEY_PATTERNS = listOf(
        Regex("""\bsk-(?:proj-|ant-|live-|test-)?[A-Za-z0-9_-]{6,}\b"""),
        Regex("""\b(?:pk|rk)[-_](?:live|test)[-_][A-Za-z0-9_-]{6,}\b"""),
        Regex("""\b(?:gsk|hf|r8)_[A-Za-z0-9_-]{12,}\b"""),
        Regex("""\bAIza[0-9A-Za-z_-]{30,}\b"""),
        Regex("""\bAKIA[0-9A-Z]{16}\b"""),
        Regex("""\bLTAI[A-Za-z0-9]{12,24}\b"""),
        Regex("""\bAKID[A-Za-z0-9]{13,32}\b"""),
        Regex("""\bgh[pousr]_[A-Za-z0-9_]{20,}\b"""),
        Regex("""\bglpat-[A-Za-z0-9_-]{16,}\b"""),
        Regex("""\bxox[baprs]-[0-9A-Za-z-]{10,}\b"""),
        Regex("""\beyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\b"""),
        Regex("""(?i)-----BEGIN\s+[A-Z0-9\s]*PRIVATE\s+KEY-----"""),
        Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]{12,}\b""")
    )

    private val FORBIDDEN_CREDENTIAL_META_REGEX = Regex(
        """(?i)(?:密码|口令|助记词|私钥|密钥|令牌|授权码|激活码|恢复码|备份码|验证码|动态码|安全码|身份证|证件号|护照|银行卡|信用卡|储蓄卡|卡号|社保卡|\bpassword\b|\bpasswd\b|\bpwd\b|\bpasscode\b|\bpin\s*码?\b|\bcvv\b|\bcvc\b|\botp\b|\bsecret\b|\btoken\b|\bapikey\b|\bapi[_-]?key\b|\bapp[_-]?key\b|\bapp[_-]?secret\b|\baccess[_-]?key\b|\bprivate[_-]?key\b|\baccess[_-]?token\b|\bauth[_-]?code\b|\bseed\s*phrase\b|\bmnemonic\b|\bid\s*card\b|\bpassport\b|\bssn\b)"""
    )

    private val API_CREDENTIAL_TITLE_REGEX = Regex(
        """(?i)\bapi\b"""
    )

    private val PASSWORD_INLINE_CONTENT_REGEX = Regex(
        """(?i)(?:密码|口令|令牌|授权码|登录密码|支付密码|交易密码|password|passwd|pwd|secret|token|apikey|api[_-]?key|app[_-]?secret|access[_-]?token|private[_-]?key)\s*(?:[:：=]|是|为)\s*\S{3,64}"""
    )

    private val CN_ID_CARD_18_REGEX = Regex(
        """(?<!\d)([1-9]\d{5}(?:19|20)\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\d|3[01])\d{3}[0-9Xx])(?!\d)"""
    )
    private val BANK_CARD_CANDIDATE_REGEX = Regex(
        """(?<!\d)(\d(?:[ -]?\d){12,18})(?!\d)"""
    )

    private val DESKTOP_PATH_OR_MACRO_REGEX = Regex(
        """^(?:[A-Za-z]:\\|\\\\|/Applications/|/System/|/Users/|~/|cmd://|shell:)"""
    )

    private val CODE_OR_TEMPLATE_SYNTAX_REGEX = Regex(
        """(?m)(?:\$\{[A-Za-z0-9_.:-]+\}|```|^\s*#{1,6}(?:\s+|\d|\{\{)|(?i)^\s*(?:select\s+.+\s+from\s+|insert\s+into\s+|update\s+\S+\s+set\s+|delete\s+from\s+)|^\s*[A-Za-z_][A-Za-z0-9_.]*\s*(?:=|==|!=|:=)\s*['"\$\dA-Za-z_(])"""
    )

    private val DYNAMIC_DATETIME_TOKEN_CLEANUP_REGEX = Regex(
        """(?i)\{\{\s*(?:date(?::[^}]+)?|time(?::[^}]+)?|datetime(?::[^}]+)?|lunar|weekday)\s*\}\}"""
    )

    private val PURE_DATETIME_BOILERPLATE_REGEX = Regex(
        """[\s\d\-/.:：年月日时分秒星期礼拜周天初十廿卅正冬腊甲乙丙丁戊己庚辛壬癸子丑寅卯辰巳午未申酉戌亥—_~|｜()（）\[\]【】#]+"""
    )

    private val EXPLICIT_PROFILE_FACT_META_REGEX = Regex(
        """(?i)(?:姓名|真名|全名|本名|工号|员工号|学号|职位|职务|头衔|职称|部门|公司全称|开户行|收款户名|\bfull\s*name\b|\bemployee\s*id\b|\bjob\s*title\b|\bdepartment\b)"""
    )

    private val CATEGORY_TURN_INTENT_REGEX: Map<PersonalSlotCategory, Regex> = mapOf(
        PersonalSlotCategory.EMAIL to Regex("""(?i)(?:邮箱|邮件|电子邮箱|发邮件|\be-?mail\b)"""),
        PersonalSlotCategory.PHONE to Regex("""(?i)(?:电话|手机|手机号|号码|座机|联系方式|致电|\bphone\b|\bmobile\b|\btel\b)"""),
        PersonalSlotCategory.ADDRESS to Regex("""(?i)(?:地址|住址|收件|收货|寄件|邮寄|快递到|寄到|\baddress\b|\bshipping\b)"""),
        PersonalSlotCategory.WECHAT_IM to Regex("""(?i)(?:微信号|加微信|加个微信|我的微信|微信账号|\bvx\b|\bwechat\b|飞书号|钉钉号|\bqq号\b)"""),
        PersonalSlotCategory.INVOICE_TAX to Regex("""(?i)(?:开票|发票|税号|抬头|纳税人|社会信用代码|\binvoice\b|\btax\b)"""),
        PersonalSlotCategory.LINK_URL to Regex("""(?i)(?:链接|主页|网址|网站|官网|作品集|预约|\burl\b|\blink\b|\bwebsite\b|\bportfolio\b)"""),
        PersonalSlotCategory.SIGNOFF to Regex("""(?i)(?:落款|署名|邮件签名|\bsign-?off\b|\bsignature\b)""")
    )

    private val EMAIL_CONTENT_REGEX = Regex(
        """(?<![A-Za-z0-9._%+-])[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}(?![A-Za-z0-9._%+-])"""
    )
    private val PHONE_CONTENT_REGEX = Regex(
        """(?<!\d)(?:(?:\+?86[- ]?)?1[3-9]\d[- ]?\d{4}[- ]?\d{4}|0\d{2,3}-\d{7,8})(?!\d)"""
    )
    private val URL_CONTENT_REGEX = Regex(
        """(?i)\bhttps?://\S+"""
    )
    private val STRUCTURED_CN_ADDRESS_REGEX = Regex(
        """(?:[\u4e00-\u9fa5]{2,8}(?:省|自治区|市))?[\u4e00-\u9fa5]{2,8}(?:市|区|县)[\u4e00-\u9fa5A-Za-z0-9\-]{2,20}(?:街道|路|大道|街|巷|弄|胡同|园区|大厦|广场|中心|小区|号|栋|楼|单元|室)"""
    )

    private val WORK_AFFINITY_KEYWORDS = listOf(
        "工作", "公司", "企业", "办公", "商务", "公务", "对公", "单位", "业务", "团队", "开票", "发票", "税号",
        "work", "office", "corp", "company", "business", "enterprise"
    )
    private val PERSONAL_AFFINITY_KEYWORDS = listOf(
        "个人", "私人", "私下", "家庭", "家里", "家里住址", "家庭住址", "住宅", "自用", "生活",
        "personal", "private", "home", "family"
    )

    // Explicit semantic trigger vocabulary for keyboard candidate bar suggestions (prevents noisy false triggers on generic words like "公司" or "个人")
    private val CATEGORY_KEYBOARD_TRIGGERS: Map<PersonalSlotCategory, Set<String>> = mapOf(
        PersonalSlotCategory.EMAIL to setOf("邮箱", "电子邮箱", "邮件地址", "工作邮箱", "公司邮箱", "个人邮箱", "常用邮箱", "发邮箱", "我的邮箱"),
        PersonalSlotCategory.PHONE to setOf("手机号", "手机号码", "电话号码", "联系电话", "工作电话", "办公电话", "座机号", "我的手机号", "我的电话"),
        PersonalSlotCategory.ADDRESS to setOf("地址", "收件地址", "收货地址", "寄件地址", "邮寄地址", "公司地址", "办公地址", "家庭地址", "家里地址", "家庭住址", "我的地址"),
        PersonalSlotCategory.WECHAT_IM to setOf("微信号", "我的微信", "微信账号", "飞书号", "钉钉号", "qq号"),
        PersonalSlotCategory.INVOICE_TAX to setOf("税号", "开票", "开票信息", "开票资料", "发票抬头", "公司抬头", "纳税人识别号", "统一社会信用代码"),
        PersonalSlotCategory.LINK_URL to setOf("个人主页", "预约链接", "会议链接", "作品集", "官网链接"),
        PersonalSlotCategory.SIGNOFF to setOf("落款", "日期落款", "邮件落款", "署名", "邮件签名"),
        PersonalSlotCategory.CUSTOM_FACT to emptySet()
    )

    fun isValidCnIdCard18(raw: String): Boolean {
        val clean = raw.trim()
        if (clean.length != 18) return false
        val province = clean.substring(0, 2).toIntOrNull() ?: return false
        if (province !in VALID_PROVINCE_CODES) return false
        val year = clean.substring(6, 10).toIntOrNull() ?: return false
        val month = clean.substring(10, 12).toIntOrNull() ?: return false
        val day = clean.substring(12, 14).toIntOrNull() ?: return false
        if (year !in 1900..2099 || month !in 1..12 || day !in 1..31) return false

        var sum = 0
        for (i in 0 until 17) {
            val ch = clean[i]
            if (!ch.isDigit()) return false
            sum += (ch - '0') * ID_CARD_WEIGHTS[i]
        }
        return clean[17].uppercaseChar() == ID_CARD_CHECK_CHARS[sum % 11]
    }

    fun isValidLuhnBankCard(raw: String): Boolean {
        val digits = raw.filter { it.isDigit() }
        if (digits.length !in 13..19) return false
        if (digits[0] !in '3'..'6') return false
        if (digits.all { it == digits[0] }) return false
        if (digits.length == 13 && (digits.startsWith("16") || digits.startsWith("17") || digits.startsWith("18"))) {
            return false
        }
        if (digits.length == 18 && isValidCnIdCard18(digits)) return false

        var sum = 0
        var shouldDouble = false
        for (i in digits.length - 1 downTo 0) {
            var d = digits[i] - '0'
            if (shouldDouble) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
            shouldDouble = !shouldDouble
        }
        return sum > 0 && (sum % 10 == 0)
    }

    fun isDesktopMacroOrPathContent(content: String): Boolean {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.startsWith("\$ddcmd(", ignoreCase = true)) return true
        if (DESKTOP_PATH_OR_MACRO_REGEX.containsMatchIn(trimmed)) return true
        return false
    }

    /**
     * Pure on-device safety gate classifying whether [snippet] can participate in the zero-plaintext
     * AI slot bus & keyboard semantic suggestions, or must be strictly isolated (`AI_FORBIDDEN`).
     */
    fun classifySafety(snippet: RawPersonalSnippetInput): PersonalSlotSafety {
        if (!snippet.enabled || !snippet.allowAiSlot) return PersonalSlotSafety.AI_FORBIDDEN
        val content = snippet.content.trim()
        if (content.isEmpty()) return PersonalSlotSafety.AI_FORBIDDEN
        if (isDesktopMacroOrPathContent(content)) return PersonalSlotSafety.AI_FORBIDDEN
        if (content.contains("{{clipboard}}", ignoreCase = true)) return PersonalSlotSafety.AI_FORBIDDEN

        val metaCombined = "${snippet.title} ${snippet.voiceTriggers}"
        if (FORBIDDEN_CREDENTIAL_META_REGEX.containsMatchIn(metaCombined)) {
            return PersonalSlotSafety.AI_FORBIDDEN
        }
        if (API_CREDENTIAL_TITLE_REGEX.containsMatchIn(metaCombined) && !URL_CONTENT_REGEX.matches(content)) {
            return PersonalSlotSafety.AI_FORBIDDEN
        }
        if (PASSWORD_INLINE_CONTENT_REGEX.containsMatchIn(content)) {
            return PersonalSlotSafety.AI_FORBIDDEN
        }
        val fullCombined = "$metaCombined $content"
        if (SECRET_KEY_PATTERNS.any { it.containsMatchIn(fullCombined) }) {
            return PersonalSlotSafety.AI_FORBIDDEN
        }
        if (CN_ID_CARD_18_REGEX.findAll(fullCombined).any { isValidCnIdCard18(it.groupValues[1]) }) {
            return PersonalSlotSafety.AI_FORBIDDEN
        }
        if (BANK_CARD_CANDIDATE_REGEX.findAll(content).any { isValidLuhnBankCard(it.groupValues[1]) }) {
            return PersonalSlotSafety.AI_FORBIDDEN
        }
        return PersonalSlotSafety.AI_SLOT_SAFE
    }

    fun isTemplateOrCodeMacro(snippet: RawPersonalSnippetInput): Boolean {
        val content = snippet.content.trim()
        if (content.isEmpty()) return true
        if (content.contains("{{cursor}}", ignoreCase = true)) return true
        if (CODE_OR_TEMPLATE_SYNTAX_REGEX.containsMatchIn(content)) return true

        // Exclude unedited out-of-the-box starter template placeholders
        if (content.equals("your.name@example.com", ignoreCase = true) ||
            content.contains("138-0000-0000") ||
            content.contains("请替换为您的常用地址")
        ) {
            return true
        }

        // Pure dynamic date/time formatters (e.g. "{{date}} {{time}}", "##{{date}}星期四{{lunar}}", "—— {{date:yyyy.MM.dd}} {{time}}")
        // are typing shortcuts for /rq or /sj, never personal identity/profile slots.
        if (SnippetTemplateExpander.hasDynamicDateTimePlaceholder(content)) {
            val stripped = content
                .replace(DYNAMIC_DATETIME_TOKEN_CLEANUP_REGEX, "")
                .replace(PURE_DATETIME_BOILERPLATE_REGEX, "")
                .trim()
            if (stripped.codePointCount(0, stripped.length) < 2) {
                return true
            }
        }
        return false
    }

    fun classifyCategory(snippet: RawPersonalSnippetInput): PersonalSlotCategory? {
        val content = snippet.content.trim()
        if (isTemplateOrCodeMacro(snippet)) return null
        val meta = "${snippet.title} ${snippet.voiceTriggers}".lowercase(Locale.ROOT)
        return when {
            meta.contains("税号") || meta.contains("开票") || meta.contains("发票") ||
                meta.contains("纳税人") || meta.contains("社会信用代码") || meta.contains("抬头") ||
                meta.contains("invoice") || meta.contains("tax") -> PersonalSlotCategory.INVOICE_TAX

            !EMAIL_CONTENT_REGEX.containsMatchIn(content) && (
                meta.contains("落款") || meta.contains("署名") || meta.contains("签名") ||
                    meta.contains("signoff") || meta.contains("signature")
                ) -> PersonalSlotCategory.SIGNOFF

            EMAIL_CONTENT_REGEX.containsMatchIn(content) ||
                meta.contains("邮箱") || meta.contains("邮件") ||
                meta.contains("email") || meta.contains("e-mail") -> PersonalSlotCategory.EMAIL

            meta.contains("地址") || meta.contains("住址") || meta.contains("收件") ||
                meta.contains("收货") || meta.contains("寄件") || meta.contains("address") ||
                STRUCTURED_CN_ADDRESS_REGEX.containsMatchIn(content) -> PersonalSlotCategory.ADDRESS

            meta.contains("微信") || meta.contains("vx") || meta.contains("wechat") ||
                meta.contains("飞书号") || meta.contains("钉钉号") || meta.contains("qq号") -> PersonalSlotCategory.WECHAT_IM

            PHONE_CONTENT_REGEX.containsMatchIn(content) ||
                meta.contains("手机") || meta.contains("电话") || meta.contains("座机") ||
                meta.contains("联系方式") || meta.contains("phone") || meta.contains("mobile") -> PersonalSlotCategory.PHONE

            URL_CONTENT_REGEX.containsMatchIn(content) ||
                meta.contains("链接") || meta.contains("主页") || meta.contains("预约") ||
                meta.contains("作品集") || meta.contains("网址") || meta.contains("网站") ||
                meta.contains("url") || meta.contains("website") -> PersonalSlotCategory.LINK_URL

            meta.contains("落款") || meta.contains("署名") || meta.contains("签名") ||
                meta.contains("signoff") || meta.contains("signature") -> PersonalSlotCategory.SIGNOFF

            content.length <= MAX_CUSTOM_FACT_CONTENT_LEN &&
                snippet.title.trim().isNotEmpty() &&
                (EXPLICIT_PROFILE_FACT_META_REGEX.containsMatchIn(meta) || snippet.voiceTriggers.isNotBlank()) ->
                PersonalSlotCategory.CUSTOM_FACT

            else -> null
        }
    }

    fun classifyAffinityDomain(
        snippet: RawPersonalSnippetInput,
        category: PersonalSlotCategory
    ): SlotAffinityDomain {
        val meta = "${snippet.title} ${snippet.voiceTriggers}".lowercase(Locale.ROOT)
        if (PERSONAL_AFFINITY_KEYWORDS.any { meta.contains(it) }) {
            return SlotAffinityDomain.PERSONAL
        }
        if (category == PersonalSlotCategory.INVOICE_TAX || WORK_AFFINITY_KEYWORDS.any { meta.contains(it) }) {
            return SlotAffinityDomain.WORK
        }
        return SlotAffinityDomain.NEUTRAL
    }

    fun inferPreferredDomainFromContext(
        relationshipXmlOrLabel: String = "",
        targetPackageOrAppName: String = ""
    ): SlotAffinityDomain {
        val rel = relationshipXmlOrLabel.lowercase(Locale.ROOT)
        val app = targetPackageOrAppName.lowercase(Locale.ROOT)
        if (rel.contains("亲密伴侣") || rel.contains("父母家人") || rel.contains("熟人死党") ||
            rel.contains("亲友家族") || rel.contains("partner") || rel.contains("parents") ||
            rel.contains("close friend") || rel.contains("family")
        ) {
            return SlotAffinityDomain.PERSONAL
        }
        if (rel.contains("上级领导") || rel.contains("外部客户") || rel.contains("平级同事") ||
            rel.contains("下属") || rel.contains("工作群") || rel.contains("协作小群") ||
            rel.contains("客户对接") || rel.contains("leader") || rel.contains("client") ||
            rel.contains("peer") || rel.contains("work") ||
            app.contains("feishu") || app.contains("lark") || app.contains("wework") ||
            app.contains("wxwork") || app.contains("dingtalk") || app.contains("rimet") ||
            app.contains("slack") || app.contains("mail") || app.contains("outlook")
        ) {
            return SlotAffinityDomain.WORK
        }
        return SlotAffinityDomain.NEUTRAL
    }

    /**
     * Builds a turn-scoped [PersonalSlotSession] from user [snippets].
     * Returns [PersonalSlotSession.EMPTY] immediately when [incognito] is true.
     */
    fun buildSession(
        snippets: List<RawPersonalSnippetInput>,
        incognito: Boolean = false,
        preferredDomain: SlotAffinityDomain = SlotAffinityDomain.NEUTRAL,
        nowMillis: Long = SystemClockProvider.nowMs(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        lastCommittedText: String = ""
    ): PersonalSlotSession {
        if (incognito || snippets.isEmpty()) return PersonalSlotSession.EMPTY

        val descriptors = ArrayList<PersonalSlotDescriptor>(snippets.size)
        val tokenMap = LinkedHashMap<String, String>(snippets.size * 3)
        val canonicalById = LinkedHashMap<String, String>(snippets.size)
        val usedTitlesLower = HashMap<String, Int>()

        for (raw in snippets) {
            if (classifySafety(raw) != PersonalSlotSafety.AI_SLOT_SAFE) continue
            val category = classifyCategory(raw) ?: continue
            val affinity = classifyAffinityDomain(raw, category)

            val expanded = SnippetTemplateExpander.expand(
                template = raw.content,
                nowMillis = nowMillis,
                clipboardText = "",
                incognito = false,
                zoneId = zoneId,
                lastCommittedText = lastCommittedText
            ).text.trim()
            if (expanded.isEmpty()) continue

            val baseTitle = sanitizeSlotTitle(raw.title).ifEmpty {
                when (affinity) {
                    SlotAffinityDomain.WORK -> "工作${category.labelZh}"
                    SlotAffinityDomain.PERSONAL -> "个人${category.labelZh}"
                    SlotAffinityDomain.NEUTRAL -> "常用${category.labelZh}"
                }
            }
            val titleKey = baseTitle.lowercase(Locale.ROOT)
            val dupCount = (usedTitlesLower[titleKey] ?: 0) + 1
            usedTitlesLower[titleKey] = dupCount
            val uniqueTitle = if (dupCount == 1) baseTitle else "${baseTitle}_$dupCount"

            val primaryToken = "[我的槽位:$uniqueTitle]"
            val spacedPrimaryToken = "[我的槽位: $uniqueTitle]"
            val fullWidthColonToken = "[我的槽位：$uniqueTitle]"
            val spacedFullWidthToken = "[我的槽位： $uniqueTitle]"
            val enToken = "[MySlot:$uniqueTitle]"
            val spacedEnToken = "[MySlot: $uniqueTitle]"

            val triggerSet = buildTriggerKeywordSet(raw, uniqueTitle, category)
            val desc = PersonalSlotDescriptor(
                snippetId = raw.id,
                placeholderToken = primaryToken,
                displayTitle = uniqueTitle,
                category = category,
                affinityDomain = affinity,
                triggerKeywords = triggerSet
            )
            descriptors.add(desc)
            canonicalById[raw.id] = expanded
            tokenMap[primaryToken] = expanded
            tokenMap[spacedPrimaryToken] = expanded
            tokenMap[fullWidthColonToken] = expanded
            tokenMap[spacedFullWidthToken] = expanded
            tokenMap[enToken] = expanded
            tokenMap[spacedEnToken] = expanded
        }

        if (descriptors.isEmpty()) return PersonalSlotSession.EMPTY

        val sortedDescriptors = descriptors.sortedWith(
            compareBy<PersonalSlotDescriptor> { domainSortRank(it.affinityDomain, preferredDomain) }
                .thenBy { it.category.ordinal }
        )

        return PersonalSlotSession(
            descriptors = sortedDescriptors,
            slotTokenToExpandedContent = tokenMap,
            canonicalValueBySnippetId = canonicalById,
            preferredDomain = preferredDomain
        )
    }

    /**
     * Filters [session] descriptors down to ONLY slots relevant to [turnContextTexts]
     * (counterpart chat messages, user voice/typed instruction, or bottom card).
     * When a category is requested (e.g. `"邮箱"`), all descriptors in that category are included together
     * so 0ms local multi-slot switching (`工作邮箱 ⇄ 个人邮箱`) remains available.
     * Unrelated requests (e.g. `"帮我请个假 写长一点"`) yield an empty list (`0` slots injected).
     */
    fun filterRelevantDescriptorsForTurn(
        session: PersonalSlotSession?,
        turnContextTexts: List<String>
    ): List<PersonalSlotDescriptor> {
        if (session == null || session.isEmpty) return emptyList()
        val combined = turnContextTexts
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
        if (combined.isEmpty()) return emptyList()
        val combinedLower = combined.lowercase(Locale.ROOT)

        val matchedCategories = HashSet<PersonalSlotCategory>()
        val matchedIds = HashSet<String>()

        for ((cat, regex) in CATEGORY_TURN_INTENT_REGEX) {
            if (regex.containsMatchIn(combined)) {
                matchedCategories.add(cat)
            }
        }

        for (desc in session.descriptors) {
            val cleanTitle = desc.displayTitle.substringBeforeLast('_').trim().lowercase(Locale.ROOT)
            val titleHit = cleanTitle.codePointCount(0, cleanTitle.length) >= 2 &&
                cleanTitle !in GENERIC_AUTO_SLOT_TITLES_LOWER &&
                combinedLower.contains(cleanTitle)
            val triggerHit = desc.triggerKeywords.any { kw ->
                val cleanKw = kw.trim().lowercase(Locale.ROOT)
                cleanKw.codePointCount(0, cleanKw.length) >= 2 && combinedLower.contains(cleanKw)
            }
            if (titleHit || triggerHit) {
                matchedIds.add(desc.snippetId)
                if (desc.category != PersonalSlotCategory.CUSTOM_FACT) {
                    matchedCategories.add(desc.category)
                }
            }
        }

        if (matchedCategories.isEmpty() && matchedIds.isEmpty()) return emptyList()
        return session.descriptors.filter { desc ->
            desc.snippetId in matchedIds || desc.category in matchedCategories
        }
    }

    private val GENERIC_AUTO_SLOT_TITLES_LOWER = setOf(
        "常用资料", "工作常用资料", "个人常用资料"
    )

    /**
     * Formats the zero-plaintext `<available_user_slots>` XML directory block (`<= 12` slots, `< 60` tokens)
     * for LLM user prompts. Strictly contains ZERO raw content values.
     *
     * When [turnContextTexts] is provided, performs turn-level intent gating so unrelated writing/editing turns
     * inject `0` slots instead of tempting the LLM to stuff unrequested profile fields into templates.
     */
    fun buildAvailableSlotsXmlBlock(
        session: PersonalSlotSession?,
        isChineseLocale: Boolean = true,
        maxSlots: Int = MAX_PROMPT_SLOTS,
        turnContextTexts: List<String>? = null
    ): String {
        if (session == null || session.isEmpty || maxSlots <= 0) return ""
        val candidates = if (turnContextTexts != null) {
            filterRelevantDescriptorsForTurn(session, turnContextTexts)
        } else {
            session.descriptors
        }
        val selected = candidates.take(maxSlots)
        if (selected.isEmpty()) return ""

        return if (isChineseLocale) {
            val lines = selected.joinToString("\n") { desc ->
                val meta = if (desc.affinityDomain.hintZh.isNotEmpty()) {
                    " (${desc.category.labelZh} · ${desc.affinityDomain.hintZh})"
                } else {
                    " (${desc.category.labelZh})"
                }
                "- ${desc.placeholderToken}$meta"
            }
            buildString {
                append("<available_user_slots>\n")
                append("机主本机存有以下资料槽位（仅在对方明确索要或机主口述/打字指令要求提供对应资料时，在正文中原样输出方括号占位符，本机将自动回填真实内容；同类槽位按当前关系亲疏选择最匹配的一项；未索要时严禁主动塞入）：\n")
                append(lines)
                append("\n</available_user_slots>\n")
            }
        } else {
            val lines = selected.joinToString("\n") { desc ->
                val meta = if (desc.affinityDomain.hintEn.isNotEmpty()) {
                    " (${desc.category.labelEn} · ${desc.affinityDomain.hintEn})"
                } else {
                    " (${desc.category.labelEn})"
                }
                "- ${desc.placeholderToken}$meta"
            }
            buildString {
                append("<available_user_slots>\n")
                append("Local user profile slots (ONLY output the exact bracketed token verbatim when the counterpart explicitly asks for it or the user's instruction requests sending that info; local device will backfill the real value; NEVER insert unprompted):\n")
                append(lines)
                append("\n</available_user_slots>\n")
            }
        }
    }

    private val DICTATION_SELF_SLOT_HINT_REGEX = Regex(
        """(?i)(?:我的|我自己的|本人的|司里的|公司的)\s*(?:工作|公司|办公|商务|个人|私人|家庭|家里|常用|默认)?\s*(?:电子邮箱|邮箱|邮件地址|手机号|手机号码|电话号码|电话|座机|地址|住址|收件地址|收货地址|微信号|微信|飞书号|钉钉号|税号|开票信息|开票资料|发票抬头|链接|主页|落款|署名)|\bmy\s+(?:work\s+|personal\s+|office\s+|home\s+)?(?:email|phone|number|address|wechat|link|website)\b"""
    )

    fun hasRelevantDictationMention(
        rawTranscript: String,
        session: PersonalSlotSession?
    ): Boolean {
        if (rawTranscript.isBlank() || session == null || session.isEmpty) return false
        if (detectSpokenSlotMention(rawTranscript, session) != null) return true
        return DICTATION_SELF_SLOT_HINT_REGEX.containsMatchIn(rawTranscript)
    }

    /**
     * Single-stage dictation natural-language slot reference detector:
     * When the user dictates a sentence like `"麻烦把合同发到我的工作邮箱"` without an LLM stage,
     * detects the natural mention `"我的工作邮箱"` so the UI can offer a 1-tap local expansion chip.
     */
    fun detectSpokenSlotMention(
        rawTranscript: String,
        session: PersonalSlotSession?
    ): SpokenSlotMentionMatch? {
        if (rawTranscript.isBlank() || session == null || session.isEmpty) return null
        val cleanText = rawTranscript

        // 1. Exact possessive or explicit title mention (e.g. "我的工作邮箱", "我的公司收件地址", "工作邮箱")
        for (desc in session.descriptors) {
            val value = session.canonicalValueBySnippetId[desc.snippetId]?.takeIf { it.isNotBlank() } ?: continue
            if (cleanText.contains(value)) continue
            val candidates = buildList {
                add("我的${desc.displayTitle}")
                if (desc.displayTitle.length >= 3) {
                    add(desc.displayTitle)
                }
                for (trig in desc.triggerKeywords) {
                    if (trig.startsWith("我的") && trig.length >= 4) {
                        add(trig)
                    }
                }
            }.distinct().sortedByDescending { it.length }

            for (phrase in candidates) {
                val idx = cleanText.indexOf(phrase)
                if (idx >= 0) {
                    return SpokenSlotMentionMatch(
                        matchedSpan = phrase,
                        spanStart = idx,
                        spanEnd = idx + phrase.length,
                        descriptor = desc,
                        expandedValue = value
                    )
                }
            }
        }
        return null
    }

    /**
     * Universal keyboard semantic snippet matcher:
     * Given the top 1~2 decoded Chinese candidate words (e.g. `"邮箱"`, `"工作邮箱"`, `"收件地址"`, `"微信号"`, `"税号"`),
     * returns up to [maxResults] safe `AI_SLOT_SAFE` snippet matches to surface at candidate slots #2~#3
     * across Pinyin, Double-Pinyin, Flypy, Wubi, Tiger, and T9 without requiring `/code` memorization.
     */
    fun matchSemanticCandidatesForTopWords(
        topCandidateWords: List<String>,
        snippets: List<RawPersonalSnippetInput>,
        incognito: Boolean = false,
        nowMillis: Long = SystemClockProvider.nowMs(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        lastCommittedText: String = "",
        maxResults: Int = 2
    ): List<SemanticSnippetCandidateMatch> {
        if (incognito || snippets.isEmpty() || topCandidateWords.isEmpty() || maxResults <= 0) {
            return emptyList()
        }
        val queryWords = topCandidateWords
            .take(2)
            .map { it.trim() }
            .filter { it.codePointCount(0, it.length) in 2..10 }
        if (queryWords.isEmpty()) return emptyList()

        val matches = ArrayList<SemanticSnippetCandidateMatch>(4)
        val seenValues = HashSet<String>()

        for (raw in snippets) {
            if (classifySafety(raw) != PersonalSlotSafety.AI_SLOT_SAFE) continue
            val category = classifyCategory(raw) ?: continue
            val cleanTitle = sanitizeSlotTitle(raw.title)
            val categoryTriggers = CATEGORY_KEYBOARD_TRIGGERS[category].orEmpty()
            val explicitTriggers = parseVoiceTriggerPhrases(raw.voiceTriggers)
                .map { it.removePrefix("发").removePrefix("输入").removePrefix("插入").trim() }
                .filter { it.codePointCount(0, it.length) in 2..10 }

            var bestScore = 0
            for ((wordRank, word) in queryWords.withIndex()) {
                val rankPenalty = wordRank * 10
                val score = when {
                    cleanTitle.isNotEmpty() && word.equals(cleanTitle, ignoreCase = true) -> 100 - rankPenalty
                    word in explicitTriggers -> 92 - rankPenalty
                    word in categoryTriggers && cleanTitle.contains(word, ignoreCase = true) -> 88 - rankPenalty
                    word in categoryTriggers -> 80 - rankPenalty
                    else -> 0
                }
                if (score > bestScore) bestScore = score
            }
            if (bestScore <= 0) continue

            val expanded = SnippetTemplateExpander.expand(
                template = raw.content,
                nowMillis = nowMillis,
                clipboardText = "",
                incognito = false,
                zoneId = zoneId,
                lastCommittedText = lastCommittedText
            )
            val expandedText = expanded.text.trim()
            if (expandedText.isEmpty() || expandedText in queryWords || !seenValues.add(expandedText)) continue

            val cursorLeft = if (expanded.hasCursorMarker) expanded.rightPart.length else 0
            val badgeTitle = cleanTitle.ifEmpty { category.labelZh }
            matches.add(
                SemanticSnippetCandidateMatch(
                    snippetId = raw.id,
                    displayTitle = badgeTitle,
                    expandedText = expandedText,
                    cursorLeftOffset = cursorLeft,
                    category = category,
                    score = bestScore
                )
            )
        }

        if (matches.isEmpty()) return emptyList()
        return matches
            .sortedByDescending { it.score }
            .take(maxResults)
    }

    private fun sanitizeSlotTitle(rawTitle: String): String {
        return rawTitle
            .replace('[', '(')
            .replace(']', ')')
            .replace('<', '(')
            .replace('>', ')')
            .replace('\n', ' ')
            .replace('\r', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(20)
    }

    private fun parseVoiceTriggerPhrases(rawTriggers: String): List<String> {
        if (rawTriggers.isBlank()) return emptyList()
        return rawTriggers
            .split(',', '，', '、', ';', '；', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    private fun buildTriggerKeywordSet(
        raw: RawPersonalSnippetInput,
        uniqueTitle: String,
        category: PersonalSlotCategory
    ): Set<String> {
        val set = LinkedHashSet<String>()
        if (uniqueTitle.isNotEmpty()) {
            set.add(uniqueTitle)
            set.add("我的$uniqueTitle")
        }
        CATEGORY_KEYBOARD_TRIGGERS[category]?.let { set.addAll(it) }
        for (t in parseVoiceTriggerPhrases(raw.voiceTriggers)) {
            set.add(t)
        }
        return set
    }

    private fun domainSortRank(itemDomain: SlotAffinityDomain, preferred: SlotAffinityDomain): Int {
        return when (preferred) {
            SlotAffinityDomain.WORK -> when (itemDomain) {
                SlotAffinityDomain.WORK -> 0
                SlotAffinityDomain.NEUTRAL -> 1
                SlotAffinityDomain.PERSONAL -> 2
            }
            SlotAffinityDomain.PERSONAL -> when (itemDomain) {
                SlotAffinityDomain.PERSONAL -> 0
                SlotAffinityDomain.NEUTRAL -> 1
                SlotAffinityDomain.WORK -> 2
            }
            SlotAffinityDomain.NEUTRAL -> when (itemDomain) {
                SlotAffinityDomain.WORK -> 0
                SlotAffinityDomain.PERSONAL -> 1
                SlotAffinityDomain.NEUTRAL -> 2
            }
        }
    }
}
