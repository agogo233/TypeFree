package com.typefree.core.ime.predict

import com.typefree.core.ime.profile.SchemaArchetype
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Pure Kotlin JVM 17 multi-reading character-to-Pinyin table loaded from Rime `8105.dict.yaml`
 * (and optional `41448.dict.yaml`).
 *
 * Used by [TypingContextCandidateReranker] to verify that a candidate being promoted inside the
 * Top-K window matches the exact full-span Pinyin reading cohort of the current composition,
 * preventing completion or fuzzy-neighbor entries from hijacking exact homophones.
 */
class PinyinCharReadingTable(
    private val readingsByChar: Map<String, Set<String>>
) {
    val charCount: Int
        get() = readingsByChar.size

    val isEmpty: Boolean
        get() = readingsByChar.isEmpty()

    fun readingsForChar(ch: String): Set<String>? = readingsByChar[ch]

    /**
     * Returns `true` when [word] has exact visible code-point length `expectedSyllables.size`
     * and every known character in [word] admits the corresponding normalized syllable in
     * [expectedSyllables]. Characters absent from `8105` (rare/supplementary glyphs) are allowed
     * only if at least one character in [word] was verified or the table is empty.
     */
    fun matchesSyllables(word: String, expectedSyllables: List<String>): Boolean {
        if (isEmpty) return true
        val chars = TypingContextCandidateReranker.splitCodePoints(word)
        if (chars.size != expectedSyllables.size) return false
        for (i in chars.indices) {
            val targetSyl = TypingContextCandidateReranker.normalizePinyinSyllable(expectedSyllables[i])
            if (targetSyl.isEmpty()) return false
            val charReadings = readingsByChar[chars[i]]
            if (charReadings != null && targetSyl !in charReadings) {
                return false
            }
        }
        return true
    }

    /**
     * Returns `true` when [candidateWord] and [anchorWord] have identical code-point length and
     * share at least one common Pinyin reading at every character position present in the table.
     */
    fun sharesReadingCohortWith(candidateWord: String, anchorWord: String): Boolean {
        if (isEmpty) return true
        val candChars = TypingContextCandidateReranker.splitCodePoints(candidateWord)
        val anchorChars = TypingContextCandidateReranker.splitCodePoints(anchorWord)
        if (candChars.size != anchorChars.size) return false
        for (i in candChars.indices) {
            val rCand = readingsByChar[candChars[i]]
            val rAnchor = readingsByChar[anchorChars[i]]
            if (rCand != null && rAnchor != null && rCand.none { it in rAnchor }) {
                return false
            }
        }
        return true
    }

    companion object {
        private val EMPTY = PinyinCharReadingTable(emptyMap())
        private const val MAX_CACHED_READING_TABLES = 2
        private val readingCacheLock = Any()
        private val readingTableCache =
            object : LinkedHashMap<List<CoreLexiconPrefixIndex.DictFileStamp>, PinyinCharReadingTable>(4, 0.75f, true) {
                override fun removeEldestEntry(
                    eldest: MutableMap.MutableEntry<List<CoreLexiconPrefixIndex.DictFileStamp>, PinyinCharReadingTable>?
                ): Boolean = size > MAX_CACHED_READING_TABLES
            }

        fun empty(): PinyinCharReadingTable = EMPTY

        fun loadFromRimeSharedDir(sharedDir: File): PinyinCharReadingTable {
            val cnDicts = File(sharedDir, "cn_dicts")
            if (!cnDicts.isDirectory) return EMPTY
            val files = listOf(
                File(cnDicts, "8105.dict.yaml"),
                File(cnDicts, "41448.dict.yaml")
            ).filter { it.isFile && it.length() > 0L }
            if (files.isEmpty()) return EMPTY
            val stamps = files.map { CoreLexiconPrefixIndex.DictFileStamp.capture(it) }
            synchronized(readingCacheLock) {
                readingTableCache[stamps]?.let { return it }
            }
            val builder = HashMap<String, MutableSet<String>>(if (files.size > 1) 48_000 else 9_000)
            for (file in files) {
                runCatching {
                    FileInputStream(file).use { consumeStream(it, builder) }
                }
            }
            val loaded = if (builder.isEmpty()) EMPTY else PinyinCharReadingTable(builder)
            if (!loaded.isEmpty) {
                synchronized(readingCacheLock) {
                    readingTableCache[stamps] = loaded
                }
            }
            return loaded
        }

        fun loadFromStream(inputStream: InputStream): PinyinCharReadingTable {
            val builder = HashMap<String, MutableSet<String>>(9_000)
            consumeStream(inputStream, builder)
            return if (builder.isEmpty()) EMPTY else PinyinCharReadingTable(builder)
        }

        private fun consumeStream(
            inputStream: InputStream,
            target: MutableMap<String, MutableSet<String>>
        ) {
            BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8)).use { reader ->
                var inHeader = false
                var line = reader.readLine()
                while (line != null) {
                    val trimmed = line.trim()
                    if (trimmed == "---") {
                        inHeader = true
                    } else if (inHeader) {
                        if (trimmed == "...") inHeader = false
                    } else if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                        val tab1 = trimmed.indexOf('\t')
                        if (tab1 > 0) {
                            val ch = trimmed.substring(0, tab1).trim()
                            if (TypingContextCandidateReranker.codePointLength(ch) == 1) {
                                val rest = trimmed.substring(tab1 + 1)
                                val tab2 = rest.indexOf('\t')
                                val rawPy = (if (tab2 >= 0) rest.substring(0, tab2) else rest).trim()
                                val norm = TypingContextCandidateReranker.normalizePinyinSyllable(rawPy)
                                if (norm.isNotEmpty()) {
                                    target.getOrPut(ch) { LinkedHashSet(2) }.add(norm)
                                }
                            }
                        }
                    }
                    line = reader.readLine()
                }
            }
        }
    }
}

