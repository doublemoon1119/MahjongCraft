package com.doublemoon1119.mahjongcraft.format.persistence.state

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoVersioning
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.TypedPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.core.PersistenceDtoRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.core.PersistenceSchema
import com.doublemoon1119.mahjongcraft.format.persistence.migration.PersistenceMigration
import com.doublemoon1119.mahjongcraft.format.persistence.migration.PersistenceMigrationRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.migration.buildBuiltInPersistenceMigrationRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.registry.PersistenceRegistries
import com.doublemoon1119.mahjongcraft.format.persistence.version.UnsupportedPersistenceSchemaVersionException
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledComponentValidator
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * 擴充保存資料的版本經過權威存檔的讀寫路徑。
 *
 * 用只靠公開登記 API 的規則設定登記，模擬第三方擴充：假的第 1 版把 `redDoraCount` 叫做 `redDora`，第 2 版是目前的寫法。
 */
class ExtensionPayloadVersionTest {
    /** 存檔記錄登記的目前版本。 */
    @Test
    fun `the saved state records the registered version`() {
        val saved = versionedCodec.encode(listOf(room), emptyList())

        assertTrue("\"typeVersion\":2" in saved)
        assertEquals(room, versionedCodec.decode(saved).rooms.getValue(room.id))
    }

    /** 舊版的規則設定在權威狀態解碼時升級。 */
    @Test
    fun `an older rule config in the saved state is upgraded`() {
        val saved = bundledCodec.encode(listOf(room), emptyList()).replace("\"redDoraCount\":", "\"redDora\":")

        assertEquals(room, versionedCodec.decode(saved).rooms.getValue(room.id))
    }

    /** 較新版本的規則設定讓權威狀態讀取失敗，錯誤指出 type key。 */
    @Test
    fun `a newer rule config refuses the saved state`() {
        val saved = versionedCodec.encode(listOf(room), emptyList()).replace("\"typeVersion\":2", "\"typeVersion\":3")

        val failure = assertFailsWith<UnsupportedPersistenceSchemaVersionException> { versionedCodec.decode(saved) }

        assertTrue(riichiTypeKey in failure.formatName)
    }

    /** 封套與規則設定都是舊版時，封套的步驟先於規則設定的步驟；只改寫指定的那筆規則設定紀錄。 */
    @Test
    fun `an older envelope upgrades before its older rule config`() {
        val trace = mutableListOf<String>()
        val codec = codec(
            registries = versionedRegistries(trace),
            migrationRegistry = PersistenceMigrationRegistry(
                currentVersion = 2,
                migrations = mapOf(1 to PersistenceMigration { state -> state.also { trace += "state 1" } }),
            ),
        )
        val saved = withOlderRuleConfig(bundledCodec.encode(listOf(room), emptyList())).let { text ->
            JsonObject(Json.parseToJsonElement(text).jsonObject + ("schemaVersion" to JsonPrimitive(1))).toString()
        }

        assertEquals(room, codec.decode(saved).rooms.getValue(room.id))
        assertEquals(listOf("state 1", "rule config 1"), trace)
    }

    /** 封套已是目前版本時，舊版規則設定仍會升級。 */
    @Test
    fun `a current envelope still upgrades an older rule config`() {
        val trace = mutableListOf<String>()
        val saved = withOlderRuleConfig(bundledCodec.encode(listOf(room), emptyList()))

        assertEquals(room, codec(versionedRegistries(trace)).decode(saved).rooms.getValue(room.id))
        assertEquals(listOf("rule config 1"), trace)
    }

    /** 較新版本的封套在任何規則設定升級之前就被拒絕。 */
    @Test
    fun `a newer envelope stops before any rule config step`() {
        val trace = mutableListOf<String>()
        val saved = withOlderRuleConfig(bundledCodec.encode(listOf(room), emptyList())).let { text ->
            JsonObject(Json.parseToJsonElement(text).jsonObject + ("schemaVersion" to JsonPrimitive(PersistenceSchema.CURRENT_VERSION + 1))).toString()
        }

        assertFailsWith<UnsupportedPersistenceSchemaVersionException> { codec(versionedRegistries(trace)).decode(saved) }
        assertEquals(emptyList(), trace)
    }

