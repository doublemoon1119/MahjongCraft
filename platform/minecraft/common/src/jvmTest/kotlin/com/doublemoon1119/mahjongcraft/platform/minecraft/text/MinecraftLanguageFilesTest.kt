package com.doublemoon1119.mahjongcraft.platform.minecraft.text

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.BuiltInAutomaticControlTranslationKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.automatic.AutomaticControlDisplayRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftConfigCommandKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.BuiltInMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.BundledMinecraftTestExtensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.guide.MinecraftGuideScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.handbook.MinecraftHandbookScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.MinecraftHistoryScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RuleDecisionDefaults
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.SharedGameFlowConfigTranslationKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.WinSettlementTextKeys
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text.GuobiaoFanTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text.GuobiaoShowcaseTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text.GuobiaoTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text.HongKongFanTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text.HongKongShowcaseTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text.HongKongTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiShowcaseTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiYakuTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanFanTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanShowcaseTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.text.TaiwanShowcaseTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.text.TaiwanTaiTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.text.TaiwanTranslationKeys
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import java.lang.reflect.Modifier
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** 驗證 MahjongCraft Minecraft 語系資源的結構與 key 一致性。 */
class MinecraftLanguageFilesTest {
    /** 選用的規則選擇欄位若被規則啟用，也必須有完整語系文字。 */
    @Test
    fun `optional rule decision time field has translations in every locale`() {
        locales.forEach { locale ->
            val translations = loadTranslations(locale)
            listOf(
                "mahjongcraft.room.config.field.rule_decision_base_seconds",
                "mahjongcraft.room.config.field.rule_decision_base_seconds.description",
            ).forEach { key ->
                assertTrue(key in translations, "$locale is missing optional rule decision field translation: $key")
            }
        }
    }

    /** 日麻專屬文字的 key 都在 `mahjongcraft.riichi.` 底下，且每個語系都有翻譯。 */
    @Test
    fun `riichi text keys live under the riichi prefix and exist in every locale`() {
        val keys = RiichiTranslationKeys.ALL
        keys.forEach { key -> assertTrue(key.startsWith(MinecraftModMetadata.MOD_ID + ".riichi."), "Riichi text key outside the riichi prefix: $key") }
        locales.forEach { locale ->
            val translations = loadTranslations(locale)
            keys.forEach { key -> assertTrue(key in translations, "$locale is missing riichi translation: $key") }
        }
    }

    /** 台灣麻將專屬文字的 key 都在 `mahjongcraft.taiwan.` 底下，且每個語系都有翻譯。 */
    @Test
    fun `taiwan text keys live under the taiwan prefix and exist in every locale`() {
        TaiwanTranslationKeys.ALL.forEach { key -> assertTrue(key.startsWith("mahjongcraft.taiwan."), "Taiwan text key outside the taiwan prefix: $key") }
        locales.forEach { locale ->
            val translations = loadTranslations(locale)
            TaiwanTranslationKeys.ALL.forEach { key -> assertTrue(key in translations, "$locale is missing taiwan translation: $key") }
        }
    }

    /** 四川麻將專屬文字的 key 都在 `mahjongcraft.sichuan.` 底下，且每個語系都有翻譯。 */
    @Test
    fun `sichuan text keys live under the sichuan prefix and exist in every locale`() {
        SichuanTranslationKeys.ALL.forEach { key -> assertTrue(key.startsWith("mahjongcraft.sichuan."), "Sichuan text key outside the sichuan prefix: $key") }
        locales.forEach { locale ->
            val translations = loadTranslations(locale)
            SichuanTranslationKeys.ALL.forEach { key -> assertTrue(key in translations, "$locale is missing sichuan translation: $key") }
        }
    }

    /** 文字裡不會出現多跳脫一次的換行，否則畫面會直接顯示反斜線和字母 n。 */
    @Test
    fun `no translation shows an escaped line break`() {
        locales.forEach { locale ->
            val keys = loadTranslations(locale).filterValues { "\\n" in it.jsonPrimitive.content }.keys
            assertEquals(emptySet(), keys, "$locale has escaped line breaks")
        }
    }