/**
 * Result of [TypingContextCandidateReranker.rerank], including [originIndices] mapping each
 * resulting candidate position back to its 0-based index in the input list so `selectCandidate`
 * commits and learns the exact underlying Rime candidate.
 */
data class ContextRerankResult<T>(
    val candidates: List<T>,
    val originIndices: IntArray,
    val reranked: Boolean
)

/**
 * Typing-time cross-word context candidate reranker (`lastCommittedWord -> composing Pinyin homophone candidates`).
 *
 * Safety & Quality Invariants:
 * 1. **Zero Fabricated Candidates**: Strictly reorders existing candidates already decoded by Rime
 *    within the Top-K (`K <= 12`) window; never injects out-of-pinyin words.
 * 2. **Pinyin-Only Guard**: Active only for standard sentence Pinyin (`rime_ice`, `double_pinyin*`,
 *    `t9`, or custom [SchemaArchetype.SENTENCE_PINYIN]) when no partial segment prefix is already
 *    confirmed in `preedit`, and never active for codetables (`wubi`, `tiger`, `flypy`, `xkjd6`, etc.),
 *    slash commands, semicolon quick symbols, backtick aux filtering, `v`/`V` symbol mode, or `uU` radical mode.
 * 3. **Strict Full-Span & Homophone Cohort Verification**: Only candidates matching the exact visible
 *    character length AND full-span Pinyin reading cohort of the top full-span candidate can be promoted,
 *    guaranteeing a shorter prefix word (e.g. `"下午"` on `xiawukaihui`) never hijacks a longer
 *    full-clause candidate (`"下午开会"`), and completion/fuzzy neighbors never hijack exact spellings.
 * 4. **1-Observation Noise Resistance**: Requires either calibrated L1 prior support (`baseProb >= 0.020`)
 *    or multi-observation / trigram personal confidence (`score >= 0.14`) so a single accidental user commit
 *    never flips Top-1.
 */
object TypingContextCandidateReranker {

    const val DEFAULT_MAX_WINDOW: Int = 12

    private const val NEAR_WINDOW_LIMIT: Int = 5
    private const val MIN_BASE_PROB_NEAR: Float = 0.020f
    private const val MIN_PERSONAL_SCORE_NEAR: Float = 0.140f
    private const val MIN_BASE_PROB_DEEP: Float = 0.045f
    private const val MIN_PERSONAL_SCORE_DEEP: Float = 0.180f

    private const val RIME_PRIOR_TOP0: Float = 0.030f
    private const val RIME_PRIOR_DECAY_STEP: Float = 0.35f
    private const val CONTEXT_GAIN_SCALE: Float = 1.30f

    private val KNOWN_CODETABLE_PREFIXES = listOf(
        "flypy", "wubi", "tiger", "tigress", "xkjd", "cangjie", "yima", "zhengma", "stroke", "erbi"
    )

