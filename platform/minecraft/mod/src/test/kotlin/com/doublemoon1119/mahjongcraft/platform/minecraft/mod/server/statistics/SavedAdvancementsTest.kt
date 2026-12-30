package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import kotlinx.serialization.SerializationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant

/** 驗證由原版的進度檔取得離線玩家完成的進度。 */
class SavedAdvancementsTest {
    /** 只取完成的進度，時間為最後達成的條件；時間無法解析時仍然算完成。 */
    @Test
    fun `completed advancements are read with their time`() {
        val saved = SavedAdvancements.completed(
            text = """
                {
                  "test:done": { "criteria": { "a": "2026-12-01 08:00:00 +0800", "b": "2026-12-02 08:00:00 +0800" }, "done": true },
                  "test:unknown_time": { "criteria": { "a": "yesterday" }, "done": true },
                  "test:started": { "criteria": { "a": "2026-12-01 08:00:00 +0800" }, "done": false },
                  "test:broken": 3,
                  "DataVersion": 3955
                }
            """.trimIndent(),
        )

        assertEquals(mapOf("test:done" to Instant.parse("2026-12-02T00:00:00Z").toEpochMilliseconds(), "test:unknown_time" to null), saved)
    }

    /** 不是 JSON 物件時回報錯誤，由呼叫端當作沒有徽章。 */
    @Test
    fun `damaged files are reported`() {
        listOf("", "{", "[]").forEach { assertFailsWith<SerializationException>(it) { SavedAdvancements.completed(it) } }
    }
}