    /**
     * 把存檔中立直麻將規則設定的紀錄改成假的第 1 版寫法，其他內容不變。
     *
     * @param saved 目前版本的存檔文字。
     * @return 改寫後的存檔文字。
     */
    private fun withOlderRuleConfig(saved: String): String {
        var edited = 0
        fun edit(element: JsonElement): JsonElement = when (element) {
            is JsonObject -> if (element["typeKey"] == JsonPrimitive(riichiTypeKey)) {
                edited++
                val payload = element.getValue("payload").jsonObject
                JsonObject(element - "typeVersion" + ("payload" to JsonObject(payload - "redDoraCount" + ("redDora" to payload.getValue("redDoraCount")))))
            } else {
                JsonObject(element.mapValues { (_, value) -> edit(value) })
            }
            is JsonArray -> JsonArray(element.map(::edit))
            else -> element
        }
        return edit(Json.parseToJsonElement(saved)).toString().also { check(edited == 1) { "Expected one rule config record, found $edited" } }
    }

    /** 內建登記的 registry。 */
    private val bundled = bundledPersistenceRegistries()

    /** 內建立直麻將規則設定的 type key。 */
    private val riichiTypeKey = bundled.ruleConfigs.encode(RiichiRuleConfig()).typeKey

    /** 測試房間。 */
    private val room = Room(id = Uuid.random(), hostId = Uuid.random(), gameConfig = GameConfig(RiichiRuleConfig()))

    /** 使用內建登記的 codec。 */
    private val bundledCodec = codec(bundled)

    /** 規則設定改用兩個版本登記的 codec。 */
    private val versionedCodec = codec(versionedRegistries())

    /**
     * 建立規則設定改用兩個版本登記的 registry，其他登記與內建相同。
     *
     * @param trace 記下執行過的規則設定升級步驟。
     * @return 測試 registry。
     */
    private fun versionedRegistries(trace: MutableList<String> = mutableListOf()): PersistenceRegistries {
        lateinit var registries: PersistenceRegistries
        val ruleConfigs = PersistenceDtoRegistry<MahjongRuleConfig> { registries }.apply {
            register(
                definition = PersistenceDtoDefinition(
                    typeKey = riichiTypeKey,
                    domainClass = RiichiRuleConfig::class,
                    serializer = JsonObject.serializer(),
                    toDto = { config: RiichiRuleConfig -> bundled.ruleConfigs.encode(config).payload },
                    toDomain = { payload: JsonObject -> bundled.ruleConfigs.decode(TypedPersistenceDto(riichiTypeKey, payload)) as RiichiRuleConfig },
                    versioning = PersistenceDtoVersioning.of(currentVersion = 2) {
                        step(fromVersion = 1) { payload ->
                            JsonObject(payload - "redDora" + ("redDoraCount" to payload.getValue("redDora"))).also { trace += "rule config 1" }
                        }
                    },
                ),
            )
        }
        registries = bundled.copy(ruleConfigs = ruleConfigs)
        return registries
    }

    /**
     * 建立使用指定 registry 的 codec。
     *
     * @param registries 保存格式 registry。
     * @param migrationRegistry 權威狀態的升級鏈。
     * @return 權威狀態 codec。
     */
    private fun codec(
        registries: PersistenceRegistries,
        migrationRegistry: PersistenceMigrationRegistry = buildBuiltInPersistenceMigrationRegistry(),
    ) = AuthoritativeStatePersistenceCodec(
        registries = registries,
        componentValidator = bundledComponentValidator(),
        skippedHistoryEventReporter = failOnSkippedHistoryEvent,
        migrationRegistry = migrationRegistry,
    )
}