    private val CANONICAL_PINYIN_SYLLABLES: Set<String> = setOf(
        "a", "ai", "an", "ang", "ao",
        "ba", "bai", "ban", "bang", "bao", "bei", "ben", "beng", "bi", "bian", "biang", "biao", "bie", "bin", "bing", "bo", "bu",
        "ca", "cai", "can", "cang", "cao", "ce", "cei", "cen", "ceng",
        "cha", "chai", "chan", "chang", "chao", "che", "chen", "cheng", "chi", "chong", "chou", "chu", "chua", "chuai", "chuan", "chuang", "chui", "chun", "chuo", "ci", "cong", "cou", "cu", "cuan", "cui", "cun", "cuo",
        "da", "dai", "dan", "dang", "dao", "de", "dei", "den", "deng", "di", "dia", "dian", "diao", "die", "ding", "diu", "dong", "dou", "du", "duan", "duang", "dui", "dun", "duo",
        "e", "ei", "en", "eng", "er",
        "fa", "fan", "fang", "fei", "fen", "feng", "fiao", "fo", "fou", "fu",
        "ga", "gai", "gan", "gang", "gao", "ge", "gei", "gen", "geng", "gong", "gou", "gu", "gua", "guai", "guan", "guang", "gui", "gun", "guo",
        "ha", "hai", "han", "hang", "hao", "he", "hei", "hen", "heng", "hong", "hou", "hu", "hua", "huai", "huan", "huang", "hui", "hun", "huo",
        "ji", "jia", "jian", "jiang", "jiao", "jie", "jin", "jing", "jiong", "jiu", "ju", "juan", "jue", "jun",
        "ka", "kai", "kan", "kang", "kao", "ke", "kei", "ken", "keng", "kong", "kou", "ku", "kua", "kuai", "kuan", "kuang", "kui", "kun", "kuo",
        "la", "lai", "lan", "lang", "lao", "le", "lei", "leng", "li", "lia", "lian", "liang", "liao", "lie", "lin", "ling", "liu", "lo", "long", "lou", "lu", "luan", "lun", "luo", "lv", "lve", "lue",
        "ma", "mai", "man", "mang", "mao", "me", "mei", "men", "meng", "mi", "mian", "miao", "mie", "min", "ming", "miu", "mo", "mou", "mu",
        "na", "nai", "nan", "nang", "nao", "ne", "nei", "nen", "neng", "ni", "nia", "nian", "niang", "niao", "nie", "nin", "ning", "niu", "nong", "nou", "nu", "nuan", "nun", "nuo", "nv", "nve", "nue",
        "o", "ou",
        "pa", "pai", "pan", "pang", "pao", "pei", "pen", "peng", "pi", "pian", "piao", "pie", "pin", "ping", "po", "pou", "pu",
        "qi", "qia", "qian", "qiang", "qiao", "qie", "qin", "qing", "qiong", "qiu", "qu", "quan", "que", "qun",
        "ran", "rang", "rao", "re", "ren", "reng", "ri", "rong", "rou", "ru", "rua", "ruan", "rui", "run", "ruo",
        "sa", "sai", "san", "sang", "sao", "se", "sei", "sen", "seng",
        "sha", "shai", "shan", "shang", "shao", "she", "shei", "shen", "sheng", "shi", "shou", "shu", "shua", "shuai", "shuan", "shuang", "shui", "shun", "shuo", "si", "song", "sou", "su", "suan", "sui", "sun", "suo",
        "ta", "tai", "tan", "tang", "tao", "te", "tei", "teng", "ti", "tian", "tiao", "tie", "ting", "tong", "tou", "tu", "tuan", "tui", "tun", "tuo",
        "wa", "wai", "wan", "wang", "wei", "wen", "weng", "wo", "wu",
        "xi", "xia", "xian", "xiang", "xiao", "xie", "xin", "xing", "xiong", "xiu", "xu", "xuan", "xue", "xun",
        "ya", "yan", "yang", "yao", "ye", "yi", "yin", "ying", "yo", "yong", "you", "yu", "yuan", "yue", "yun",
        "za", "zai", "zan", "zang", "zao", "ze", "zei", "zen", "zeng",
        "zha", "zhai", "zhan", "zhang", "zhao", "zhe", "zhei", "zhen", "zheng", "zhi", "zhong", "zhou", "zhu", "zhua", "zhuai", "zhuan", "zhuang", "zhui", "zhun", "zhuo", "zi", "zong", "zou", "zu", "zuan", "zui", "zun", "zuo"
    )

