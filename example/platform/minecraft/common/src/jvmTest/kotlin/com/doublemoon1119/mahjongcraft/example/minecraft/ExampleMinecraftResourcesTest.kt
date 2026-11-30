package com.doublemoon1119.mahjongcraft.example.minecraft

import com.doublemoon1119.mahjongcraft.example.minecraft.text.ExampleCharacterMessageKeys
import com.doublemoon1119.mahjongcraft.example.minecraft.text.ExampleEventMessageKeys
import com.doublemoon1119.mahjongcraft.example.minecraft.text.ExampleFurnitureMessageKeys
import com.doublemoon1119.mahjongcraft.example.minecraft.text.ExampleMinecraftMessageKeys
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 檢查範例 Minecraft 共用層的四份語系資源完整且格式一致。 */
class ExampleMinecraftResourcesTest {
    /** 測試範例目前提供的四種語系。 */
    private val languages = listOf("en_us", "ja_jp", "zh_cn", "zh_tw")

    /** 所有由範例 Minecraft 共用層使用的翻譯 key。 */
    private val messageKeys = listOf(
        ExampleEventMessageKeys.TITLE,
        ExampleEventMessageKeys.MATCH_STARTED,
        ExampleEventMessageKeys.MATCH_STARTED_SUMMARY,
        ExampleEventMessageKeys.ROUND_SETTLED,
        ExampleEventMessageKeys.ROUND_SETTLED_SUMMARY,
        ExampleEventMessageKeys.MATCH_ENDED,
        ExampleEventMessageKeys.MATCH_ENDED_SUMMARY,
        ExampleEventMessageKeys.EVENT_ID,
        ExampleEventMessageKeys.MATCH_ID,
        ExampleEventMessageKeys.VENUE_ID,
        ExampleEventMessageKeys.RULE_MODULE_ID,
        ExampleEventMessageKeys.TABLE_LOCATION,
        ExampleEventMessageKeys.UNKNOWN_LOCATION,
        ExampleEventMessageKeys.PLAYER,
        ExampleEventMessageKeys.ROUND_NUMBER,
        ExampleEventMessageKeys.OUTCOME_ID,
        ExampleEventMessageKeys.SETTLEMENT_KIND,
        ExampleEventMessageKeys.BENEFICIARIES,
        ExampleEventMessageKeys.RESPONSIBLE_PLAYERS,
        ExampleEventMessageKeys.SCORE_CHANGE,
        ExampleEventMessageKeys.COMPLETION,
        ExampleEventMessageKeys.REASON_ID,
        ExampleEventMessageKeys.STANDING,
        ExampleCharacterMessageKeys.ACTOR,
        ExampleCharacterMessageKeys.PROXY,
        ExampleCharacterMessageKeys.ITEM,
        ExampleCharacterMessageKeys.ITEM_HINT,
        ExampleCharacterMessageKeys.OWNER_HINT,
        ExampleFurnitureMessageKeys.BENCH,
        ExampleFurnitureMessageKeys.CHAIR,
        ExampleFurnitureMessageKeys.ONE_BLOCK_TABLE,
        ExampleFurnitureMessageKeys.LOW_TABLE,
        ExampleFurnitureMessageKeys.ROUND_TABLE,
        ExampleFurnitureMessageKeys.CUSHION,
        ExampleFurnitureMessageKeys.CUSHION_ENTITY,
        ExampleFurnitureMessageKeys.ITEM_GROUP,
        ExampleMinecraftMessageKeys.RULE_NAME,
        ExampleMinecraftMessageKeys.RULE_DESCRIPTION,
        ExampleMinecraftMessageKeys.AI_NAME,
        ExampleMinecraftMessageKeys.AI_CAUTIOUS_NAME,
        ExampleMinecraftMessageKeys.TILE_INVERTED_ONE_MAN,
        ExampleMinecraftMessageKeys.REVEAL_HAND,
        ExampleMinecraftMessageKeys.REVEAL_HAND_DESCRIPTION,
        ExampleMinecraftMessageKeys.REVEAL_HAND_CARD_BODY,
        ExampleMinecraftMessageKeys.REVEAL_HAND_CARD_HINT,
        ExampleMinecraftMessageKeys.HAND_REVEALED,
        ExampleMinecraftMessageKeys.EXHAUSTIVE_DRAW,
        ExampleMinecraftMessageKeys.CONFIG_CATEGORY_RULE,
        ExampleMinecraftMessageKeys.CONFIG_EXCHANGE,
        ExampleMinecraftMessageKeys.CONFIG_EXCHANGE_DESCRIPTION,
        ExampleMinecraftMessageKeys.CONFIG_PAYMENT,
        ExampleMinecraftMessageKeys.CONFIG_PAYMENT_DESCRIPTION,
        ExampleMinecraftMessageKeys.CONFIG_WALL_TILE_VALUES,
        ExampleMinecraftMessageKeys.CONFIG_WALL_TILE_VALUES_DESCRIPTION,
        ExampleMinecraftMessageKeys.CONFIG_WALL_TILE_OPTION_DESCRIPTION,
        ExampleMinecraftMessageKeys.CONFIG_WALL_ONE_DESCRIPTION,
        *ExampleMinecraftMessageKeys.WALL_TILE_VALUE_OPTIONS.values.toTypedArray(),
        ExampleMinecraftMessageKeys.CONFIG_ROUNDS,
        ExampleMinecraftMessageKeys.CONFIG_ROUNDS_DESCRIPTION,
        ExampleMinecraftMessageKeys.ROUND_INFO_WALL_REMAINING,
        ExampleMinecraftMessageKeys.ROUND_INFO_ROUND_COUNT,
        ExampleMinecraftMessageKeys.CATALOGUE_CATEGORY,
        ExampleMinecraftMessageKeys.CATALOGUE_ENTRY,
        ExampleMinecraftMessageKeys.CATALOGUE_ENTRY_DESCRIPTION,
        ExampleMinecraftMessageKeys.BASICS_TILES,
        ExampleMinecraftMessageKeys.BASICS_TILES_DESCRIPTION,
        ExampleMinecraftMessageKeys.BASICS_WINNING,
        ExampleMinecraftMessageKeys.BASICS_WINNING_DESCRIPTION,
        ExampleMinecraftMessageKeys.BASICS_EXCHANGE,
        ExampleMinecraftMessageKeys.BASICS_EXCHANGE_DESCRIPTION,
        ExampleMinecraftMessageKeys.BASICS_EXCHANGE_UNAVAILABLE,
        ExampleMinecraftMessageKeys.BASICS_BONUS,
        ExampleMinecraftMessageKeys.BASICS_BONUS_DESCRIPTION,
        ExampleMinecraftMessageKeys.BASICS_REVEAL,
        ExampleMinecraftMessageKeys.BASICS_REVEAL_DESCRIPTION,
        ExampleMinecraftMessageKeys.BASICS_DRAW,
        ExampleMinecraftMessageKeys.BASICS_DRAW_DESCRIPTION,
        ExampleMinecraftMessageKeys.BASICS_PUBLIC_FACES,
        ExampleMinecraftMessageKeys.BASICS_PUBLIC_FACES_DESCRIPTION,
        ExampleMinecraftMessageKeys.BASICS_PUBLIC_FACES_UNAVAILABLE,
        ExampleMinecraftMessageKeys.BASICS_EXAMPLE_TWO_PAIRS,
        ExampleMinecraftMessageKeys.BASICS_EXAMPLE_TWO_PAIRS_NOTE,
        ExampleMinecraftMessageKeys.PAYMENT_PER_PLAYER,
        ExampleMinecraftMessageKeys.PAYMENT_AMOUNT,
        ExampleMinecraftMessageKeys.BONUS_TILE_COUNT,
        ExampleMinecraftMessageKeys.BONUS_TILE_POINTS,
        ExampleMinecraftMessageKeys.BONUS_TILES,
    )

