package com.doublemoon1119.mahjongcraft.format.persistence.migration

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.TilePersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.core.PersistenceEnvelopeDto
import com.doublemoon1119.mahjongcraft.format.persistence.core.PersistenceSchema
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.renaming.withCurrentPersistenceIds
import com.doublemoon1119.mahjongcraft.format.persistence.version.migrateJson
import com.doublemoon1119.mahjongcraft.logic.base.FlowerTiles
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證內建 persistence migration registry 的預設組裝行為。 */
class BuiltInPersistenceMigrationsTest {
    /** 驗證目前 schema 可透過內建 registry 直接讀取。 */
    @Test
    fun `current schema passes through built-in registry`() {
        val envelope = PersistenceEnvelopeDto(
            schemaVersion = PersistenceSchema.CURRENT_VERSION,
            state = buildJsonObject { put("state", "current") },
        )

        assertEquals(envelope, buildBuiltInPersistenceMigrationRegistry().migrate(envelope))
    }

    /** 第 1 版的權威狀態換成目前的牌種與牌河識別碼，歷史記錄快照留給自己的升級鏈。 */
    @Test
    fun `a version 1 state uses the current tile and discard pile ids`() {
        val state = Json.parseToJsonElement("""{"games":{"a":{"wall":[$OLD_TILE,$OTHER_TILE],"pile":$OLD_PILE}},"historyRecordingState":{"formatVersion":1,"pendingEvents":[$OLD_TILE]}}""").jsonObject
        val expected = """{"games":{"a":{"wall":[$NEW_TILE,$OTHER_TILE],"pile":$NEW_PILE}},"historyRecordingState":{"formatVersion":1,"pendingEvents":[$OLD_TILE]}}"""

        val migrated = buildBuiltInPersistenceMigrationRegistry().migrate(PersistenceEnvelopeDto(schemaVersion = 1, state = state))

        assertEquals(PersistenceSchema.CURRENT_VERSION, migrated.schemaVersion)
        assertEquals(expected, migrated.state.toString())
    }

    /** 第 1 版的歷史記錄快照中，待寫事件與最近接收的批次的改寫與單獨保存的事件相同。 */
    @Test
    fun `version 1 events change the same way in a snapshot and on their own`() {
        val oldEvent = """{"sequence":1,"fact":{"tile":$OLD_TILE,"pile":$OLD_PILE}}"""
        val newEvent = """{"sequence":1,"fact":{"tile":$NEW_TILE,"pile":$NEW_PILE}}"""
        fun snapshot(version: Int, event: String) = """{"formatVersion":$version,"pendingEvents":[$event],"transfersByMatchId":{"m":{"nextSequence":2,"lastAcceptedBatch":[$event]}}}"""

        val recording = buildBuiltInHistoryRecordingMigrations().migrateJson(Json.parseToJsonElement(snapshot(1, oldEvent)).jsonObject, "formatVersion")

        assertEquals(snapshot(HistoryRecordingPersistenceDto.FORMAT_VERSION, newEvent), recording.toString())
        assertEquals(newEvent, buildBuiltInHistoryEventMigrations().migrate(1, Json.parseToJsonElement(oldEvent).jsonObject).toString())
    }

    /** 只更動完整的擴充牌與牌河封套；擴充自己的資料即使用了相同的欄位名稱或文字也保持原樣。 */
    @Test
    fun `data that only looks similar is left alone`() {
        listOf(
            """{"typeId":"mahjongcraft:taiwan/spring"}""",
            """{"type":"extension","typeId":"mahjongcraft:taiwan/spring","extra":1}""",
            """{"type":"other","typeId":"mahjongcraft:taiwan/spring"}""",
            """{"type":"extension","typeId":"mahjongcraft:taiwan/springs"}""",
            """{"type":"extension","typeId":1}""",
            """{"typeKey":"mahjongcraft:taiwan/discard_pile"}""",
            """{"typeKey":"mahjongcraft:riichi/discard_pile","payload":{}}""",
            """{"areaId":"mahjongcraft:taiwan/flowers","note":"mahjongcraft:taiwan/spring"}""",
        ).forEach { text -> assertEquals(text, Json.parseToJsonElement(text).withCurrentPersistenceIds().toString()) }
    }

    /** 每張舊花牌都對應到同名的共用花牌，不經過升級鏈的保存資料也一樣。 */
    @Test
    fun `every old flower tile is read as the shared one`() {
        FlowerTiles.ALL.forEach { id ->
            val old = TilePersistenceDto.Extension(id.toString().replace("flower/", "taiwan/"))
            assertEquals(Tile.Extension(id), old.toDomain())
        }
    }

    /** 新舊識別碼的範例資料。 */
    private companion object {
        /** 舊識別碼的花牌。 */
        const val OLD_TILE: String = """{"type":"extension","typeId":"mahjongcraft:taiwan/plum"}"""

        /** 目前識別碼的花牌。 */
        const val NEW_TILE: String = """{"type":"extension","typeId":"mahjongcraft:flower/plum"}"""

        /** 沒有更名的擴充牌。 */
        const val OTHER_TILE: String = """{"type":"extension","typeId":"test:plum"}"""

        /** 舊識別碼的牌河，裡面有一張花牌。 */
        const val OLD_PILE: String = """{"typeKey":"mahjongcraft:taiwan/discard_pile","payload":{"entries":[$OLD_TILE]}}"""

        /** 目前識別碼的牌河，裡面有一張花牌。 */
        const val NEW_PILE: String = """{"typeKey":"mahjongcraft:discard_pile","payload":{"entries":[$NEW_TILE]}}"""
    }
}
