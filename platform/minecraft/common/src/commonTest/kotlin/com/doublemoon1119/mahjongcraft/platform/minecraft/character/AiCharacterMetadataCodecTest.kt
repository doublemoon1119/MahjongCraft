package com.doublemoon1119.mahjongcraft.platform.minecraft.character

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterFace
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterPreview
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/** 保存格式不查詢目前登記表，並拒絕遺漏欄位、重複鍵或非標準寫法的 ID。 */
class AiCharacterMetadataCodecTest {
    /** 完整材質區域、預覽參數及未知角色 ID 都能往返。 */
    @Test
    fun `all appearance fields round trip without a registry`() {
        val player = Uuid.random()
        val definition = AiCharacterDefinition("example:actor", "example.actor", AiCharacterFace.TextureRegion("example:textures/face.png", 0f, 0.1f, 0.5f, 1f), "example:world", AiCharacterPreview("example:preview", mapOf("example:coat" to "blue")))
        val expected = AiCharacterMetadata(mapOf(Uuid.random() to mapOf(player to "missing:actor")), mapOf(Uuid.random() to mapOf(player to AiCharacterSnapshot(definition.id, definition))))
        val codec = AiCharacterMetadataCodec()
        assertEquals(expected, codec.decode(codec.encode(expected)))
        assertEquals(codec.encode(expected), codec.encode(codec.decode(codec.encode(expected))))
    }

    /** 每種重複都以各自的原因拒絕，不靜默採用最後一筆；每個案例只改動完整有效資料的一處。 */
    @Test
    fun `each duplicate is refused for its own reason`() {
        val cases = mapOf(
            "Duplicate character selection table" to edit(SELECTIONS) { doubled() },
            "Duplicate character selection player" to edit(SELECTIONS) { first { players -> players.edit(PLAYERS) { doubled() } } },
            "Duplicate character snapshot match" to edit(MATCHES) { doubled() },
            "Duplicate character snapshot player" to edit(MATCHES) { first { players -> players.edit(PLAYERS) { doubled() } } },
            "Duplicate participant appearance" to edit(PARTICIPANTS) { doubled() },
        )

        assertEquals(METADATA, codec.decode(valid.toString()))
        cases.forEach { (reason, document) ->
            val failure = assertFailsWith<IllegalArgumentException>(reason) { codec.decode(document.toString()) }
            assertEquals(reason, failure.message)
        }
    }

    /** 缺少必要欄位或 UUID 不是標準寫法時拒絕；每個案例只改動完整有效資料的一處。 */
    @Test
    fun `missing fields and non-canonical IDs are refused`() {
        assertFailsWith<SerializationException> { codec.decode(JsonObject(valid - MATCHES).toString()) }
        assertFailsWith<SerializationException> { codec.decode(JsonObject(valid - PARTICIPANTS).toString()) }
        val aliased = edit(SELECTIONS) {
            first { selection -> JsonObject(selection + ("tableId" to JsonPrimitive(TABLE.toString().uppercase()))) }
        }
        assertFailsWith<IllegalArgumentException> { codec.decode(aliased.toString()) }
    }

    /** 測試用的 codec。 */
    private val codec = AiCharacterMetadataCodec()

    /** 完整有效的保存內容。 */
    private val valid: JsonObject = Json.parseToJsonElement(codec.encode(METADATA)).jsonObject

    /**
     * 改寫完整有效保存內容的一個清單欄位。
     *
     * @param key 清單欄位名稱。
     * @param change 改寫清單的函式。
     * @return 改寫後的保存內容。
     */
    private fun edit(key: String, change: JsonArray.() -> JsonArray): JsonObject = valid.edit(key, change)

    /**
     * 改寫 JSON 物件的一個清單欄位。
     *
     * @param key 清單欄位名稱。
     * @param change 改寫清單的函式。
     * @return 改寫後的 JSON 物件。
     */
    private fun JsonObject.edit(key: String, change: JsonArray.() -> JsonArray): JsonObject = JsonObject(this + (key to getValue(key).jsonArray.change()))

    /**
     * 讓清單的第一項重複一次。
     *
     * @return 多了一份第一項的清單。
     */
    private fun JsonArray.doubled(): JsonArray = JsonArray(this + first())

    /**
     * 改寫清單的第一項。
     *
     * @param change 改寫第一項的函式。
     * @return 改寫後的清單。
     */
    private fun JsonArray.first(change: (JsonObject) -> JsonObject): JsonArray = JsonArray(listOf(change(first().jsonObject)) + drop(1))

    /** 測試用的固定 ID 與內容。 */
    private companion object {
        /** 角色選擇清單的欄位名稱。 */
        const val SELECTIONS = "selections"

        /** 開局快照清單的欄位名稱。 */
        const val MATCHES = "matches"

        /** 參與者外觀清單的欄位名稱。 */
        const val PARTICIPANTS = "participants"

        /** 每一筆選擇或快照中玩家清單的欄位名稱。 */
        const val PLAYERS = "players"

        /** 測試桌子的 ID。 */
        val TABLE: Uuid = Uuid.parse("0f8e9d7c-6b5a-4c3d-8e2f-1a0b9c8d7e6f")

        /** 測試玩家的 ID。 */
        val PLAYER: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000002")

        /** 測試對局的 ID。 */
        val MATCH: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000003")

        /** 每個清單各有一筆的完整角色資料。 */
        val METADATA = AiCharacterMetadata(
            selections = mapOf(TABLE to mapOf(PLAYER to "example:actor")),
            matches = mapOf(MATCH to mapOf(PLAYER to AiCharacterSnapshot("example:actor", null))),
            participants = mapOf(PLAYER to AiCharacterSnapshot("example:actor", null)),
        )
    }
}