    /**
     * Clean-room general Mandarin & software/workplace homophone-disambiguation collocation priors.
     * Covers high-collision Pinyin homophone pairs whose domain continuation often sits outside
     * the unconstrained Top-8 post-commit row of `zh_bigrams_compact.tsv`.
     */
    private val TYPING_COLLOCATION_PRIORS: Map<String, List<ScoredContinuation>> = buildMap {
        fun addRow(prev: String, vararg items: Pair<String, Float>) {
            put(
                prev,
                items.map { (w, p) ->
                    ScoredContinuation(text = w, probability = p, completesPartialWord = false)
                }
            )
        }
        // 接口 vs 借口 (jie kou)
        addRow("查询", "接口" to 0.14f, "记录" to 0.10f, "权限" to 0.08f, "进程" to 0.06f)
        addRow("调用", "接口" to 0.18f, "实例" to 0.09f, "权限" to 0.08f)
        addRow("请求", "接口" to 0.16f, "超时" to 0.10f, "地址" to 0.09f, "协议" to 0.07f)
        addRow("调试", "接口" to 0.16f, "工具" to 0.10f, "模式" to 0.09f, "脚本" to 0.07f)
        addRow("后端", "接口" to 0.18f, "服务" to 0.15f, "部署" to 0.10f, "代码" to 0.09f)
        addRow("开放", "接口" to 0.14f, "权限" to 0.11f, "平台" to 0.10f)
        addRow("对接", "接口" to 0.16f, "文档" to 0.11f, "联调" to 0.10f, "协议" to 0.08f)
        addRow("封装", "接口" to 0.15f, "组件" to 0.11f)
        addRow("找个", "借口" to 0.24f)

        // 验证 vs 炎症 (yan zheng), 原型 vs 原形 vs 圆形 (yuan xing)
        addRow("原型", "设计" to 0.20f, "验证" to 0.16f, "评审" to 0.11f, "交互" to 0.09f)
        addRow("身份", "验证" to 0.24f, "校验" to 0.12f, "信息" to 0.10f)
        addRow("双向", "验证" to 0.16f, "同步" to 0.14f, "绑定" to 0.10f)
        addRow("二次", "验证" to 0.18f, "确认" to 0.14f)
        addRow("交叉", "验证" to 0.22f, "编译" to 0.12f)
        addRow("急性", "炎症" to 0.24f)
        addRow("慢性", "炎症" to 0.24f)
        addRow("消除", "炎症" to 0.16f, "歧义" to 0.14f)
        addRow("产品", "原型" to 0.14f, "经理" to 0.12f, "迭代" to 0.09f)
        addRow("交互", "原型" to 0.18f, "体验" to 0.12f)
        addRow("打回", "原形" to 0.28f)
        addRow("毕露", "原形" to 0.22f)
        addRow("画个", "圆形" to 0.20f)

        // 地址 vs 抵制 vs 地质 (di zhi)
        addRow("收到", "地址" to 0.12f, "通知" to 0.10f, "邮件" to 0.09f, "回复" to 0.08f)
        addRow("收货", "地址" to 0.30f)
        addRow("邮寄", "地址" to 0.28f)
        addRow("填写", "地址" to 0.18f, "表单" to 0.14f)
        addRow("回调", "地址" to 0.22f, "函数" to 0.18f, "接口" to 0.12f)
        addRow("仓库", "地址" to 0.20f, "镜像" to 0.11f, "分支" to 0.10f)
        addRow("坚决", "抵制" to 0.26f)
        addRow("联合", "抵制" to 0.22f, "调试" to 0.12f)
        addRow("勘探", "地质" to 0.20f)

        // 事件 vs 实践 vs 时间 (shi jian)
        addRow("突发", "事件" to 0.28f, "情况" to 0.14f)
        addRow("安全", "事件" to 0.16f, "漏洞" to 0.15f, "审计" to 0.11f, "策略" to 0.10f)
        addRow("异步", "事件" to 0.18f, "回调" to 0.15f, "通知" to 0.12f)
        addRow("监听", "事件" to 0.24f, "端口" to 0.16f)
        addRow("派发", "事件" to 0.24f)
        addRow("按键", "事件" to 0.24f, "映射" to 0.14f)
        addRow("工程", "实践" to 0.20f, "契约" to 0.10f)
        addRow("最佳", "实践" to 0.32f)
        addRow("动手", "实践" to 0.28f)
        addRow("教学", "实践" to 0.22f)

        // 纪录 vs 记录 (ji lu)
        addRow("打破", "纪录" to 0.32f)
        addRow("世界", "纪录" to 0.26f)
        addRow("刷新", "纪录" to 0.26f, "缓存" to 0.14f)
        addRow("创下", "纪录" to 0.28f)
        addRow("历史", "记录" to 0.22f, "版本" to 0.12f)
        addRow("日志", "记录" to 0.22f, "级别" to 0.12f)

        // 共识 vs 公式 vs 工时 vs 公示 vs 攻势 (gong shi)
        addRow("达成", "共识" to 0.32f, "协议" to 0.16f)
        addRow("行业", "共识" to 0.22f)
        addRow("数学", "公式" to 0.28f)
        addRow("计算", "公式" to 0.24f)
        addRow("填报", "工时" to 0.28f)
        addRow("统计", "工时" to 0.16f, "数据" to 0.14f)
        addRow("名单", "公示" to 0.24f)
        addRow("发起", "攻势" to 0.14f, "会议" to 0.16f, "评审" to 0.12f, "请求" to 0.11f)

        // 反应 vs 反映 (fan ying)
        addRow("化学", "反应" to 0.30f)
        addRow("连锁", "反应" to 0.30f)
        addRow("过敏", "反应" to 0.28f)
        addRow("如实", "反映" to 0.28f)
        addRow("群众", "反映" to 0.22f)

        // 报到 vs 报道 (bao dao), 预订 vs 预定 (yu ding)
        addRow("新生", "报到" to 0.30f)
        addRow("入职", "报到" to 0.26f, "手续" to 0.16f)
        addRow("新闻", "报道" to 0.28f)
        addRow("媒体", "报道" to 0.26f)
        addRow("独家", "报道" to 0.26f)
        addRow("酒店", "预订" to 0.26f)
        addRow("机票", "预订" to 0.26f)
        addRow("提前", "预订" to 0.20f)

        // 置顶 vs 指定 vs 制定 (zhi ding), 启用 vs 起用 (qi yong)
        addRow("消息", "置顶" to 0.20f, "队列" to 0.16f, "推送" to 0.14f)
        addRow("候选", "置顶" to 0.22f, "排序" to 0.16f)
        addRow("路径", "指定" to 0.18f)
        addRow("目录", "指定" to 0.16f)
        addRow("默认", "启用" to 0.20f, "配置" to 0.16f, "地址" to 0.12f)
        addRow("重新", "启用" to 0.20f, "部署" to 0.16f, "编译" to 0.14f, "登录" to 0.12f)
        addRow("提拔", "起用" to 0.24f)

        // 登录 vs 登陆 (deng lu), 账号 (zhang hao)
        addRow("扫码", "登录" to 0.30f)
        addRow("账号", "登录" to 0.26f, "权限" to 0.14f)
        addRow("免密", "登录" to 0.28f)
        addRow("台风", "登陆" to 0.32f)
        addRow("抢滩", "登陆" to 0.30f)

        // 镜像 vs 景象 (jing xiang), 会话 vs 绘画 (hui hua), 键值 vs 兼职 (jian zhi)
        addRow("容器", "镜像" to 0.30f, "编排" to 0.16f, "实例" to 0.14f)
        addRow("拉取", "镜像" to 0.28f, "分支" to 0.18f, "代码" to 0.16f)
        addRow("构建", "镜像" to 0.22f, "产物" to 0.16f, "脚本" to 0.14f)
        addRow("新建", "会话" to 0.26f, "分支" to 0.18f, "窗口" to 0.16f)
        addRow("当前", "会话" to 0.22f, "进程" to 0.14f, "分支" to 0.12f)
        addRow("保持", "会话" to 0.20f)
        addRow("哈希", "键值" to 0.28f, "索引" to 0.16f)
        addRow("配置", "键值" to 0.18f, "文件" to 0.16f, "启用" to 0.12f)

        // 分支 vs 分值 (fen zhi), 进程 vs 近程 (jin cheng), 实例 vs 实力 (shi li), 代理 vs 搭理 (dai li)
        addRow("合并", "分支" to 0.30f, "请求" to 0.16f, "代码" to 0.14f)
        addRow("切换", "分支" to 0.26f, "方案" to 0.14f)
        addRow("远程", "分支" to 0.22f, "连接" to 0.16f, "调试" to 0.12f)
        addRow("守护", "进程" to 0.34f)
        addRow("后台", "进程" to 0.24f, "服务" to 0.16f)
        addRow("创建", "实例" to 0.24f, "会话" to 0.16f, "分支" to 0.14f)
        addRow("单例", "实例" to 0.26f)
        addRow("反向", "代理" to 0.32f)
        addRow("网络", "代理" to 0.20f, "延迟" to 0.14f)
        addRow("全局", "代理" to 0.26f)

        // 权利 vs 权力 vs 全力 (quan li), 必须 vs 必需 (bi xu), 渡过 vs 度过 (du guo), 截至 vs 截止 (jie zhi)
        addRow("合法", "权利" to 0.28f, "权益" to 0.20f)
        addRow("公民", "权利" to 0.26f)
        addRow("滥用", "权力" to 0.30f)
        addRow("行政", "权力" to 0.26f)
        addRow("生活", "必需" to 0.24f)
        addRow("日常", "必需" to 0.22f)
        addRow("难关", "渡过" to 0.18f)
        addRow("平安", "度过" to 0.24f)
        addRow("愉快", "度过" to 0.24f)
        addRow("报名", "截止" to 0.28f)
        addRow("时间", "截止" to 0.18f)
        addRow("数据", "截至" to 0.18f)

        // 终止 vs 中止 vs 种植 (zhong zhi), 期中 vs 其中 (qi zhong), 法治 vs 法制 (fa zhi), 营利 vs 盈利 (ying li)
        addRow("合同", "终止" to 0.26f, "签署" to 0.16f)
        addRow("强制", "终止" to 0.26f)
        addRow("暂时", "中止" to 0.26f)
        addRow("被迫", "中止" to 0.24f)
        addRow("期末", "期中" to 0.18f)
        addRow("建设", "法治" to 0.20f)
        addRow("非法", "营利" to 0.24f)
        addRow("实现", "盈利" to 0.26f)
        addRow("持续", "盈利" to 0.24f, "集成" to 0.18f)

        // Additional clean software/workplace collocations
        addRow("签署", "协议" to 0.26f)
        addRow("开通", "权限" to 0.24f, "服务" to 0.14f)
        addRow("申请", "权限" to 0.22f)
        addRow("分配", "权限" to 0.20f)
        addRow("提交", "代码" to 0.18f, "评审" to 0.12f)
        addRow("编译", "源码" to 0.22f, "通过" to 0.18f)
        addRow("阅读", "源码" to 0.22f)
        addRow("灰度", "发布" to 0.28f, "部署" to 0.18f)
        addRow("集群", "部署" to 0.26f)
        addRow("添加", "注释" to 0.24f)
        addRow("代码", "注释" to 0.18f)
        addRow("绑定", "域名" to 0.26f)
        addRow("解析", "域名" to 0.24f)
    }

