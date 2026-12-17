package com.typefree.ime.ime.expression

import com.typefree.ime.data.ExpressionTab
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.i18n.AppStrings
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

/** Emoji categories backed by the Unicode 18.0 classpath catalog. */
enum class EmojiCategory(val icon: String) {
    RECENT("🕒"),
    SMILEYS("😀"),
    GESTURES("👋"),
    HEARTS_SYMBOLS("❤️"),
    ANIMALS_NATURE("🐱"),
    FOOD_DRINK("☕"),
    TRAVEL_PLACES("✈️"),
    ACTIVITIES("🎉"),
    OBJECTS("💡"),
    SYMBOLS("🔣"),
    FLAGS("🏁")
}

enum class KaomojiCategory {
    HAPPY,
    CUTE,
    SPEECHLESS,
    SAD_HUG,
    ANGRY_SHOCK,
    COOL_CHEER
}

enum class SymbolCategory {
    COMMON_CN,
    COMMON_EN,
    MATH,
    NUMBERED,
    ARROWS_SHAPES,
    CURRENCY_SPECIAL,
    GREEK,
    UNITS
}

data class EmojiItem(
    val glyph: String,
    val keywords: String,
    /** Official fully-qualified skin-tone sequences from the Unicode TSV; the base is not repeated. */
    val skinVariants: List<String> = emptyList()
)

data class SymbolItem(
    val display: String,
    val commitText: String = display,
    val pairedOpen: String? = null,
    val pairedClose: String? = null
) {
    val isPaired: Boolean get() = pairedOpen != null && pairedClose != null
}

data class EmojiQuickFilterChip(
    val query: String,
    val labelZh: String,
    val labelEn: String,
    val labelTw: String
) {
    fun label(lang: AppLang): String = AppStrings.pick(lang, labelZh, labelEn, labelTw)
}

/**
 * Runtime catalog for Emoji / Kaomoji / Extended Symbols.
 *
 * Emoji data is deliberately not initialized with this object. The Unicode resource is opened and
 * indexed only on the first Emoji operation, while symbol and kaomoji tabs can use this object
 * without touching the large Emoji file.
 */
object ExpressionCatalog {

    const val MAX_RECENT_EMOJIS = 24
    const val EMOJI_RESOURCE_PATH = "/typefree/expression/emoji-18.0.tsv"

    private val RESOURCE_EMOJI_CATEGORIES = listOf(
        EmojiCategory.SMILEYS,
        EmojiCategory.GESTURES,
        EmojiCategory.HEARTS_SYMBOLS,
        EmojiCategory.ANIMALS_NATURE,
        EmojiCategory.FOOD_DRINK,
        EmojiCategory.TRAVEL_PLACES,
        EmojiCategory.ACTIVITIES,
        EmojiCategory.OBJECTS,
        EmojiCategory.SYMBOLS,
        EmojiCategory.FLAGS
    )

    val DEFAULT_RECENT_EMOJIS: List<String> = listOf(
        "😂", "👍", "🙏", "❤️", "😭", "🔥", "🎉", "👀",
        "😊", "😅", "🤔", "👏", "💪", "✨", "🫡", "🤝"
    )

    val QUICK_SEARCH_CHIPS: List<EmojiQuickFilterChip> = listOf(
        EmojiQuickFilterChip("笑", "笑", "Laugh", "笑"),
        EmojiQuickFilterChip("赞", "赞", "Thumb", "讚"),
        EmojiQuickFilterChip("爱", "爱", "Love", "愛"),
        EmojiQuickFilterChip("谢谢", "谢谢", "Thanks", "謝謝"),
        EmojiQuickFilterChip("哭", "哭", "Cry", "哭"),
        EmojiQuickFilterChip("无语", "无语", "Meh", "無語"),
        EmojiQuickFilterChip("加油", "加油", "Cheer", "加油"),
        EmojiQuickFilterChip("收到", "收到", "Roger", "收到"),
        EmojiQuickFilterChip("庆祝", "庆祝", "Party", "慶祝"),
        EmojiQuickFilterChip("火", "火", "Fire", "火"),
        EmojiQuickFilterChip("猫", "猫狗", "Pets", "貓狗"),
        EmojiQuickFilterChip("喝", "茶酒", "Drink", "茶酒"),
        EmojiQuickFilterChip("气", "生气", "Angry", "生氣"),
        EmojiQuickFilterChip("工作", "工作", "Work", "工作")
    )