    /** 國標麻將專屬文字的 key 都在 `mahjongcraft.guobiao.` 底下，且每個語系都有翻譯。 */
    @Test
    fun `guobiao text keys live under the guobiao prefix and exist in every locale`() {
        GuobiaoTranslationKeys.ALL.forEach { key -> assertTrue(key.startsWith("mahjongcraft.guobiao."), "Guobiao text key outside the guobiao prefix: $key") }
        locales.forEach { locale ->
            val translations = loadTranslations(locale)
            GuobiaoTranslationKeys.ALL.forEach { key -> assertTrue(key in translations, "$locale is missing guobiao translation: $key") }
        }
    }

    /** 香港麻將專屬文字的 key 都在 `mahjongcraft.hongkong.` 底下，且每個語系都有翻譯。 */
    @Test
    fun `hongkong text keys live under the hongkong prefix and exist in every locale`() {
        HongKongTranslationKeys.ALL.forEach { key -> assertTrue(key.startsWith("mahjongcraft.hongkong."), "Hong Kong text key outside the hongkong prefix: $key") }
        locales.forEach { locale ->
            val translations = loadTranslations(locale)
            HongKongTranslationKeys.ALL.forEach { key -> assertTrue(key in translations, "$locale is missing hongkong translation: $key") }
        }
    }

    /** 驗證語系檔中的四川、國標與香港麻將番種 key 與程式碼定義完全一致。 */
    @Test
    fun `language fan keys match the production fan key schema`() {
        locales.forEach { locale ->
            val translationKeys = loadTranslations(locale).keys
            listOf(
                SichuanFanTranslationKeys.PREFIX to SichuanFanTranslationKeys.ALL,
                GuobiaoFanTranslationKeys.PREFIX to GuobiaoFanTranslationKeys.ALL,
                HongKongFanTranslationKeys.PREFIX to HongKongFanTranslationKeys.ALL,
            ).forEach { (prefix, expected) ->
                val fanKeys = translationKeys.filterTo(mutableSetOf()) { it.startsWith(prefix) }
                assertEquals(expected, fanKeys, "$locale $prefix keys do not match the production fan schema")
            }
        }
    }

    /** 驗證語系檔中的台灣麻將台種 key 與程式碼定義完全一致。 */
    @Test
    fun `language tai keys match the production tai key schema`() {
        locales.forEach { locale ->
            val taiKeys = loadTranslations(locale).keys.filterTo(mutableSetOf()) { it.startsWith("mahjongcraft.taiwan.tai.") }

            assertEquals(TaiwanTaiTranslationKeys.ALL, taiKeys, "$locale tai keys do not match the production tai schema")
        }
    }

    /** 支援的 Minecraft 語系代碼。 */
    private val locales = listOf("en_us", "ja_jp", "zh_cn", "zh_tw")

    /** MahjongCraft 玩家訊息 translation key 的命名空間前綴。 */
    private val messagePrefix = MinecraftModMetadata.MOD_ID + ".message."

    /** MahjongCraft 胡牌結算 translation key 的命名空間前綴。 */
    private val settlementPrefix = MinecraftModMetadata.MOD_ID + ".settlement."

    /** 中文的日麻終局、賽程與返點說明各有幾行。 */
    private val chineseRuleTextLines = mapOf(
        "mahjongcraft.riichi.rule_catalogue.basics.match_end.description" to 7,
        "mahjongcraft.riichi.rule_catalogue.basics.match_end.three_player" to 7,
        "mahjongcraft.riichi.rule_catalogue.basics.schedule.description" to 6,
        "mahjongcraft.riichi.rule_catalogue.basics.schedule.three_player" to 6,
        "mahjongcraft.riichi.room.config.field.min_points_to_win.description" to 4,
    )