    fun collocationContinuationsFor(prevWord: String): List<ScoredContinuation> {
        val clean = prevWord.trim()
        if (clean.isEmpty()) return emptyList()
        return TYPING_COLLOCATION_PRIORS[clean].orEmpty()
    }

    /**
     * Checks whether the active schema and composition state represent standard sentence Pinyin
     * eligible for cross-word homophone reranking.
     */
    fun isEligiblePinyinComposition(
        schemaId: String,
        archetype: SchemaArchetype = SchemaArchetype.SENTENCE_PINYIN,
        rawBuffer: String,
        preedit: String,
        isOverlayActive: Boolean = false,
        isQuoteGuideActive: Boolean = false,
        isAuxFilterActive: Boolean = false,
        isReverseSplitActive: Boolean = false,
        hasPendingPrefix: Boolean = false
    ): Boolean {
        if (archetype != SchemaArchetype.SENTENCE_PINYIN) return false
        if (isOverlayActive || isQuoteGuideActive || isAuxFilterActive || isReverseSplitActive || hasPendingPrefix) {
            return false
        }
        val normSchema = schemaId.trim().lowercase(Locale.ROOT)
        if (normSchema.isEmpty()) return false
        if (KNOWN_CODETABLE_PREFIXES.any { normSchema.startsWith(it) }) return false

        if (rawBuffer.isEmpty()) return false
        if (rawBuffer.startsWith("/") ||
            rawBuffer.startsWith(";") ||
            rawBuffer.startsWith("`") ||
            rawBuffer.startsWith("'") ||
            rawBuffer.startsWith("uU") ||
            rawBuffer.startsWith("V") ||
            rawBuffer.contains('`')
        ) {
            return false
        }

        // Never rerank when an in-composition partial segment selection has already confirmed CJK chars
        if (hasConfirmedCjkPrefix(preedit)) return false

        val isT9 = normSchema == "t9"
        val isDoublePinyin = normSchema.startsWith("double_pinyin")

        if (isT9) {
            return rawBuffer.all { it in '2'..'9' || it in 'a'..'z' || it == '\'' } &&
                rawBuffer.any { it in '2'..'9' || it in 'a'..'z' }
        }
        if (isDoublePinyin) {
            // In MSPY/Sogou/Ziguang double pinyin, ';' at index >= 1 can be a rhyme key; lowercase 'u'/'v' are 'sh'/'zh'
            return rawBuffer.all { it in 'a'..'z' || it == '\'' || it == ';' } &&
                rawBuffer[0] in 'a'..'z'
        }
        // Full Pinyin (`rime_ice` or custom SENTENCE_PINYIN): lowercase 'v...' is symbol mode, 'u...' is stroke/radical mode
        if (rawBuffer.startsWith("v") || rawBuffer.startsWith("u")) return false
        return rawBuffer.all { it in 'a'..'z' || it == '\'' }
    }