    /** Symbol data is separate and is not an Emoji initialization trigger. */
    val SYMBOLS_BY_CATEGORY: Map<SymbolCategory, List<SymbolItem>>
        get() = ExtendedSymbols.byCategory

    val KAOMOJI_BY_CATEGORY: Map<KaomojiCategory, List<String>> = linkedMapOf(
        KaomojiCategory.HAPPY to listOf(
            "(≧▽≦)", "(◕‿◕✿)", "ヽ(✿ﾟ▽ﾟ)ノ", "(*^▽^*)",
            "٩(ˊᗜˋ*)و", "(｡･ω･｡)ﾉ♡", "ヾ(≧▽≦*)o", "o(*￣▽￣*)ブ",
            "(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧", "(☆▽☆)", "ヽ(´▽`)/", "(*≧ω≦)"
        ),
        KaomojiCategory.CUTE to listOf(
            "QwQ", "(*/ω＼*)", "(´,,•ω•,,)♡", "(=・ω・=)",
            "(｡•̀ᴗ-)✧", "( ˘ ³˘)♥", "(๑´ㅂ`๑)", "(●'◡'●)",
            "(づ￣ ³￣)づ", "(/▽＼)", "(◍•ᴗ•◍)", "(*ฅ́˘ฅ̀*)♡"
        ),
        KaomojiCategory.SPEECHLESS to listOf(
            "¯\\_(ツ)_/¯", "(￣_￣|||)", "(눈_눈)", "(-_-メ)",
            "(；一_一)", "╮(╯▽╰)╭", "(¬_¬\")", "┐(´д`)┌",
            "(ー_ー)!!", "(￣▽￣\")", "(⊙_⊙;)", "(-_-;)"
        ),
        KaomojiCategory.SAD_HUG to listOf(
            "(｡•́︿•̀｡)", "(つ´ω`)つ", "(っ˘̩╭╮˘̩)っ", "(T_T)",
            "(╥﹏╥)", "(´；ω；`)", "༼ つ ◕_◕ ༽つ", "(ノへ￣、)",
            "(｡ŏ﹏ŏ)", "o(╥﹏╥)o", "( ´･･)ﾉ(._.`)", "ಥ_ಥ"
        ),
        KaomojiCategory.ANGRY_SHOCK to listOf(
            "(╯°□°）╯︵ ┻━┻", "(╬▔皿▔)╯", "Σ(っ °Д °;)っ", "(#`O′)",
            "ヽ(`Д´)ﾉ", "(ﾉꐦ ◎曲◎)ﾉ", "w(ﾟДﾟ)w", "∑(O_O;)",
            "(°ロ°)!", "(；☉_☉)", "┻━┻ ︵ヽ(`Д´)ﾉ︵ ┻━┻", "(ಠ_ಠ)"
        ),
        KaomojiCategory.COOL_CHEER to listOf(
            "(๑•̀ㅂ•́)و✧", "(ง •̀_•́)ง", "( •_•)>⌐■-■", "(⌐■_■)",
            "✧(≖ ◡ ≖✿)", "(￣y▽,￣)╭", "φ(゜▽゜*)♪", "(*•̀ᴗ•́*)و ̑̑",
            "☆⌒(*＾-゜)v", "( •̀ ω •́ )y", "d(`･∀･)b", "٩(•̤̀ᵕ•̤́๑)ᵒᵏ"
        )
    )

    private data class EmojiIndex(
        val byCategory: Map<EmojiCategory, List<EmojiItem>>,
        val all: List<EmojiItem>,
        val byGlyph: Map<String, EmojiItem>,
        val variantToBase: Map<String, String>
    )

    private val emojiIndexLazy: Lazy<EmojiIndex> = lazy {
        loadEmojiIndex()
    }

    private val emojiIndex: EmojiIndex
        get() = emojiIndexLazy.value