    /** 日文的多句說明各有幾行，包含日麻終局、賽程與返點說明。 */
    private val japaneseLines = mapOf(
        "mahjongcraft.guide_screen.basics.round.intro" to 4,
        "mahjongcraft.guide_screen.basics.round.step.next.text" to 2,
        "mahjongcraft.guide_screen.play.call.text" to 2,
        "mahjongcraft.guide_screen.play.declare.text" to 2,
        "mahjongcraft.guide_screen.play.table.text" to 3,
        "mahjongcraft.guide_screen.play.timer.text" to 2,
        "mahjongcraft.riichi.rule_catalogue.basics.calls.description" to 4,
        "mahjongcraft.riichi.rule_catalogue.basics.draw.description" to 5,
        "mahjongcraft.riichi.rule_catalogue.basics.draw.three_player" to 5,
        "mahjongcraft.riichi.rule_catalogue.basics.match_end.description" to 7,
        "mahjongcraft.riichi.rule_catalogue.basics.match_end.three_player" to 7,
        "mahjongcraft.riichi.rule_catalogue.basics.schedule.description" to 7,
        "mahjongcraft.riichi.rule_catalogue.basics.schedule.three_player" to 7,
        "mahjongcraft.riichi.rule_catalogue.basics.scoring.three_player" to 5,
        "mahjongcraft.riichi.rule_catalogue.basics.winning.description" to 4,
        "mahjongcraft.riichi.rule_catalogue.basics.winning.three_player" to 4,
        "mahjongcraft.riichi.room.config.field.min_points_to_win.description" to 4,
        "mahjongcraft.taiwan.rule_catalogue.basics.calls.description" to 4,
        "mahjongcraft.taiwan.rule_catalogue.basics.flowers.description" to 4,
        "mahjongcraft.taiwan.rule_catalogue.basics.payment.description" to 4,
        "mahjongcraft.taiwan.rule_catalogue.basics.ready_declaration.description" to 4,
        "mahjongcraft.taiwan.rule_catalogue.basics.schedule.description" to 5,
    )

    /** 內建規則 showcase translation key 的命名空間前綴。 */
    private val showcasePrefixes = listOf(
        "mahjongcraft.riichi.showcase.",
        "mahjongcraft.taiwan.showcase.",
        "mahjongcraft.sichuan.showcase.",
        "mahjongcraft.guobiao.showcase.",
        "mahjongcraft.hongkong.showcase.",
    )

    /** 日麻役種 translation key 的命名空間前綴。 */
    private val yakuPrefix = "mahjongcraft.riichi.yaku."

    /** 驗證所有語系檔具有相同 key，且每個翻譯都是非空字串。 */
    @Test
    fun `all language files contain the same non-empty string translations`() {
        val translationsByLocale = locales.associateWith(::loadTranslations)
        val expectedKeys = translationsByLocale.getValue("en_us").keys

        translationsByLocale.forEach { (locale, translations) ->
            assertEquals(expectedKeys, translations.keys, "$locale language keys do not match en_us")
            translations.forEach { (key, value) ->
                val translation = assertIs<JsonPrimitive>(value, "$locale key $key must be a JSON primitive")
                assertTrue(translation.isString, "$locale key $key must be a string")
                assertTrue(translation.content.isNotBlank(), "$locale key $key must not be blank")
            }
        }
    }

    /** 中日文不以句號（。）接句或結尾，每一行都有文字。 */
    @Test
    fun `chinese and japanese text has no full stops or blank lines`() {
        listOf("zh_tw", "zh_cn", "ja_jp").forEach { locale ->
            loadTranslations(locale).forEach { (key, value) ->
                val text = assertIs<JsonPrimitive>(value).content
                assertFalse('。' in text, "$locale key $key must not contain a full stop")
                assertTrue(text.split('\n').all { it.isNotBlank() }, "$locale key $key must not contain blank lines")
            }
        }
    }

    /** 多句的中日文說明一句一行，每則的行數固定；英文的終局、賽程與返點說明維持一段。 */
    @Test
    fun `multi sentence texts keep one sentence per line`() {
        val expectedLines = mapOf(
            "zh_tw" to chineseRuleTextLines,
            "zh_cn" to chineseRuleTextLines,
            "ja_jp" to japaneseLines,
        )
        expectedLines.forEach { (locale, lines) ->
            val translations = loadTranslations(locale)
            lines.forEach { (key, count) ->
                val text = assertIs<JsonPrimitive>(translations[key], "$locale key $key is missing").content
                assertEquals(count, text.split('\n').size, "$locale key $key line count")
            }
        }
        val english = loadTranslations("en_us")
        chineseRuleTextLines.keys.forEach { key ->
            assertFalse('\n' in assertIs<JsonPrimitive>(english[key]).content, "en_us key $key must stay one paragraph")
        }
    }

    /** 驗證語系檔中的玩家訊息 key 與程式碼定義完全一致。 */
    @Test
    fun `language message keys match the production message key schema`() {
        locales.forEach { locale ->
            val messageKeys = loadTranslations(locale).keys.filterTo(mutableSetOf()) { it.startsWith(messagePrefix) }

            assertEquals(
                expected = MinecraftMessageKeys.ALL,
                actual = messageKeys,
                message = "$locale message keys do not match the production message schema",
            )
        }
    }