    /** 確認四份語系包含相同 key，且每個範例訊息都有非空翻譯。 */
    @Test
    fun `all language files contain the same non empty keys`() {
        val translations = languages.associateWith(::readLanguage)
        val expectedKeys = translations.getValue("en_us").keys

        languages.forEach { language ->
            val keys = translations.getValue(language).keys
            assertEquals(expectedKeys, keys, "Language keys differ for $language")
            messageKeys.forEach { key ->
                val value = translations.getValue(language)[key]
                assertNotNull(value, "$key is missing from $language")
                assertFalse(value.isBlank(), "$key is blank in $language")
            }
        }
    }

    /** 中日文不以句號（。）接句或結尾，每一行都有文字；拆成一句一行的日文說明行數固定。 */
    @Test
    fun `chinese and japanese text keeps one sentence per line`() {
        listOf("zh_tw", "zh_cn", "ja_jp").forEach { language ->
            readLanguage(language).forEach { (key, value) ->
                assertFalse('。' in value, "$key in $language must not contain a full stop")
                assertTrue(value.split('\n').all { it.isNotBlank() }, "$key in $language must not contain blank lines")
            }
        }
        val japanese = readLanguage("ja_jp")
        mapOf(
            "mahjongcraft_example.catalogue.basics.bonus.description" to 4,
            "mahjongcraft_example.catalogue.basics.draw.description" to 3,
            "mahjongcraft_example.catalogue.basics.reveal.description" to 3,
            "mahjongcraft_example.catalogue.basics.winning.description" to 3,
        ).forEach { (key, count) ->
            assertEquals(count, japanese.getValue(key).split('\n').size, "$key line count in ja_jp")
        }
    }

    /** 確認翻譯中的格式佔位符與英文基準一致。 */
    @Test
    fun `language files preserve placeholder positions`() {
        val reference = readLanguage("en_us")
        languages.forEach { language ->
            val translations = readLanguage(language)
            reference.forEach { (key, value) ->
                assertEquals(
                    expected = placeholders(value),
                    actual = placeholders(translations.getValue(key)),
                    message = "Placeholders differ for $key in $language",
                )
            }
        }
    }

    /**
     * 讀取指定語系的 JSON 資源。
     *
     * @param language Minecraft 語系 ID，例如 `zh_tw`。
     * @return 翻譯 key 與文字的對照表。
     */
    private fun readLanguage(language: String): Map<String, String> {
        val resource = "/assets/mahjongcraft_example/lang/$language.json"
        val text = checkNotNull(javaClass.getResourceAsStream(resource)) {
            "Language resource not found: $resource"
        }.bufferedReader().use { it.readText() }
        val translations = Json.parseToJsonElement(text).jsonObject.mapValues { (_, value) -> value.jsonPrimitive.content }
        translations.keys.forEach { key ->
            assertTrue(
                actual = key.startsWith("mahjongcraft_example.") ||
                    key.startsWith("block.mahjongcraft_example.") ||
                    key.startsWith("item.mahjongcraft_example.") ||
                    key.startsWith("entity.mahjongcraft_example."),
                message = "Unexpected translation namespace: $key",
            )
        }
        return translations
    }

    /**
     * 擷取 Minecraft 翻譯文字中的格式佔位符。
     *
     * @param text 要檢查的翻譯文字。
     * @return 依出現順序排列的佔位符清單。
     */
    private fun placeholders(text: String): List<String> = "%[a-zA-Z]".toRegex().findAll(text).map { it.value }.toList()
}