    fun isEmojiCatalogLoaded(): Boolean = emojiIndexLazy.isInitialized()

    fun preloadEmojiCatalog() {
        emojiIndexLazy.value
    }

    /** Lazy Unicode 18.0 data; accessing this property is the explicit Emoji initialization point. */
    val EMOJIS_BY_CATEGORY: Map<EmojiCategory, List<EmojiItem>>
        get() = emojiIndex.byCategory

    val ALL_SEARCHABLE_EMOJIS: List<EmojiItem>
        get() = emojiIndex.all

    private fun loadEmojiIndex(): EmojiIndex {
        val input = ExpressionCatalog::class.java.getResourceAsStream(EMOJI_RESOURCE_PATH)
            ?: error("Missing Emoji resource: $EMOJI_RESOURCE_PATH")
        val grouped = linkedMapOf<EmojiCategory, MutableList<EmojiItem>>()
        for (category in RESOURCE_EMOJI_CATEGORIES) grouped[category] = ArrayList()
        val all = ArrayList<EmojiItem>()
        val byGlyph = LinkedHashMap<String, EmojiItem>()
        val variantToBase = LinkedHashMap<String, String>()

        BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { reader ->
            var lineNumber = 0
            while (true) {
                val rawLine = reader.readLine() ?: break
                lineNumber++
                val line = rawLine.trimEnd('\r')
                if (line.isBlank() || line.startsWith('#')) continue

                val fields = line.split('\t', limit = 4)
                require(fields.size in 3..4) {
                    "Malformed Emoji TSV at line $lineNumber: expected 3 or 4 columns"
                }
                val category = parseEmojiCategory(fields[0].trim(), lineNumber)
                val glyph = fields[1]
                require(glyph.isNotEmpty() && glyph.none { it.isWhitespace() }) {
                    "Malformed Emoji TSV at line $lineNumber: base glyph must be non-empty"
                }
                require(!byGlyph.containsKey(glyph)) {
                    "Duplicate Emoji base glyph at line $lineNumber: $glyph"
                }

                val variantField = fields.getOrNull(3).orEmpty()
                val variants = if (variantField.isEmpty()) {
                    emptyList()
                } else {
                    require(!variantField.startsWith(' ') && !variantField.endsWith(' ') && !variantField.contains("  ")) {
                        "Malformed Emoji TSV at line $lineNumber: variants must use single ASCII spaces"
                    }
                    variantField.split(' ').also { values ->
                        require(values.none { it.isEmpty() || it.any { ch -> ch.isWhitespace() } }) {
                            "Malformed Emoji TSV at line $lineNumber: invalid variant sequence"
                        }
                        require(values.distinct().size == values.size) {
                            "Duplicate Emoji variant at line $lineNumber: $glyph"
                        }
                        require(values.none { it == glyph }) {
                            "Emoji TSV repeats its base glyph at line $lineNumber: $glyph"
                        }
                    }
                }

                val item = EmojiItem(
                    glyph = glyph,
                    keywords = fields[2],
                    skinVariants = variants
                )
                grouped.getValue(category).add(item)
                all.add(item)
                byGlyph[glyph] = item
                for (variant in variants) {
                    require(!variantToBase.containsKey(variant)) {
                        "Duplicate Emoji variant across bases at line $lineNumber: $variant"
                    }
                    variantToBase[variant] = glyph
                }
            }
        }

        val byCategory = linkedMapOf<EmojiCategory, List<EmojiItem>>()
        for (category in RESOURCE_EMOJI_CATEGORIES) {
            byCategory[category] = grouped.getValue(category).toList()
        }
        return EmojiIndex(
            byCategory = byCategory,
            all = all.toList(),
            byGlyph = byGlyph,
            variantToBase = variantToBase
        )
    }

    private fun parseEmojiCategory(raw: String, lineNumber: Int): EmojiCategory {
        val category = runCatching { EmojiCategory.valueOf(raw) }.getOrNull()
        require(category != null && category != EmojiCategory.RECENT) {
            "Malformed Emoji TSV at line $lineNumber: unknown category $raw"
        }
        return category ?: error("Malformed Emoji TSV at line $lineNumber: unknown category $raw")
    }