    /** 驗證語系檔中的胡牌結算 key 與呈現協定定義完全一致。 */
    @Test
    fun `language settlement keys match the production settlement key schema`() {
        locales.forEach { locale ->
            val settlementKeys = loadTranslations(locale).keys.filterTo(mutableSetOf()) { it.startsWith(settlementPrefix) }

            assertEquals(
                expected = WinSettlementTextKeys.ALL,
                actual = settlementKeys,
                message = "$locale settlement keys do not match the production settlement schema",
            )
        }
    }

    /** 驗證語系檔中的內建 showcase key 與程式碼定義完全一致。 */
    @Test
    fun `language showcase keys match the production showcase key schema`() {
        locales.forEach { locale ->
            val showcaseKeys = loadTranslations(locale).keys.filterTo(mutableSetOf()) { key -> showcasePrefixes.any(key::startsWith) }

            assertEquals(
                expected = RiichiShowcaseTranslationKeys.ALL + TaiwanShowcaseTranslationKeys.ALL + SichuanShowcaseTranslationKeys.ALL + GuobiaoShowcaseTranslationKeys.ALL +
                    HongKongShowcaseTranslationKeys.ALL,
                actual = showcaseKeys,
                message = "$locale showcase keys do not match the production showcase schema",
            )
        }
    }

    /** 驗證語系檔中的役種 key 與役種列舉推導出的完整 key 集合完全一致。 */
    @Test
    fun `language yaku keys match the production yaku key schema`() {
        locales.forEach { locale ->
            val yakuKeys = loadTranslations(locale).keys.filterTo(mutableSetOf()) { it.startsWith(yakuPrefix) }

            assertEquals(
                expected = RiichiYakuTranslationKeys.ALL,
                actual = yakuKeys,
                message = "$locale yaku keys do not match the production yaku schema",
            )
        }
    }

    /** 驗證所有語系檔都提供主要創造模式物品分類的顯示名稱。 */
    @Test
    fun `all language files contain the main item group translation`() {
        locales.forEach { locale ->
            assertTrue(
                actual = MinecraftItemGroupKeys.MAIN in loadTranslations(locale),
                message = "$locale language file does not contain the main item group translation",
            )
        }
    }

    /**
     * 驗證畫面與指令 key 物件宣告的每一個翻譯鍵都在所有語系檔中有對應翻譯。
     *
     * 這幾個 key 物件沒有 `ALL` 常數，改以反射列舉其字串常數：新增欄位時不需要同步維護第二份清單，
     * 忘記補翻譯會直接讓這個測試失敗，而不是等到遊戲中顯示未格式化的原始 key。
     */
    @Test
    fun `all declared screen and command keys have translations in every language`() {
        val declared = keyHolders.flatMap { holder -> declaredTranslationKeys(holder).map { holder.simpleName to it } }
        assertTrue(declared.isNotEmpty(), "no translation keys were discovered on the key holder objects")

        locales.forEach { locale ->
            val translations = loadTranslations(locale)
            declared.forEach { (holder, key) ->
                assertTrue(key in translations, "$locale is missing $key declared by $holder")
            }
        }
    }

    /**
     * 驗證內建遊戲設定 schema 產生的每一個翻譯鍵都在所有語系檔中有對應翻譯。
     *
     * 這些鍵不是程式碼中的字面值，而是由 [GameConfigPresentationRegistry] 的分類、欄位、單位與單選
     * 選項定義推導出來的，靜態掃描看不到。新增一個設定欄位卻沒補上四種語言的名稱與說明時，這裡會
     * 失敗。
     */
    @Test
    fun `all built-in game config presentation keys have translations in every language`() {
        val keys = builtInGameConfigTranslationKeys()
        assertTrue(keys.isNotEmpty(), "built-in game config presentations produced no translation keys")

        locales.forEach { locale ->
            val translations = loadTranslations(locale)
            keys.forEach { key ->
                assertTrue(key in translations, "$locale is missing game config key $key")
            }
        }
    }