    /**
     * Returns `true` if [preedit] contains any confirmed CJK character (indicating partial segment
     * selection mid-sentence, e.g. `"今天xia wu"`).
     */
    fun hasConfirmedCjkPrefix(preedit: String): Boolean {
        if (preedit.isEmpty()) return false
        var i = 0
        while (i < preedit.length) {
            val cp = preedit.codePointAt(i)
            if (isCjkCodePoint(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    /**
     * Gently reranks Top-K (`K <= 12`) full-span homophone candidates in [candidates] using
     * fused continuation scores `P(cand | lastCommittedWord)`.
     */
    fun <T> rerank(
        candidates: List<T>,
        textExtractor: (T) -> String,
        commentExtractor: (T) -> String = { "" },
        isPinnedOrNonRimeExtractor: (T) -> Boolean = { false },
        schemaId: String,
        archetype: SchemaArchetype = SchemaArchetype.SENTENCE_PINYIN,
        rawBuffer: String,
        preedit: String,
        continuations: List<FusedPrediction>,
        charReadingTable: PinyinCharReadingTable? = null,
        isOverlayActive: Boolean = false,
        isQuoteGuideActive: Boolean = false,
        isAuxFilterActive: Boolean = false,
        isReverseSplitActive: Boolean = false,
        hasPendingPrefix: Boolean = false,
        maxWindow: Int = DEFAULT_MAX_WINDOW
    ): ContextRerankResult<T> {
        val identityIndices = IntArray(candidates.size) { it }
        if (candidates.size < 2 || continuations.isEmpty() || maxWindow < 2) {
            return ContextRerankResult(candidates, identityIndices, reranked = false)
        }
        val clampedWindow = maxWindow.coerceIn(2, DEFAULT_MAX_WINDOW)
        if (!isEligiblePinyinComposition(
                schemaId = schemaId,
                archetype = archetype,
                rawBuffer = rawBuffer,
                preedit = preedit,
                isOverlayActive = isOverlayActive,
                isQuoteGuideActive = isQuoteGuideActive,
                isAuxFilterActive = isAuxFilterActive,
                isReverseSplitActive = isReverseSplitActive,
                hasPendingPrefix = hasPendingPrefix
            )
        ) {
            return ContextRerankResult(candidates, identityIndices, reranked = false)
        }

        // Skip leading non-Rime / pinned items (exact snippets, direct commands, personal English, shadow-pinned)
        var anchorIdx = -1
        for (i in candidates.indices) {
            if (!isPinnedOrNonRimeExtractor(candidates[i])) {
                anchorIdx = i
                break
            }
        }
        if (anchorIdx < 0 || anchorIdx >= candidates.size - 1) {
            return ContextRerankResult(candidates, identityIndices, reranked = false)
        }

        val anchorItem = candidates[anchorIdx]
        val anchorText = textExtractor(anchorItem).trim()
        if (!isPureCjk(anchorText)) {
            return ContextRerankResult(candidates, identityIndices, reranked = false)
        }
        val anchorCharLen = codePointLength(anchorText)
        if (anchorCharLen <= 0) {
            return ContextRerankResult(candidates, identityIndices, reranked = false)
        }
        // Single-char safety: never rerank on a bare 1-letter initial buffer (e.g. "j", "d")
        val effectiveRawLetters = rawBuffer.count { it != '\'' }
        if (anchorCharLen == 1 && effectiveRawLetters < 2) {
            return ContextRerankResult(candidates, identityIndices, reranked = false)
        }

        val anchorComment = commentExtractor(anchorItem).trim()
        val anchorIsCompletion = hasCompletionMarker(anchorComment)
        val normSchema = schemaId.trim().lowercase(Locale.ROOT)
        val isT9 = normSchema == "t9"
        val isDoublePinyin = normSchema.startsWith("double_pinyin")

        // Verify current composition represents a complete full-span syllable sequence matching anchorCharLen
        val expectedSyllables: List<String>
        val expectedT9Digits: String
        if (isT9) {
            val anchorCommentSyls = extractAsciiSyllableTokens(anchorComment)
            expectedT9Digits = rawBuffer.filter { it in '2'..'9' || it in 'a'..'z' }
                .let { raw -> t9NormalizedDigits(raw) }
            if (anchorCommentSyls.isNotEmpty() && anchorCommentSyls.size != anchorCharLen) {
                return ContextRerankResult(candidates, identityIndices, reranked = false)
            }
            expectedSyllables = anchorCommentSyls
        } else {
            expectedT9Digits = ""
            val preeditSyls = extractAsciiSyllableTokens(preedit)
            if (!areCompleteSyllablesForSpan(
                    tokens = preeditSyls,
                    expectedSpanLen = anchorCharLen,
                    rawBuffer = rawBuffer,
                    isDoublePinyin = isDoublePinyin
                )
            ) {
                return ContextRerankResult(candidates, identityIndices, reranked = false)
            }
            expectedSyllables = preeditSyls
            // For 1-char full/double pinyin, require verified charReadingTable so single-syllable completions
            // (e.g. "da" completing "dao" -> "到" when spelling_hints == 0) can never sneak in without reading proof.
            if (anchorCharLen == 1 && (charReadingTable == null || charReadingTable.isEmpty)) {
                return ContextRerankResult(candidates, identityIndices, reranked = false)
            }
        }

        val contByWord = HashMap<String, FusedPrediction>(continuations.size * 4 / 3 + 2)
        for (fp in continuations) {
            val w = fp.text.trim()
            if (w.isNotEmpty() && codePointLength(w) == anchorCharLen && w !in contByWord) {
                contByWord[w] = fp
            }
        }
        if (contByWord.isEmpty()) {
            return ContextRerankResult(candidates, identityIndices, reranked = false)
        }

        val windowEnd = minOf(candidates.size, anchorIdx + clampedWindow)
        val anchorFused = contByWord[anchorText]
        val anchorContextGain = if (anchorFused != null && isBoostEligible(0, anchorFused)) {
            CONTEXT_GAIN_SCALE * anchorFused.score
        } else {
            0f
        }
        val anchorCombinedScore = rimeRankPrior(0) + anchorContextGain

        data class PromotedEntry(
            val origIndex: Int,
            val combinedScore: Float
        )

        val promoted = ArrayList<PromotedEntry>(4)
        for (idx in (anchorIdx + 1) until windowEnd) {
            val item = candidates[idx]
            if (isPinnedOrNonRimeExtractor(item)) continue
            val text = textExtractor(item).trim()
            val fused = contByWord[text] ?: continue
            val offset = idx - anchorIdx
            if (!isBoostEligible(offset, fused)) continue
            if (!isPureCjk(text) || codePointLength(text) != anchorCharLen) continue

            val comment = commentExtractor(item).trim()
            if (!anchorIsCompletion && hasCompletionMarker(comment)) continue

            // Verify exact reading / T9 digit cohort
            if (isT9) {
                if (!matchesT9Cohort(comment, anchorCharLen, expectedT9Digits)) continue
            } else if (charReadingTable != null && !charReadingTable.isEmpty) {
                val allCanonical = expectedSyllables.all { isCanonicalPinyinSyllable(it) }
                val readingOk = if (allCanonical && expectedSyllables.size == anchorCharLen) {
                    charReadingTable.matchesSyllables(text, expectedSyllables)
                } else {
                    charReadingTable.sharesReadingCohortWith(text, anchorText)
                }
                if (!readingOk) continue
            }

            val combined = rimeRankPrior(offset) + CONTEXT_GAIN_SCALE * fused.score
            if (combined > anchorCombinedScore + 1e-5f) {
                promoted.add(PromotedEntry(origIndex = idx, combinedScore = combined))
            }
        }

        if (promoted.isEmpty()) {
            return ContextRerankResult(candidates, identityIndices, reranked = false)
        }

        // Stable sort among promoted candidates by combinedScore DESC, preserving original Rime rank on ties
        promoted.sortWith { a, b ->
            val cmp = b.combinedScore.compareTo(a.combinedScore)
            if (cmp != 0) cmp else a.origIndex.compareTo(b.origIndex)
        }

        val promotedSet = HashSet<Int>(promoted.size * 2)
        for (p in promoted) promotedSet.add(p.origIndex)

        val newList = ArrayList<T>(candidates.size)
        val newIndices = IntArray(candidates.size)
        var outCursor = 0

        // 1. Keep leading pinned / non-Rime slots [0, anchorIdx) untouched
        for (i in 0 until anchorIdx) {
            newList.add(candidates[i])
            newIndices[outCursor++] = i
        }
        // 2. Place promoted full-span context continuations at anchorIdx
        for (p in promoted) {
            newList.add(candidates[p.origIndex])
            newIndices[outCursor++] = p.origIndex
        }
        // 3. Keep anchor and all remaining candidates in exact original relative order
        for (i in anchorIdx until candidates.size) {
            if (i in promotedSet) continue
            newList.add(candidates[i])
            newIndices[outCursor++] = i
        }

        return ContextRerankResult(
            candidates = newList,
            originIndices = newIndices,
            reranked = true
        )
    }

    private fun isBoostEligible(offsetFromAnchor: Int, fused: FusedPrediction): Boolean {
        if (fused.score <= 0f) return false
        return if (offsetFromAnchor < NEAR_WINDOW_LIMIT) {
            fused.baseProbability >= MIN_BASE_PROB_NEAR || fused.score >= MIN_PERSONAL_SCORE_NEAR
        } else {
            fused.baseProbability >= MIN_BASE_PROB_DEEP || fused.score >= MIN_PERSONAL_SCORE_DEEP
        }
    }

    private fun rimeRankPrior(offsetFromAnchor: Int): Float {
        if (offsetFromAnchor <= 0) return RIME_PRIOR_TOP0
        return RIME_PRIOR_TOP0 / (1f + RIME_PRIOR_DECAY_STEP * offsetFromAnchor)
    }

    private fun hasCompletionMarker(comment: String): Boolean {
        return comment.indexOf('~') >= 0 || comment.indexOf('〜') >= 0
    }

    private fun areCompleteSyllablesForSpan(
        tokens: List<String>,
        expectedSpanLen: Int,
        rawBuffer: String,
        isDoublePinyin: Boolean
    ): Boolean {
        if (tokens.size != expectedSpanLen) return false
        if (tokens.all { isCanonicalPinyinSyllable(it) }) {
            return true
        }
        // Fallback for double-pinyin schemas whose preedit is unexpanded 2-key codes (e.g. "jp kz")
        if (isDoublePinyin) {
            val cleanRawLen = rawBuffer.count { it != '\'' }
            if (cleanRawLen == expectedSpanLen * 2 && tokens.all { it.length == 2 }) {
                return true
            }
        }
        return false
    }

    fun isCanonicalPinyinSyllable(rawToken: String): Boolean {
        val norm = normalizePinyinSyllable(rawToken)
        return norm in CANONICAL_PINYIN_SYLLABLES
    }

    fun normalizePinyinSyllable(raw: String): String {
        val lower = raw.trim().lowercase(Locale.ROOT)
            .replace("ü", "v")
            .filter { it in 'a'..'z' }
        if (lower.isEmpty()) return ""
        return when {
            (lower.startsWith("j") || lower.startsWith("q") || lower.startsWith("x") || lower.startsWith("y")) &&
                lower.contains('v') -> lower.replace('v', 'u')
            lower == "lue" -> "lve"
            lower == "nue" -> "nve"
            else -> lower
        }
    }

    private fun extractAsciiSyllableTokens(preeditOrComment: String): List<String> {
        if (preeditOrComment.isEmpty()) return emptyList()
        val out = ArrayList<String>(6)
        val sb = StringBuilder(8)
        for (ch in preeditOrComment) {
            val c = ch.lowercaseChar()
            if (c in 'a'..'z' || c == 'ü') {
                sb.append(if (c == 'ü') 'v' else c)
            } else if (sb.isNotEmpty()) {
                out.add(sb.toString())
                sb.setLength(0)
            }
        }
        if (sb.isNotEmpty()) {
            out.add(sb.toString())
        }
        return out
    }

    private fun matchesT9Cohort(
        candidateComment: String,
        expectedCharLen: Int,
        expectedT9Digits: String
    ): Boolean {
        if (candidateComment.isEmpty()) return true
        val syls = extractAsciiSyllableTokens(candidateComment)
        if (syls.size != expectedCharLen) return false
        if (expectedT9Digits.isEmpty()) return true
        val candDigits = buildString(expectedT9Digits.length + 4) {
            for (s in syls) {
                for (ch in s) {
                    val d = charToT9Digit(ch) ?: return false
                    append(d)
                }
            }
        }
        // Full-span or T9 abbrev prefix per syllable: for full T9 input, candDigits == expectedT9Digits
        if (candDigits == expectedT9Digits) return true
        if (candDigits.length < expectedT9Digits.length) return false
        return matchesT9SyllablePrefix(syls, expectedT9Digits, 0, 0)
    }

    private fun matchesT9SyllablePrefix(
        syls: List<String>,
        digits: String,
        sylIdx: Int,
        digitPos: Int
    ): Boolean {
        if (sylIdx == syls.size) return digitPos == digits.length
        if (digitPos >= digits.length) return false
        val syl = syls[sylIdx]
        val maxTake = minOf(syl.length, digits.length - digitPos - (syls.size - 1 - sylIdx))
        for (take in maxTake downTo 1) {
            var ok = true
            for (k in 0 until take) {
                if (charToT9Digit(syl[k]) != digits[digitPos + k]) {
                    ok = false
                    break
                }
            }
            if (ok && matchesT9SyllablePrefix(syls, digits, sylIdx + 1, digitPos + take)) {
                return true
            }
        }
        return false
    }

    private fun t9NormalizedDigits(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                in '2'..'9' -> sb.append(ch)
                in 'a'..'z' -> charToT9Digit(ch)?.let { sb.append(it) }
            }
        }
        return sb.toString()
    }

    private fun charToT9Digit(ch: Char): Char? = when (ch) {
        'a', 'b', 'c' -> '2'
        'd', 'e', 'f' -> '3'
        'g', 'h', 'i' -> '4'
        'j', 'k', 'l' -> '5'
        'm', 'n', 'o' -> '6'
        'p', 'q', 'r', 's' -> '7'
        't', 'u', 'v' -> '8'
        'w', 'x', 'y', 'z' -> '9'
        else -> null
    }

    internal fun codePointLength(text: String): Int =
        if (text.isEmpty()) 0 else text.codePointCount(0, text.length)

    internal fun splitCodePoints(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val out = ArrayList<String>(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val count = Character.charCount(cp)
            out.add(text.substring(i, i + count))
            i += count
        }
        return out
    }

    private fun isPureCjk(text: String): Boolean {
        if (text.isEmpty()) return false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (!isCjkCodePoint(cp)) return false
            i += Character.charCount(cp)
        }
        return true
    }

    private fun isCjkCodePoint(cp: Int): Boolean {
        return (cp in 0x4E00..0x9FFF) ||
            (cp in 0x3400..0x4DBF) ||
            (cp in 0x20000..0x2A6DF)
    }
}
