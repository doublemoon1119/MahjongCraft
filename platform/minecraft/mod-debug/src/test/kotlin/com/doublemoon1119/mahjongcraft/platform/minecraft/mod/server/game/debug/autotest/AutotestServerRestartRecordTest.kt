package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** 固定重開紀錄中交接相關欄位的 JSON 格式，比對工具依這些欄位把兩段報告接起來。 */
class AutotestServerRestartRecordTest {
    /** 重開紀錄以固定的欄位名稱寫出格式版本、runId、模組名稱與交接識別碼。 */
    @Test
    fun `the restart record writes its version, run, target and handoff`() {
        val encoded = Json.parseToJsonElement(Json.encodeToString(AutotestServerRestartRecord.serializer(), record)).jsonObject

        assertEquals(1, AutotestServerRestartRecord.SCHEMA)
        assertEquals("1", encoded.getValue("schema").jsonPrimitive.content)
        assertEquals("run", encoded.getValue("runId").jsonPrimitive.content)
        assertEquals("minecraft_v1.21.1_fabric", encoded.getValue("target").jsonPrimitive.content)
        assertEquals("handoff", encoded.getValue("handoffId").jsonPrimitive.content)
        assertEquals(record, Json.decodeFromString(AutotestServerRestartRecord.serializer(), encoded.toString()))
    }

    /** 屬於這一輪、這個模組與第一段報告的交接時通過。 */
    @Test
    fun `a record of this run, target and handoff passes`() {
        record.requireHandoff(runId = "run", target = TARGET, startHandoffId = "handoff")
    }

    /** 格式版本、runId、模組名稱或交接識別碼任何一個不同都拒絕，訊息寫明哪一項不同。 */
    @Test
    fun `a record of another version, run, target or handoff is rejected`() {
        val cases = listOf(
            record.copy(schema = 2) to "schema 2",
            record.copy(runId = "other") to "run other",
            record.copy(target = "minecraft_v1.20.1_forge") to "minecraft_v1.20.1_forge",
            record.copy(handoffId = "other") to "handoff other",
        )
        for ((candidate, reason) in cases) {
            val failure = assertFailsWith<IllegalStateException> { candidate.requireHandoff(runId = "run", target = TARGET, startHandoffId = "handoff") }
            assertTrue(failure.message.orEmpty().contains(reason), failure.message)
        }
        val missing = assertFailsWith<IllegalStateException> { record.requireHandoff(runId = "run", target = TARGET, startHandoffId = null) }
        assertTrue(missing.message.orEmpty().contains("start phase report has null"), missing.message)
    }

    private companion object {
        /** 測試用的模組名稱。 */
        const val TARGET = "minecraft_v1.21.1_fabric"

        /** 屬於 `run`、[TARGET] 與交接 `handoff` 的紀錄。 */
        val record = AutotestServerRestartRecord(
            schema = AutotestServerRestartRecord.SCHEMA,
            runId = "run",
            target = TARGET,
            handoffId = "handoff",
            tables = emptyList(),
            decision = AutotestServerDecisionRecord(tableId = "table", playerId = "player", baseRemainingMillis = 0, reserveRemainingMillis = 17_750),
            spawnChunkX = 0,
            spawnChunkZ = 0,
            waitingSeat = AutotestServerSeatRecord(tableId = "waiting", playerId = "host"),
            collisionTile = "tile",
        )
    }
}