    /** 驗證所有語系都提供內建自動操作 registry 宣告的名稱與說明，含規則專屬的顯示。 */
    @Test
    fun `all built-in automatic control displays have translations in every language`() {
        val registry = AutomaticControlDisplayRegistryImpl().apply {
            BuiltInMinecraftMahjongExtension.registerAutomaticControlDisplays(this)
            BundledMinecraftTestExtensions.all.forEach { it.registerAutomaticControlDisplays(this) }
            freeze()
        }
        // 規則專屬顯示的登記鍵為「規則 ID/control ID」，預設顯示為 control ID。
        val keys = registry.registrationKeys.flatMapTo(mutableSetOf()) { key ->
            val ruleModuleId = key.substringBefore('/', missingDelimiterValue = "").ifEmpty { null }
            val controlId = key.substringAfter('/')
            val display = checkNotNull(registry.find(ruleModuleId, controlId)) { "Missing automatic control display: $key" }
            listOf(display.labelTranslationKey, display.descriptionTranslationKey)
        }

        locales.forEach { locale ->
            val translations = loadTranslations(locale)
            keys.forEach { key ->
                assertTrue(key in translations, "$locale is missing automatic control key $key")
            }
        }
    }

    /** 沒有 `ALL` 常數、改以反射檢查的翻譯鍵物件。 */
    private val keyHolders = listOf(
        MinecraftRoomScreenKeys::class,
        MinecraftClientConfigScreenKeys::class,
        MinecraftConfigCommandKeys::class,
        MinecraftHistoryScreenKeys::class,
        MinecraftGuideScreenKeys::class,
        MinecraftHandbookScreenKeys::class,
        MinecraftCycleButtonKeys::class,
        MinecraftHudKeys::class,
        BuiltInAutomaticControlTranslationKeys::class,
        SharedGameFlowConfigTranslationKeys::class,
    )

    /**
     * 以反射列舉 Kotlin `object` 上所有 MahjongCraft 命名空間的字串常數。
     */
    private fun declaredTranslationKeys(holder: KClass<*>): List<String> = holder.java.declaredFields
        .filter { Modifier.isStatic(it.modifiers) && it.type == String::class.java }
        .mapNotNull { field ->
            field.isAccessible = true
            (field.get(null) as? String)
                ?.takeIf { it.startsWith(MinecraftModMetadata.MOD_ID + ".") }
        }

    /**
     * 收集內建設定 schema 的分類、欄位、說明、單位與單選選項翻譯鍵。
     *
     * @return 所有內建設定所需翻譯鍵的集合。
     */
    private fun builtInGameConfigTranslationKeys(): Set<String> {
        val registry = GameConfigPresentationRegistryImpl(RuleDecisionDefaults.NONE).apply {
            BundledMinecraftTestExtensions.all.forEach { it.registerGameConfigPresentations(this) }
            freeze()
        }

        return buildSet {
            registry.ruleModuleIds.forEach { ruleModuleId ->
                val definition = checkNotNull(registry.find(ruleModuleId)) { "Missing presentation: $ruleModuleId" }
                add(definition.descriptionTranslationKey)
                definition.unavailableReasonTranslationKey?.let(::add)
                definition.categories.forEach { add(it.nameTranslationKey) }
                definition.fields.forEach { field ->
                    add(field.nameTranslationKey)
                    add(field.descriptionTranslationKey)
                    when (val editor = field.editor) {
                        GameConfigEditorSpec.BooleanToggle -> Unit
                        is GameConfigEditorSpec.IntegerInput -> editor.unitTranslationKey?.let(::add)
                        is GameConfigEditorSpec.SingleChoice -> {
                            assertEquals(
                                expected = editor.optionIds.toSet(),
                                actual = editor.optionTranslationKeys.keys,
                                message = "Every built-in choice must explicitly provide a translation: ${field.id}",
                            )
                            editor.optionTranslationKeys.values.forEach(::add)
                        }
                        is GameConfigEditorSpec.MultiChoice -> {
                            assertEquals(
                                expected = editor.optionIds.toSet(),
                                actual = editor.optionTranslationKeys.keys,
                                message = "Every built-in multi-choice must explicitly provide a translation: ${field.id}",
                            )
                            editor.optionTranslationKeys.values.forEach(::add)
                            editor.optionDescriptionTranslationKeys.values.forEach(::add)
                        }
                    }
                }
            }
        }
    }

    /**
     * 從測試 classpath 載入並解析指定 Minecraft 語系資源。
     *
     * @param locale Minecraft 語系代碼。
     * @return 語系資源的 JSON object。
     */
    private fun loadTranslations(locale: String): JsonObject = mergedJsonResource("assets/mahjongcraft/lang/$locale.json")
}
