package com.typefree.ime.ime.expression

/** Offline symbol grids. A token is one key, even for multi-character units such as kg/m³. */
internal object ExtendedSymbols {
    private fun symbols(tokens: String) = tokens.split(' ').map { SymbolItem(it) }
    private fun pair(open: String, close: String) =
        SymbolItem(open + close, pairedOpen = open, pairedClose = close)

    val byCategory: Map<SymbolCategory, List<SymbolItem>> = linkedMapOf(
        SymbolCategory.COMMON_CN to buildList {
            addAll(symbols("， 。 ？ ！ 、 ： ； …… ——"))
            addAll(listOf(pair("“", "”"), pair("（", "）"), pair("《", "》"), pair("【", "】"),
                pair("「", "」"), pair("『", "』"), pair("‘", "’")))
            addAll(symbols("· ～"))
            add(SymbolItem("＠", "@")); add(SymbolItem("＃", "#"))
            addAll(symbols("¥ % —"))
            add(SymbolItem("\u3000")) // Ideographic space, not a separator.
            add(SymbolItem("…"))
            addAll(listOf(pair("〔", "〕"), pair("〖", "〗"), pair("〈", "〉"), pair("﹁", "﹂"),
                pair("﹃", "﹄"), pair("﹙", "﹚"), pair("﹛", "﹜"), pair("﹝", "﹞")))
            add(SymbolItem("﹏"))
        },
        SymbolCategory.COMMON_EN to buildList {
            addAll(symbols(", . ? ! : ; ' \""))
            addAll(listOf(pair("(", ")"), pair("[", "]"), pair("{", "}"), pair("<", ">")))
            addAll(symbols("/ \\ | _ - + = * & ^ % $ # @ ~ `"))
            addAll(listOf(pair("“", "”"), pair("‘", "’"), pair("«", "»"), pair("‹", "›"), pair("⟨", "⟩")))
            addAll(symbols("… – — ·"))
        },
        SymbolCategory.MATH to buildList {
            addAll(symbols("+ - × ÷ = ≠ ≈ ≤ ≥ ± ∞ √ ∑ ∏ ∫ π ° ℃ ℉ ‰ ² ³ ½ ¼ ¾ ∠ ⊥ ∥ ∈ ∉"))
            addAll(symbols("< > ≪ ≫ ≦ ≧ ≡ ≢ ≅ ≃ ≲ ≳ ∼ ∝ ∣ ∤"))
            addAll(symbols("∅ ∪ ∩ ⊂ ⊃ ⊆ ⊇ ⊄ ⊅ ⊈ ⊉ ∖ ∁ ∀ ∃ ∄ ¬ ∧ ∨ ⊻ ⊤ ⊢ ⊣ ⊨ ⊭"))
            addAll(symbols("∂ ∇ ∆ ∬ ∭ ∮ ∯ ∰ ℏ ∗ ⋅ ⋆ ⊗ ⊕ ⊙ ∴ ∵ ∶ ∷ d/dx ∂/∂x Δx Δy"))
            addAll(symbols("ℕ ℤ ℚ ℝ ℂ ∛ ∜ ⅓ ⅔ ⅕ ⅖ ⅗ ⅘ ⅙ ⅚ ⅛ ⅜ ⅝ ⅞"))
            addAll(listOf(pair("⌈", "⌉"), pair("⌊", "⌋"), pair("⟦", "⟧"), pair("⟨", "⟩"), pair("⟪", "⟫")))
        },
        SymbolCategory.NUMBERED to buildList {
            // Unicode encodes ①–㊿ in three disjoint ranges. Display them as one sequence.
            for (range in listOf('①'..'⑳', '㉑'..'㉟', '㊱'..'㊿', '⑴'..'⒇', 'Ⅰ'..'Ⅻ', 'ⅰ'..'ⅻ')) {
                for (ch in range) add(SymbolItem(ch.toString()))
            }
            addAll(symbols("一、 二、 三、 四、 五、 六、 七、 八、 九、 十、 十一、 十二、 十三、 十四、 十五、 十六、 十七、 十八、 十九、 二十、"))
            addAll(symbols("甲、 乙、 丙、 丁、 戊、 己、 庚、 辛、 壬、 癸、 • ▪ ◦ ※ § № ・"))
        },
        SymbolCategory.ARROWS_SHAPES to symbols(
            "→ ← ↑ ↓ ↔ ↕ ↗ ↘ ↙ ↖ ⇒ ⇐ ⇔ ➜ ➤ ▶ ◀ ▲ ▼ ★ ☆ ◆ ◇ ✓ ✗ ♥ ♦ ♠ ♣ ● " +
                "↩ ↪ ↺ ↻ ↶ ↷ ↰ ↱ ↲ ↳ ↢ ↣ ↤ ↦ ↫ ↬ ↭ ↮ ↯ ↝ ↜ ↞ ↠ ⇄ ⇆ ⇇ ⇉ ⇈ ⇊ ⇅ ⇵ ⇠ ⇢ ⇡ ⇣ ⇦ ⇨ ⇧ ⇩ ⇳ " +
                "⟵ ⟶ ⟷ ⟸ ⟹ ⟺ ⟼ ⟽ ⤴ ⤵ ⤶ ⤷ ○ ◎ ◉ ■ □ ▣ ◈ △ ▽ ✦ ✧ ✩ ✪ ❖ ☑ ☒ ✕ ✖ ✔ ♡ ❤"
        ),
        SymbolCategory.CURRENCY_SPECIAL to symbols(
            "¥ $ € £ ¢ ₽ ₩ ₹ ₿ © ® ™ ℗ ℠ ♀ ♂ ♫ ♪ ☀ ☁ ☂ ❄ ☎ ✉ ₫ ₴ ₺ ₦ ₱ ₡ ₲ ₵ ₸ ₾ ₭ ₮"
        ),
        SymbolCategory.GREEK to "ΑΒΓΔΕΖΗΘΙΚΛΜΝΞΟΠΡΣΤΥΦΧΨΩαβγδεζηθικλμνξοπρστυφχψωςϐϵϑϕϖϱϰ"
            .map { SymbolItem(it.toString()) },
        SymbolCategory.UNITS to symbols(
            "㎜ ㎝ ㎞ ㎚ ㎛ ㎟ ㎠ ㎡ ㎢ ㎣ ㎤ ㎥ ㎦ ㎍ ㎎ ㎏ ㎖ ㎗ ㍑ ㏄ ㎐ ㎑ ㎒ ㎓ ㎩ ㎪ ㎫ ㎲ ㎳ ㎈ ㎉ ㎃ ㎄ ㎷ ㎸ ㎹ " +
                "m mm cm km μm nm g kg mg μg L mL μL dL s ms μs min h d Hz kHz MHz GHz Pa kPa MPa bar " +
                "W kW MW Wh kWh MWh V kV A mA mAh Ω kΩ MΩ N kN J kJ cal kcal mol mmol dB ppm ppb % ‰ ℃ ℉ °C °F K " +
                "m² m³ cm² cm³ km² km³ m/s km/h m/s² kg/m³ g/cm³ L/min mL/min mg/dL mmHg N·m Pa·s mol/L mmol/L μg/mL μmol/L"
        )
    )
}
