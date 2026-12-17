package com.typefree.core.ime.enhancer

import com.typefree.core.ime.coordinator.SafeSystemTool
import java.util.Locale

data class StarterPhraseTemplate(
    val id: String,
    val code: String,
    val title: String,
    val content: String,
    val voiceTriggers: String = ""
)

data class StarterPresetPack(
    val id: String,
    val titleZh: String,
    val titleEn: String,
    val subtitleZh: String,
    val subtitleEn: String,
    val desktopOnly: Boolean = false,
    val phrases: List<StarterPhraseTemplate> = emptyList(),
    val desktopDirectCommands: List<UserDirectCommand> = emptyList()
) {
    val itemCount: Int
        get() = phrases.size + desktopDirectCommands.size

    val previewCodes: List<String>
        get() {
            val out = LinkedHashSet<String>(itemCount)
            for (phrase in phrases) {
                val norm = StarterPresetCatalog.formatSlashCode(phrase.code)
                if (norm.isNotEmpty()) out.add(norm)
            }
            for (cmd in desktopDirectCommands) {
                val norm = StarterPresetCatalog.formatSlashCode(cmd.code)
                if (norm.isNotEmpty()) out.add(norm)
            }
            return out.toList()
        }
}

/**
 * Pure `:core-oss` catalog of out-of-the-box starter phrase & desktop direct-command packs.
 *
 * Mobile callers MUST pass `includeDesktopOnly = false` so desktop-exclusive packs
 * (`pack_desktop_power`) and desktop-only actions (`OPEN_LOCAL_PATH`, `OPEN_SYSTEM_TOOL`,
 * `LAUNCH_APP`, `EDITOR_ACTION`) are never surfaced in mobile UI or candidate bars.
 */
object StarterPresetCatalog {

    const val PACK_DAILY_OFFICE: String = "pack_daily_office"
    const val PACK_MARKDOWN_CODE: String = "pack_markdown_code"
    const val PACK_DESKTOP_POWER: String = "pack_desktop_power"

    val DESKTOP_ONLY_ACTION_TYPES: Set<DirectCommandActionType> = setOf(
        DirectCommandActionType.OPEN_LOCAL_PATH,
        DirectCommandActionType.OPEN_SYSTEM_TOOL,
        DirectCommandActionType.LAUNCH_APP,
        DirectCommandActionType.EDITOR_ACTION
    )

