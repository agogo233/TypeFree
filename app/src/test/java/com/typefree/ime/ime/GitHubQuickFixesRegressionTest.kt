package com.typefree.ime.ime

import com.typefree.ime.data.AppSettings
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.i18n.AppStrings
import com.typefree.ime.ui.screens.KeyGestureActionKind
import com.typefree.ime.ui.screens.KeyGestureBindingSpec
import com.typefree.ime.ui.screens.KeyGestureConfigCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class GitHubQuickFixesRegressionTest {

    @Test
    fun issue35_resolveLang_prioritizesExplicitHansAndHantScriptOverRegion() {
        assertEquals(AppLang.ZH_CN, AppStrings.resolveLang("system", Locale.forLanguageTag("zh-Hans-HK")))
        assertEquals(AppLang.ZH_CN, AppStrings.resolveLang("system", Locale.forLanguageTag("zh-Hans-MO")))
        assertEquals(AppLang.ZH_CN, AppStrings.resolveLang("system", Locale.forLanguageTag("zh-Hans-TW")))
        assertEquals(AppLang.ZH_TW, AppStrings.resolveLang("system", Locale.forLanguageTag("zh-Hant-CN")))
        assertEquals(AppLang.ZH_TW, AppStrings.resolveLang("system", Locale.forLanguageTag("zh-HK")))
        assertEquals(AppLang.ZH_TW, AppStrings.resolveLang("system", Locale.forLanguageTag("zh-TW")))
        assertEquals(AppLang.ZH_TW, AppStrings.resolveLang("system", Locale.forLanguageTag("zh-MO")))
        assertEquals(AppLang.ZH_CN, AppStrings.resolveLang("system", Locale.forLanguageTag("zh-CN")))
        assertEquals(AppLang.EN, AppStrings.resolveLang("system", Locale.forLanguageTag("en-US")))
    }

    @Test
    fun issue54_t9SwipeGestureGuard_blocksFastReboundAndDiagonalRollWhileAllowingIntentionalSwipe() {
        val density = 3f // xxhdpi (1dp = 3px)

        // Rapid tap-and-lift rebound during active composing (20dp, 35ms) must NEVER arm swipe-up
        assertFalse(
            T9SwipeGestureGuard.shouldArmVerticalSwipe(
                dxPx = 0f,
                dyPx = -20f * density,
                elapsedMs = 35L,
                density = density,
                isComposing = true,
                isDelimiterKey = false,
                isUpward = true
            )
        )

        // Diagonal thumb transition across neighboring T9 keys (34dp up, 28dp right) must be rejected
        assertFalse(
            T9SwipeGestureGuard.shouldArmVerticalSwipe(
                dxPx = 28f * density,
                dyPx = -34f * density,
                elapsedMs = 100L,
                density = density,
                isComposing = true,
                isDelimiterKey = false,
                isUpward = true
            )
        )

        // Brief bounce just over 32dp under 80ms composing floor must still be rejected
        assertFalse(
            T9SwipeGestureGuard.shouldArmVerticalSwipe(
                dxPx = 2f * density,
                dyPx = -33f * density,
                elapsedMs = 50L,
                density = density,
                isComposing = true,
                isDelimiterKey = false,
                isUpward = true
            )
        )

        // Deliberate composing swipe-up (34dp, 95ms, clean vertical) arms cleanly
        assertTrue(
            T9SwipeGestureGuard.shouldArmVerticalSwipe(
                dxPx = 5f * density,
                dyPx = -34f * density,
                elapsedMs = 95L,
                density = density,
                isComposing = true,
                isDelimiterKey = false,
                isUpward = true
            )
        )

        // Deliberate fast long flick (> 32dp * 1.38 = 44.16dp) arms immediately even at 40ms
        assertTrue(
            T9SwipeGestureGuard.shouldArmVerticalSwipe(
                dxPx = 4f * density,
                dyPx = -46f * density,
                elapsedMs = 40L,
                density = density,
                isComposing = true,
                isDelimiterKey = false,
                isUpward = true
            )
        )

        // Idle state: 19dp micro-slip blocked, 27dp intentional swipe arms
        assertFalse(
            T9SwipeGestureGuard.shouldArmVerticalSwipe(
                dxPx = 0f,
                dyPx = -19f * density,
                elapsedMs = 60L,
                density = density,
                isComposing = false,
                isDelimiterKey = false,
                isUpward = true
            )
        )
        assertTrue(
            T9SwipeGestureGuard.shouldArmVerticalSwipe(
                dxPx = 4f * density,
                dyPx = -27f * density,
                elapsedMs = 60L,
                density = density,
                isComposing = false,
                isDelimiterKey = false,
                isUpward = true
            )
        )
    }

    @Test
    fun issue56And36_englishQwertySwipeUpDefaultsAreAsciiAndEditorDeltaPreservesDynamicBaseline() {
        val enProfile = KeyGestureConfig.defaultProfile(isChinese = false, showNumberRow = false)
        val cnProfile = KeyGestureConfig.defaultProfile(isChinese = true, showNumberRow = false)

        // English swipe-up has zero full-width Chinese punctuation
        val forbiddenFullWidth = setOf(
            '？', '！', '（', '）', '、', '·', '“', '”', '‘', '’',
            '「', '」', '『', '』', '《', '》', '〔', '〕', '…', '—', '¥', '：', '\u3000'
        )
        for (ch in KeyGestureConfig.ALL_QWERTY_KEYS) {
            val up = enProfile.swipeUpMap[ch]
            val lp = enProfile.longPressMap[ch]
            for (binding in listOfNotNull(up, lp)) {
                if (binding.type == KeyGestureActionType.COMMIT_TEXT ||
                    binding.type == KeyGestureActionType.COMMIT_PAIRED
                ) {
                    val combined = binding.text + binding.rightText
                    assertFalse(
                        "English default for key '$ch' must not contain full-width Chinese char: $combined",
                        combined.any { it in forbiddenFullWidth }
                    )
                }
            }
        }

        // Spot-check English swipe-up & Chinese preservation
        assertEquals(":", enProfile.resolveSwipeUp('q')?.text)
        assertEquals("?", enProfile.resolveSwipeUp('w')?.text)
        assertEquals("(", enProfile.resolveSwipeUp('e')?.text)
        assertEquals(")", enProfile.resolveSwipeUp('r')?.text)
        assertEquals("!", enProfile.resolveSwipeUp('a')?.text)
        assertEquals("...", enProfile.resolveSwipeUp('s')?.text)
        assertEquals("…", enProfile.resolveSwipeUp('s')?.compactKeycapBadge())
        assertEquals("/", enProfile.resolveSwipeUp('d')?.text)
        assertEquals(".", enProfile.resolveSwipeUp('g')?.text)
        assertEquals("\"", enProfile.resolveSwipeUp('j')?.text)
        assertEquals("(", enProfile.resolveSwipeUp('k')?.text)

        assertEquals("：“", cnProfile.resolveSwipeUp('q')?.text)
        assertEquals("·", cnProfile.resolveSwipeUp('g')?.text)
        assertEquals("？", cnProfile.resolveSwipeUp('w')?.text)

        // Editor delta in English preview writes ONLY the edited key, leaving untouched keys dynamic
        val enSpec = KeyGestureConfigCodec.fromJsonOrDefault("", isChinese = false)
        assertFalse(KeyGestureConfigCodec.isCustomized(enSpec, isChinese = false))
        assertEquals("?", enSpec.swipeUp['w']?.text)
        assertEquals("$", enSpec.longPress['f']?.text)

        val edited = enSpec.copy(
            swipeUp = enSpec.swipeUp.toMutableMap().apply {
                put('g', KeyGestureBindingSpec(KeyGestureActionKind.COMMIT_TEXT, text = "#"))
            }
        )
        val delta = KeyGestureConfigCodec.toDeltaJson(edited, isChinese = false)
        assertTrue(delta.contains("\"g\""))
        assertFalse("Untouched English keys must not be baked into delta JSON: $delta", delta.contains("\"w\""))
        assertFalse("Untouched English keys must not be baked into delta JSON: $delta", delta.contains("\"f\""))

        // Re-reading that delta under Chinese mode preserves user's custom 'g' while keeping Chinese defaults elsewhere
        val cnRestored = KeyGestureConfigCodec.fromJsonOrDefault(delta, isChinese = true)
        assertEquals("#", cnRestored.swipeUp['g']?.text)
        assertEquals("？", cnRestored.swipeUp['w']?.text)
        assertEquals("¥", cnRestored.longPress['f']?.text)
    }

    @Test
    fun issue31_flypyEnabledPreferenceRemainsIndependentFromRememberedChineseState() {
        val settingsOff = AppSettings(
            rememberLastKeyboardMode = false,
            flypyEnabled = false,
            lastQwertyIsChinese = true
        )
        val resolvedNoMem = ImeLogic.resolveInitialKeyboardMode(settingsOff, isPasswordField = false)
        assertFalse("With memory off & flypyEnabled=false, initial QWERTY mode must be English", resolvedNoMem.isFlypyChineseMode)

        val settingsMemOn = AppSettings(
            rememberLastKeyboardMode = true,
            flypyEnabled = false,
            lastQwertyIsChinese = true
        )
        val resolvedWithMem = ImeLogic.resolveInitialKeyboardMode(settingsMemOn, isPasswordField = false)
        assertTrue("With memory on, remembered lastQwertyIsChinese works even while flypyEnabled stays false", resolvedWithMem.isFlypyChineseMode)
    }
}