    fun tabLabel(tab: ExpressionTab, lang: AppLang): String = when (tab) {
        ExpressionTab.EMOJI -> AppStrings.pick(lang, "Emoji", "Emoji", "Emoji")
        ExpressionTab.KAOMOJI -> AppStrings.pick(lang, "颜文字", "Kaomoji", "顏文字")
        ExpressionTab.SYMBOL -> AppStrings.pick(lang, "符号", "Symbols", "符號")
    }

    fun emojiCategoryLabel(category: EmojiCategory, lang: AppLang): String = when (category) {
        EmojiCategory.RECENT -> AppStrings.pick(lang, "常用", "Frequent", "常用")
        EmojiCategory.SMILEYS -> AppStrings.pick(lang, "表情", "Smileys", "表情")
        EmojiCategory.GESTURES -> AppStrings.pick(lang, "人物与手势", "People & Body", "人物與手勢")
        EmojiCategory.HEARTS_SYMBOLS -> AppStrings.pick(lang, "心形", "Hearts", "心形")
        EmojiCategory.ANIMALS_NATURE -> AppStrings.pick(lang, "动物", "Animals", "動物")
        EmojiCategory.FOOD_DRINK -> AppStrings.pick(lang, "饮食", "Food", "飲食")
        EmojiCategory.TRAVEL_PLACES -> AppStrings.pick(lang, "旅行", "Travel", "旅行")
        EmojiCategory.ACTIVITIES -> AppStrings.pick(lang, "活动", "Activities", "活動")
        EmojiCategory.OBJECTS -> AppStrings.pick(lang, "物品", "Objects", "物品")
        EmojiCategory.SYMBOLS -> AppStrings.pick(lang, "符号", "Symbols", "符號")
        EmojiCategory.FLAGS -> AppStrings.pick(lang, "旗帜", "Flags", "旗幟")
    }

    fun kaomojiCategoryLabel(category: KaomojiCategory, lang: AppLang): String = when (category) {
        KaomojiCategory.HAPPY -> AppStrings.pick(lang, "开心", "Happy", "開心")
        KaomojiCategory.CUTE -> AppStrings.pick(lang, "撒娇", "Cute", "撒嬌")
        KaomojiCategory.SPEECHLESS -> AppStrings.pick(lang, "无语", "Meh", "無語")
        KaomojiCategory.SAD_HUG -> AppStrings.pick(lang, "抱抱", "Hug", "抱抱")
        KaomojiCategory.ANGRY_SHOCK -> AppStrings.pick(lang, "抓狂", "Shock", "抓狂")
        KaomojiCategory.COOL_CHEER -> AppStrings.pick(lang, "装酷", "Cool", "裝酷")
    }

    fun symbolCategoryLabel(category: SymbolCategory, lang: AppLang): String = when (category) {
        SymbolCategory.COMMON_CN -> AppStrings.pick(lang, "常用", "CN", "常用")
        SymbolCategory.COMMON_EN -> AppStrings.pick(lang, "英文", "EN", "英文")
        SymbolCategory.MATH -> AppStrings.pick(lang, "数学", "Math", "數學")
        SymbolCategory.NUMBERED -> AppStrings.pick(lang, "序号", "Num", "序號")
        SymbolCategory.ARROWS_SHAPES -> AppStrings.pick(lang, "箭头", "Arrow", "箭頭")
        SymbolCategory.CURRENCY_SPECIAL -> AppStrings.pick(lang, "特殊", "Misc", "特殊")
        SymbolCategory.GREEK -> AppStrings.pick(lang, "希腊", "Greek", "希臘")
        SymbolCategory.UNITS -> AppStrings.pick(lang, "单位", "Units", "單位")
    }

    fun resolveRecentEmojis(savedRecent: List<String>): List<EmojiItem> {
        val source = if (savedRecent.isNotEmpty()) savedRecent else DEFAULT_RECENT_EMOJIS
        val index = emojiIndex
        return source.map { rawGlyph ->
            val baseGlyph = index.byGlyph[rawGlyph]?.glyph ?: index.variantToBase[rawGlyph]
            val baseItem = baseGlyph?.let(index.byGlyph::get)
            when {
                baseItem == null -> EmojiItem(glyph = rawGlyph, keywords = "")
                rawGlyph == baseItem.glyph -> baseItem
                else -> baseItem.copy(glyph = rawGlyph)
            }
        }
    }