    private val packs: List<StarterPresetPack> = listOf(
        StarterPresetPack(
            id = PACK_DAILY_OFFICE,
            titleZh = "日常办公与落款",
            titleEn = "Daily Office & Sign-off",
            subtitleZh = "常用邮箱、收件地址、日期落款与会议纪要头，支持动态时间与光标落位",
            subtitleEn = "Email, address template, dated sign-off & meeting notes with dynamic date/cursor",
            desktopOnly = false,
            phrases = listOf(
                StarterPhraseTemplate(
                    id = "starter_office_yx",
                    code = "/yx",
                    title = "常用邮箱",
                    content = "your.name@example.com",
                    voiceTriggers = "插入我的邮箱,发我的邮箱"
                ),
                StarterPhraseTemplate(
                    id = "starter_office_dzh",
                    code = "/dzh",
                    title = "收件地址模板",
                    content = "收件人：{{cursor}}｜电话：138-0000-0000｜地址：请替换为您的常用地址",
                    voiceTriggers = "插入收件地址,发我的收货地址"
                ),
                StarterPhraseTemplate(
                    id = "starter_office_lk",
                    code = "/lk",
                    title = "日期落款",
                    content = "—— {{date:yyyy.MM.dd}} {{time}}",
                    voiceTriggers = "插入日期落款,加个落款"
                ),
                StarterPhraseTemplate(
                    id = "starter_office_hy",
                    code = "/hy",
                    title = "会议纪要头",
                    content = "## {{date}} 会议纪要（{{time}}）\n- 议题：{{cursor}}\n- 结论：",
                    voiceTriggers = "插入会议纪要,新建会议纪要"
                )
            )
        ),
        StarterPresetPack(
            id = PACK_MARKDOWN_CODE,
            titleZh = "括号与代码块光标居中",
            titleEn = "Markdown & Code Blocks",
            subtitleZh = "代码块、剪贴板链接与引用符号包裹，上屏后光标自动停在中间",
            subtitleEn = "Code blocks, clipboard links & quotes with automatic cursor centering",
            desktopOnly = false,
            phrases = listOf(
                StarterPhraseTemplate(
                    id = "starter_md_dm",
                    code = "/dm",
                    title = "代码块包裹",
                    content = "```\n{{cursor}}\n```",
                    voiceTriggers = "插入代码块"
                ),
                StarterPhraseTemplate(
                    id = "starter_md_lj",
                    code = "/lj",
                    title = "Markdown 剪贴板链接",
                    content = "[{{cursor}}]({{clipboard}})",
                    voiceTriggers = "插入剪贴板链接,插入链接模板"
                ),
                StarterPhraseTemplate(
                    id = "starter_md_yh",
                    code = "/yh",
                    title = "引用符号包裹",
                    content = "「{{cursor}}」",
                    voiceTriggers = "插入引号包裹"
                )
            )
        ),
        StarterPresetPack(
            id = PACK_DESKTOP_POWER,
            titleZh = "桌面效率直通车",
            titleEn = "Desktop Quick Actions",
            subtitleZh = "剪贴板一键搜 Google / GitHub 与呼出系统计算器（仅桌面端）",
            subtitleEn = "Search clipboard on Google/GitHub & launch Calculator (desktop only)",
            desktopOnly = true,
            desktopDirectCommands = listOf(
                UserDirectCommand(
                    id = "starter_dc_ss",
                    code = "ss",
                    label = "Google 搜索剪贴板",
                    scope = CommandScope.SLASH_GLOBAL,
                    actionType = DirectCommandActionType.OPEN_URL,
                    payload = "https://www.google.com/search?q={{clipboard}}"
                ),
                UserDirectCommand(
                    id = "starter_dc_gh",
                    code = "gh",
                    label = "GitHub 搜索剪贴板",
                    scope = CommandScope.SLASH_GLOBAL,
                    actionType = DirectCommandActionType.OPEN_URL,
                    payload = "https://github.com/search?q={{clipboard}}"
                ),
                UserDirectCommand(
                    id = "starter_dc_jsq",
                    code = "jsq",
                    label = "打开系统计算器",
                    scope = CommandScope.SLASH_GLOBAL,
                    actionType = DirectCommandActionType.OPEN_SYSTEM_TOOL,
                    systemTool = SafeSystemTool.CALCULATOR
                )
            )
        )
    )

    fun allPacks(includeDesktopOnly: Boolean): List<StarterPresetPack> {
        return if (includeDesktopOnly) {
            packs
        } else {
            packs.filterNot { it.desktopOnly }
        }
    }

    fun findPack(id: String, includeDesktopOnly: Boolean = true): StarterPresetPack? {
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return null
        return allPacks(includeDesktopOnly = includeDesktopOnly).firstOrNull { it.id == cleanId }
    }

    fun isDesktopOnlyActionType(actionType: DirectCommandActionType): Boolean =
        actionType in DESKTOP_ONLY_ACTION_TYPES

    fun isDesktopOnlyCommand(command: UserDirectCommand): Boolean =
        isDesktopOnlyActionType(command.actionType)

    fun filterMobileSafeCommands(commands: List<UserDirectCommand>): List<UserDirectCommand> =
        commands.filterNot { isDesktopOnlyCommand(it) }

    internal fun formatSlashCode(rawCode: String): String {
        val clean = rawCode.trim().trimStart('/', ';', '；').lowercase(Locale.ROOT)
        return if (clean.isEmpty()) "" else "/$clean"
    }
}
