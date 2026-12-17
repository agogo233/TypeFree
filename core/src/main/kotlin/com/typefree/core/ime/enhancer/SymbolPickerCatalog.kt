package com.typefree.core.ime.enhancer

import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Locale

data class SymbolPickerItem(
    val glyph: String,
    val label: String,
    val category: String, // "EMOJI" | "SYMBOLS" | "KAOMOJI" | "MATH"
    val keywords: String = "",
    val subCategory: String = ""
)

/**
 * Complete offline searchable Emoji (Unicode 18.0, 1,900+ entries), Kaomoji (72+ entries across
 * 6 moods), and Extended Symbol/Math/Unit/Greek/Numbered catalog (matching Android's
 * `ExpressionCatalog` & `ExtendedSymbols`) powering the desktop Symbol Picker HUD on macOS & Windows.
 */
class SymbolPickerCatalog(
    sharedDir: File? = null
) {
    private val allItems: List<SymbolPickerItem>

    init {
        val built = ArrayList<SymbolPickerItem>(3072)
        val seenBySubGlyph = HashSet<String>(3072)

        fun addItem(item: SymbolPickerItem) {
            if (item.glyph.isBlank()) return
            if (seenBySubGlyph.add("${item.category}|${item.subCategory}|${item.glyph}")) {
                built.add(item)
            }
        }

        // 1. Full Unicode 18.0 Emoji catalog (shared classpath resource with Android ExpressionCatalog)
        val unicode18 = loadUnicode18EmojiResource()
        if (unicode18.isNotEmpty()) {
            unicode18.forEach(::addItem)
        } else {
            CURATED_EMOJI_FALLBACK.forEach(::addItem)
        }

        // 2. Full Kaomoji catalog (6 moods, parity with Android ExpressionCatalog)
        FULL_KAOMOJI.forEach(::addItem)

        // 3. Full Extended Symbols catalog (CN/EN punct, Numbered ①–㊿, Arrows/Shapes, Currency/Special, Greek)
        FULL_EXTENDED_SYMBOLS.forEach(::addItem)

        // 4. Full Math, Units & Greek catalog (Math/Logic/Calculus, SI/Chem Units, Greek)
        FULL_MATH_AND_UNITS.forEach(::addItem)

        // 5. Additive enrichment from Rime's bundled `opencc/emoji.txt` & `symbols_v.yaml` (deduped)
        if (sharedDir != null) {
            loadOpenccEmojiFile(File(sharedDir, "opencc/emoji.txt")).forEach(::addItem)
            loadSymbolsVYaml(File(sharedDir, "symbols_v.yaml")).forEach(::addItem)
        }

        allItems = built
    }

    val totalCount: Int get() = allItems.size

    @JvmOverloads
    fun search(
        category: String = CATEGORY_ALL,
        query: String = "",
        recentGlyphs: List<String> = emptyList(),
        limit: Int = 96,
        subCategory: String = ""
    ): List<SymbolPickerItem> {
        val normCat = category.trim().uppercase(Locale.ROOT).ifBlank { CATEGORY_ALL }
        val normSub = subCategory.trim().uppercase(Locale.ROOT)
        val q = query.trim().lowercase(Locale.ROOT)
        val safeLimit = limit.coerceIn(1, 500)

        if (normCat == CATEGORY_RECENT && q.isEmpty()) {
            val source = if (recentGlyphs.isNotEmpty()) recentGlyphs else DEFAULT_RECENT_EMOJIS
            val byGlyph = allItems.associateBy { it.glyph }
            return source.take(safeLimit).map { g ->
                byGlyph[g] ?: SymbolPickerItem(glyph = g, label = g, category = CATEGORY_EMOJI)
            }
        }

        var pool = when (normCat) {
            CATEGORY_EMOJI, CATEGORY_SYMBOLS, CATEGORY_KAOMOJI, CATEGORY_MATH ->
                allItems.asSequence().filter { it.category == normCat }
            else -> allItems.asSequence()
        }

        // Sub-category filter applies when browsing (empty query); searching spans the entire primary tab
        if (q.isEmpty()) {
            if (normSub.isNotEmpty() && normSub != CATEGORY_ALL) {
                pool = pool.filter { it.subCategory.equals(normSub, ignoreCase = true) }
            } else {
                val seenGlyph = HashSet<String>(512)
                pool = pool.filter { seenGlyph.add("${it.category}|${it.glyph}") }
            }
            return pool.take(safeLimit).toList()
        }

        val exact = ArrayList<SymbolPickerItem>()
        val contains = ArrayList<SymbolPickerItem>()
        val seenMatch = HashSet<String>(256)
        for (item in pool) {
            val labelLower = item.label.lowercase(Locale.ROOT)
            val kwLower = item.keywords.lowercase(Locale.ROOT)
            if (item.glyph == q || labelLower == q) {
                if (seenMatch.add("${item.category}|${item.glyph}")) exact.add(item)
            } else if (labelLower.contains(q) || kwLower.contains(q) || item.glyph.contains(q)) {
                if (seenMatch.add("${item.category}|${item.glyph}")) contains.add(item)
            }
            if (exact.size + contains.size >= safeLimit * 2) break
        }
        return (exact + contains).take(safeLimit)
    }

    companion object {
        const val CATEGORY_RECENT = "RECENT"
        const val CATEGORY_ALL = "ALL"
        const val CATEGORY_EMOJI = "EMOJI"
        const val CATEGORY_SYMBOLS = "SYMBOLS"
        const val CATEGORY_KAOMOJI = "KAOMOJI"
        const val CATEGORY_MATH = "MATH"

        const val EMOJI_RESOURCE_PATH = "/typefree/expression/emoji-18.0.tsv"

        private val YAML_SYMBOLS_LINE = Regex("^\\s*'([^']+)'\\s*:\\s*\\[(.*)]\\s*$")

        private val DEFAULT_RECENT_EMOJIS: List<String> = listOf(
            "😂", "👍", "🙏", "❤️", "😭", "🔥", "🎉", "👀",
            "😊", "😅", "🤔", "👏", "💪", "✨", "🫡", "🤝",
            "🚀", "💡", "✅", "❌", "⚠️", "📌", "📝", "☕"
        )

        private fun loadUnicode18EmojiResource(): List<SymbolPickerItem> {
            val stream = SymbolPickerCatalog::class.java.getResourceAsStream(EMOJI_RESOURCE_PATH)
                ?: return emptyList()
            val out = ArrayList<SymbolPickerItem>(2048)
            runCatching {
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
                    while (true) {
                        val rawLine = reader.readLine() ?: break
                        val line = rawLine.trimEnd('\r')
                        if (line.isBlank() || line.startsWith('#')) continue
                        val fields = line.split('\t', limit = 4)
                        if (fields.size < 3) continue
                        val rawSub = fields[0].trim().uppercase(Locale.ROOT)
                        val subCat = if (rawSub == "SYMBOLS") "EMOJI_SYMBOLS" else rawSub
                        val glyph = fields[1].trim()
                        if (glyph.isEmpty()) continue
                        val keywords = fields[2].trim()
                        val label = extractPrimaryLabel(keywords)
                        out.add(
                            SymbolPickerItem(
                                glyph = glyph,
                                label = label,
                                category = CATEGORY_EMOJI,
                                keywords = keywords,
                                subCategory = subCat
                            )
                        )
                    }
                }
            }
            return out
        }

        private fun extractPrimaryLabel(keywords: String): String {
            if (keywords.isBlank()) return ""
            val tokens = keywords.split(' ').filter { it.isNotBlank() }
            // Prefer first concise Chinese token as friendly hover tooltip, else fallback to first 2 English words
            val firstCjk = tokens.firstOrNull { tok -> tok.any { ch -> Utf8Safety.isCjkCodePoint(ch.code) } }
            if (firstCjk != null) return firstCjk
            return tokens.take(3).joinToString(" ")
        }

        private fun loadOpenccEmojiFile(file: File): List<SymbolPickerItem> {
            if (!file.isFile) return emptyList()
            val keywordsByGlyph = LinkedHashMap<String, MutableList<String>>(1024)
            runCatching {
                file.forEachLine(StandardCharsets.UTF_8) { raw ->
                    val tab = raw.indexOf('\t')
                    if (tab <= 0) return@forEachLine
                    val word = raw.substring(0, tab).trim()
                    if (word.isEmpty()) return@forEachLine
                    val values = raw.substring(tab + 1).trim().split(' ')
                    for (v in values) {
                        val token = v.trim()
                        if (token.isEmpty() || token == word) continue
                        val firstCp = token.codePointAt(0)
                        if (firstCp < 0x2000 || Utf8Safety.isCjkCodePoint(firstCp)) continue
                        val kwList = keywordsByGlyph.getOrPut(token) { ArrayList(4) }
                        if (kwList.size < 8 && word !in kwList) {
                            kwList.add(word)
                        }
                    }
                }
            }
            val out = ArrayList<SymbolPickerItem>(keywordsByGlyph.size)
            for ((glyph, kws) in keywordsByGlyph) {
                out.add(
                    SymbolPickerItem(
                        glyph = glyph,
                        label = kws.firstOrNull().orEmpty(),
                        category = CATEGORY_EMOJI,
                        keywords = kws.joinToString(" "),
                        subCategory = "EMOJI_SYMBOLS"
                    )
                )
            }
            return out
        }

        private fun loadSymbolsVYaml(file: File): List<SymbolPickerItem> {
            if (!file.isFile) return emptyList()
            val out = ArrayList<SymbolPickerItem>(512)
            val categoryByKey = mapOf(
                "vfh" to Triple(CATEGORY_SYMBOLS, "CURRENCY_SPECIAL", "符号 版权 商标"),
                "vdn" to Triple(CATEGORY_SYMBOLS, "CURRENCY_SPECIAL", "键盘 电脑 mac command"),
                "vjt" to Triple(CATEGORY_SYMBOLS, "ARROWS_SHAPES", "箭头 方向 arrow"),
                "vxh" to Triple(CATEGORY_SYMBOLS, "ARROWS_SHAPES", "星号 星星 花朵 star"),
                "vszq" to Triple(CATEGORY_SYMBOLS, "NUMBERED", "圆数字 序号 circle"),
                "vlm" to Triple(CATEGORY_SYMBOLS, "NUMBERED", "罗马数字 roman"),
                "vlmd" to Triple(CATEGORY_SYMBOLS, "NUMBERED", "罗马数字 大写 roman"),
                "vtq" to Triple(CATEGORY_SYMBOLS, "CURRENCY_SPECIAL", "天气 太阳 云 雨 雪 weather"),
                "vyy" to Triple(CATEGORY_SYMBOLS, "CURRENCY_SPECIAL", "音乐 音符 music"),
                "vxz" to Triple(CATEGORY_SYMBOLS, "CURRENCY_SPECIAL", "星座 zodiac"),
                "vsx" to Triple(CATEGORY_MATH, "MATH_OPS", "数学 运算 math"),
                "vdw" to Triple(CATEGORY_MATH, "UNITS", "单位 温度 长度 unit"),
                "vhb" to Triple(CATEGORY_SYMBOLS, "CURRENCY_SPECIAL", "货币 金额 人民币 美元 欧元 currency"),
                "vxl" to Triple(CATEGORY_MATH, "GREEK", "希腊字母 小写 greek"),
                "vxld" to Triple(CATEGORY_MATH, "GREEK", "希腊字母 大写 greek"),
                "vfs" to Triple(CATEGORY_MATH, "MATH_OPS", "分数 fraction"),
                "vsb" to Triple(CATEGORY_MATH, "MATH_OPS", "上标 superscript"),
                "vxb" to Triple(CATEGORY_MATH, "MATH_OPS", "下标 subscript")
            )
            runCatching {
                file.forEachLine(StandardCharsets.UTF_8) { line ->
                    val m = YAML_SYMBOLS_LINE.matchEntire(line) ?: return@forEachLine
                    val key = m.groupValues[1]
                    val meta = categoryByKey[key] ?: return@forEachLine
                    val rawList = m.groupValues[2]
                    val items = rawList.split(',').map { it.trim().removeSurrounding("\"").removeSurrounding("'") }
                    for (sym in items) {
                        if (sym.isEmpty() || sym.length > 6) continue
                        out.add(
                            SymbolPickerItem(
                                glyph = sym,
                                label = key,
                                category = meta.first,
                                keywords = "${meta.third} $key",
                                subCategory = meta.second
                            )
                        )
                    }
                }
            }
            return out
        }

        private fun buildTokens(
            tokens: String,
            category: String,
            subCategory: String,
            keywords: String
        ): List<SymbolPickerItem> =
            tokens.split(' ').filter { it.isNotEmpty() }.map { tok ->
                SymbolPickerItem(
                    glyph = tok,
                    label = tok,
                    category = category,
                    keywords = "$keywords $tok",
                    subCategory = subCategory
                )
            }

        private val CURATED_EMOJI_FALLBACK = listOf(
            SymbolPickerItem("😀", "笑脸", CATEGORY_EMOJI, "开心 微笑 smile happy haha 哈哈", "SMILEYS"),
            SymbolPickerItem("😄", "大笑", CATEGORY_EMOJI, "哈哈 开心 laugh grin haha", "SMILEYS"),
            SymbolPickerItem("😂", "笑哭", CATEGORY_EMOJI, "破涕为笑 哈哈 lol joy xiaoku", "SMILEYS"),
            SymbolPickerItem("👍", "点赞", CATEGORY_EMOJI, "好的 赞 棒 thumbs up ok zan", "GESTURES"),
            SymbolPickerItem("❤️", "红心", CATEGORY_EMOJI, "爱心 喜欢 爱 love heart", "HEARTS_SYMBOLS"),
            SymbolPickerItem("🔥", "火热", CATEGORY_EMOJI, "爆款 热门 厉害 fire hot", "ANIMALS_NATURE"),
            SymbolPickerItem("🚀", "火箭", CATEGORY_EMOJI, "发布 上线 加速 rocket launch", "TRAVEL_PLACES"),
            SymbolPickerItem("💡", "灵感", CATEGORY_EMOJI, "想法 提示 建议 idea tip", "OBJECTS")
        )

        private val FULL_KAOMOJI: List<SymbolPickerItem> = buildList {
            fun addGroup(sub: String, label: String, kw: String, items: List<String>) {
                for (g in items) {
                    add(SymbolPickerItem(g, label, CATEGORY_KAOMOJI, "$label $kw", sub))
                }
            }
            addGroup(
                "HAPPY", "开心", "高兴 笑 happy kaixin 欢呼",
                listOf(
                    "(≧▽≦)", "(◕‿◕✿)", "ヽ(✿ﾟ▽ﾟ)ノ", "(*^▽^*)",
                    "٩(ˊᗜˋ*)و", "(｡･ω･｡)ﾉ♡", "ヾ(≧▽≦*)o", "o(*￣▽￣*)ブ",
                    "(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧", "(☆▽☆)", "ヽ(´▽`)/", "(*≧ω≦)",
                    "ヾ(•ω•`)o"
                )
            )
            addGroup(
                "CUTE", "撒娇", "卖萌 可爱 害羞 cute meng shy haixiu 猫猫",
                listOf(
                    "QwQ", "(*/ω＼*)", "(´,,•ω•,,)♡", "(=・ω・=)",
                    "(｡•̀ᴗ-)✧", "( ˘ ³˘)♥", "(๑´ㅂ`๑)", "(●'◡'●)",
                    "(づ￣ ³￣)づ", "(/▽＼)", "(◍•ᴗ•◍)", "(*ฅ́˘ฅ̀*)♡",
                    "(｡･ω･｡)", "(=^･ω･^=)"
                )
            )
            addGroup(
                "SPEECHLESS", "无语", "摊手 无奈 尴尬 疑惑 shrug wunai speechless",
                listOf(
                    "¯\\_(ツ)_/¯", "(￣_￣|||)", "(눈_눈)", "(-_-メ)",
                    "(；一_一)", "╮(╯▽╰)╭", "(¬_¬\")", "┐(´д`)┌",
                    "(ー_ー)!!", "(￣▽￣\")", "(⊙_⊙;)", "(-_-;)",
                    "(・_・;)", "(⊙_⊙)?"
                )
            )
            addGroup(
                "SAD_HUG", "抱抱", "难过 哭泣 委屈 安慰 拥抱 cry hug baobao qaq",
                listOf(
                    "(｡•́︿•̀｡)", "(つ´ω`)つ", "(っ˘̩╭╮˘̩)っ", "(T_T)",
                    "(╥﹏╥)", "(´；ω；`)", "༼ つ ◕_◕ ༽つ", "(ノへ￣、)",
                    "(｡ŏ﹏ŏ)", "o(╥﹏╥)o", "( ´･･)ﾉ(._.`)", "ಥ_ಥ",
                    "(づ｡◕‿‿◕｡)づ", "QAQ"
                )
            )
            addGroup(
                "ANGRY_SHOCK", "抓狂", "生气 掀桌 震惊 惊讶 angry shock tableflip xianzhuo",
                listOf(
                    "(╯°□°）╯︵ ┻━┻", "(╬▔皿▔)╯", "Σ(っ °Д °;)っ", "(#`O′)",
                    "ヽ(`Д´)ﾉ", "(ﾉꐦ ◎曲◎)ﾉ", "w(ﾟДﾟ)w", "∑(O_O;)",
                    "(°ロ°)!", "(；☉_☉)", "┻━┻ ︵ヽ(`Д´)ﾉ︵ ┻━┻", "(ಠ_ಠ)",
                    "┬─┬ノ( º _ ºノ)"
                )
            )
            addGroup(
                "COOL_CHEER", "装酷", "加油 鼓励 努力 冲鸭 酷 cool cheer fight jiayou",
                listOf(
                    "(๑•̀ㅂ•́)و✧", "(ง •̀_•́)ง", "( •_•)>⌐■-■", "(⌐■_■)",
                    "✧(≖ ◡ ≖✿)", "(￣y▽,￣)╭", "φ(゜▽゜*)♪", "(*•̀ᴗ•́*)و ̑̑",
                    "☆⌒(*＾-゜)v", "( •̀ ω •́ )y", "d(`･∀･)b", "٩(•̤̀ᵕ•̤́๑)ᵒᵏ"
                )
            )
        }

        private val FULL_EXTENDED_SYMBOLS: List<SymbolPickerItem> = buildList {
            // 1. 中文常用标点与成对括号 (COMMON_CN)
            addAll(buildTokens(
                "， 。 ？ ！ 、 ： ； …… —— “” （） 《》 【】 「」 『』 ‘’ · ～ ＠ ＃ ¥ % — … 〔〕 〖〗 〈〉 ﹁﹂ ﹃﹄ ﹙﹚ ﹛﹜ ﹝﹞ ﹏",
                CATEGORY_SYMBOLS, "COMMON_CN", "中文 标点 括号 引号 破折号 省略号 punctuation cn quote"
            ))
            // 2. 英文常用标点 (COMMON_EN)
            addAll(buildTokens(
                ", . ? ! : ; ' \" () [] {} <> / \\ | _ - + = * & ^ % $ # @ ~ ` “” ‘’ «» ‹› ⟨⟩ … – — ·",
                CATEGORY_SYMBOLS, "COMMON_EN", "英文 标点 括号 代码 punctuation en code"
            ))
            // 3. 完整序号 (NUMBERED: ①–㊿, ⑴–⒇, Ⅰ–Ⅻ, ⅰ–ⅻ, 一、–二十、, 甲、–癸、)
            for (range in listOf('①'..'⑳', '㉑'..'㉟', '㊱'..'㊿', '⑴'..'⒇', 'Ⅰ'..'Ⅻ', 'ⅰ'..'ⅻ')) {
                for (ch in range) {
                    val s = ch.toString()
                    add(SymbolPickerItem(s, "序号 $s", CATEGORY_SYMBOLS, "序号 数字 圆数字 罗马数字 numbered circle roman $s", "NUMBERED"))
                }
            }
            addAll(buildTokens(
                "一、 二、 三、 四、 五、 六、 七、 八、 九、 十、 十一、 十二、 十三、 十四、 十五、 十六、 十七、 十八、 十九、 二十、",
                CATEGORY_SYMBOLS, "NUMBERED", "序号 中文序号 条目 numbered"
            ))
            addAll(buildTokens(
                "甲、 乙、 丙、 丁、 戊、 己、 庚、 辛、 壬、 癸、 • ▪ ◦ ※ § № ・",
                CATEGORY_SYMBOLS, "NUMBERED", "天干 序号 项目符号 bullet numbered"
            ))
            // 4. 完整箭头与几何图形 (ARROWS_SHAPES)
            addAll(buildTokens(
                "→ ← ↑ ↓ ↔ ↕ ↗ ↘ ↙ ↖ ⇒ ⇐ ⇔ ➜ ➤ ▶ ◀ ▲ ▼ ★ ☆ ◆ ◇ ✓ ✗ ♥ ♦ ♠ ♣ ● " +
                    "↩ ↪ ↺ ↻ ↶ ↷ ↰ ↱ ↲ ↳ ↢ ↣ ↤ ↦ ↫ ↬ ↭ ↮ ↯ ↝ ↜ ↞ ↠ ⇄ ⇆ ⇇ ⇉ ⇈ ⇊ ⇅ ⇵ ⇠ ⇢ ⇡ ⇣ ⇦ ⇨ ⇧ ⇩ ⇳ " +
                    "⟵ ⟶ ⟷ ⟸ ⟹ ⟺ ⟼ ⟽ ⤴ ⤵ ⤶ ⤷ ○ ◎ ◉ ■ □ ▣ ◈ △ ▽ ✦ ✧ ✩ ✪ ❖ ☑ ☒ ✕ ✖ ✔ ♡ ❤",
                CATEGORY_SYMBOLS, "ARROWS_SHAPES", "箭头 方向 星星 图形 勾选 对号 错号 爱心 arrow star shape check cross jiantou"
            ))
            // 5. 货币、按键与特殊符号 (CURRENCY_SPECIAL)
            addAll(listOf(
                SymbolPickerItem("⌘", "Command", CATEGORY_SYMBOLS, "苹果 mac cmd 键 keyboard", "CURRENCY_SPECIAL"),
                SymbolPickerItem("⌥", "Option", CATEGORY_SYMBOLS, "alt mac 键 keyboard", "CURRENCY_SPECIAL"),
                SymbolPickerItem("⇧", "Shift", CATEGORY_SYMBOLS, "上档 键 keyboard", "CURRENCY_SPECIAL"),
                SymbolPickerItem("⌃", "Control", CATEGORY_SYMBOLS, "ctrl 键 keyboard", "CURRENCY_SPECIAL"),
                SymbolPickerItem("⏎", "Return", CATEGORY_SYMBOLS, "回车 enter 键 keyboard", "CURRENCY_SPECIAL"),
                SymbolPickerItem("⌫", "Backspace", CATEGORY_SYMBOLS, "退格 删除 键 keyboard", "CURRENCY_SPECIAL")
            ))
            addAll(buildTokens(
                "¥ $ € £ ¢ ₽ ₩ ₹ ₿ © ® ™ ℗ ℠ ♀ ♂ ♫ ♪ ☀ ☁ ☂ ❄ ☎ ✉ ₫ ₴ ₺ ₦ ₱ ₡ ₲ ₵ ₸ ₾ ₭ ₮",
                CATEGORY_SYMBOLS, "CURRENCY_SPECIAL", "货币 人民币 美元 欧元 英镑 版权 商标 天气 音乐 特殊 currency copyright trademark weather music"
            ))
            // 6. 希腊字母 (GREEK)
            for (ch in "ΑΒΓΔΕΖΗΘΙΚΛΜΝΞΟΠΡΣΤΥΦΧΨΩαβγδεζηθικλμνξοπρστυφχψωςϐϵϑϕϖϱϰ") {
                val s = ch.toString()
                add(SymbolPickerItem(s, "希腊字母 $s", CATEGORY_SYMBOLS, "希腊字母 数学 greek alpha beta gamma delta sigma omega pi $s", "GREEK"))
            }
        }

        private val FULL_MATH_AND_UNITS: List<SymbolPickerItem> = buildList {
            // 1. 完整数学、逻辑、集合、微积分与分数 (MATH_OPS)
            addAll(buildTokens(
                "+ - × ÷ = ≠ ≈ ≤ ≥ ± ∞ √ ∑ ∏ ∫ π ° ℃ ℉ ‰ ² ³ ½ ¼ ¾ ∠ ⊥ ∥ ∈ ∉ " +
                    "< > ≪ ≫ ≦ ≧ ≡ ≢ ≅ ≃ ≲ ≳ ∼ ∝ ∣ ∤ " +
                    "∅ ∪ ∩ ⊂ ⊃ ⊆ ⊇ ⊄ ⊅ ⊈ ⊉ ∖ ∁ ∀ ∃ ∄ ¬ ∧ ∨ ⊻ ⊤ ⊢ ⊣ ⊨ ⊭ " +
                    "∂ ∇ ∆ ∬ ∭ ∮ ∯ ∰ ℏ ∗ ⋅ ⋆ ⊗ ⊕ ⊙ ∴ ∵ ∶ ∷ d/dx ∂/∂x Δx Δy " +
                    "ℕ ℤ ℚ ℝ ℂ ∛ ∜ ⅓ ⅔ ⅕ ⅖ ⅗ ⅘ ⅙ ⅚ ⅛ ⅜ ⅝ ⅞ ⌈⌉ ⌊⌋ ⟦⟧ ⟨⟩ ⟪⟫",
                CATEGORY_MATH, "MATH_OPS", "数学 运算 微积分 集合 逻辑 分数 不等号 根号 开方 乘号 除号 正负 无穷 求和 积分 约等于 不等于 小于等于 大于等于 角度 垂直 平行 属于 交集 并集 偏导 因为 所以 math plus minus multiply divide integral sum sqrt fraction"
            ))
            // 2. 完整单位 (UNITS)
            addAll(buildTokens(
                "㎜ ㎝ ㎞ ㎚ ㎛ ㎟ ㎠ ㎡ ㎢ ㎣ ㎤ ㎥ ㎦ ㎍ ㎎ ㎏ ㎖ ㎗ ㍑ ㏄ ㎐ ㎑ ㎒ ㎓ ㎩ ㎪ ㎫ ㎲ ㎳ ㎈ ㎉ ㎃ ㎄ ㎷ ㎸ ㎹ " +
                    "m mm cm km μm nm g kg mg μg L mL μL dL s ms μs min h d Hz kHz MHz GHz Pa kPa MPa bar " +
                    "W kW MW Wh kWh MWh V kV A mA mAh Ω kΩ MΩ N kN J kJ cal kcal mol mmol dB ppm ppb % ‰ ℃ ℉ °C °F K " +
                    "m² m³ cm² cm³ km² km³ m/s km/h m/s² kg/m³ g/cm³ L/min mL/min mg/dL mmHg N·m Pa·s mol/L mmol/L μg/mL μmol/L",
                CATEGORY_MATH, "UNITS", "单位 长度 面积 体积 重量 温度 摄氏度 华氏度 物理 化学 医学 欧姆 伏特 瓦特 焦耳 牛顿 帕斯卡 赫兹 unit wendu celsius watt volt ohm"
            ))
            // 3. 希腊字母 (GREEK in Math tab too for quick scientific access)
            for (ch in "ΑΒΓΔΕΖΗΘΙΚΛΜΝΞΟΠΡΣΤΥΦΧΨΩαβγδεζηθικλμνξοπρστυφχψωςϐϵϑϕϖϱϰ") {
                val s = ch.toString()
                add(SymbolPickerItem(s, "希腊字母 $s", CATEGORY_MATH, "希腊字母 数学 greek alpha beta gamma delta sigma omega pi $s", "GREEK"))
            }
        }
    }
}