    fun recordRecentEmoji(
        existing: List<String>,
        picked: String,
        maxCount: Int = MAX_RECENT_EMOJIS
    ): List<String> {
        val clean = picked.trim()
        if (clean.isEmpty()) return existing
        if (maxCount <= 0) return emptyList()
        val out = ArrayList<String>(maxCount)
        out.add(clean)
        for (item in existing) {
            if (out.size == maxCount) break
            if (item.isNotBlank() && item !in out) out.add(item)
        }
        return out
    }

    private fun baseGlyphFor(item: EmojiItem): String =
        emojiIndex.variantToBase[item.glyph] ?: item.glyph

    private fun isSupported(hasGlyph: (String) -> Boolean, glyph: String): Boolean =
        runCatching { hasGlyph(glyph) }.getOrDefault(true)

    /**
     * Resolves the saved variant without synthesizing a new sequence. An unsupported or stale
     * preference always falls back to the base glyph.
     */
    fun resolveDisplayGlyph(
        item: EmojiItem,
        skinTonePrefs: Map<String, String>,
        isGlyphSupported: (String) -> Boolean = { true }
    ): String {
        val baseGlyph = baseGlyphFor(item)
        val catalogItem = emojiIndex.byGlyph[baseGlyph]
        val variants = if (item.skinVariants.isNotEmpty()) {
            item.skinVariants
        } else {
            catalogItem?.skinVariants.orEmpty()
        }
        val recentVariant = item.glyph.takeIf { it != baseGlyph && it in variants }
        val preferred = recentVariant
            ?: skinTonePrefs[baseGlyph]?.takeIf { it in variants }
            ?: baseGlyph
        return preferred.takeIf { isSupported(isGlyphSupported, it) } ?: baseGlyph
    }

    fun resolveDisplayGlyphForRaw(
        rawGlyph: String,
        skinTonePrefs: Map<String, String>,
        isGlyphSupported: (String) -> Boolean = { true }
    ): String {
        // The prediction path usually has no preference for this specific glyph. Do not
        // open the panel resource for every prediction just because another emoji has one.
        if (rawGlyph !in skinTonePrefs) return rawGlyph
        val item = emojiIndex.byGlyph[rawGlyph] ?: return rawGlyph
        return resolveDisplayGlyph(item, skinTonePrefs, isGlyphSupported)
    }

    fun resolveBaseGlyph(glyph: String): String? {
        val index = emojiIndex
        return index.variantToBase[glyph]
            ?: index.byGlyph[glyph]?.takeIf { it.skinVariants.isNotEmpty() }?.glyph
    }

    fun searchEmojis(query: String): List<EmojiItem> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return emojiIndex.all.filter { item ->
            item.glyph.contains(q, ignoreCase = true) ||
                item.keywords.contains(q, ignoreCase = true)
        }
    }

    /** Filters only base glyphs for the ordinary Emoji grid; variants are checked on demand. */
    fun filterSupportedEmojis(
        items: List<EmojiItem>,
        hasGlyph: (String) -> Boolean
    ): List<EmojiItem> {
        return items.filter { item ->
            isSupported(hasGlyph, baseGlyphFor(item))
        }
    }

    /**
     * Resolves the long-press row only when it is opened. The yellow/base glyph is explicit even
     * though the TSV variant column intentionally omits it.
     */
    fun filterSupportedEmojiVariants(
        item: EmojiItem,
        hasGlyph: (String) -> Boolean
    ): List<String> {
        val baseGlyph = baseGlyphFor(item)
        val catalogItem = emojiIndex.byGlyph[baseGlyph]
        val variants = if (item.skinVariants.isNotEmpty()) {
            item.skinVariants
        } else {
            catalogItem?.skinVariants.orEmpty()
        }
        return (listOf(baseGlyph) + variants)
            .distinct()
            .filter { variant -> isSupported(hasGlyph, variant) }
    }
}
