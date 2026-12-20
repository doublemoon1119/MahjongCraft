package com.doublemoon1119.mahjongcraft.format.persistence.state

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.format.persistence.migration.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.migration.MissingPersistenceMigrationException
import com.doublemoon1119.mahjongcraft.format.persistence.migration.PersistenceMigration
import com.doublemoon1119.mahjongcraft.format.persistence.migration.PersistenceMigrationRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.migration.UnsupportedPersistenceSchemaVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.migration.buildBuiltInHistoryRecordingMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.migration.buildBuiltInPersistenceMigrationRegistry
import com.doublemoon1119.mahjongcraft.rules.testing.bundledComponentValidator
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/**
 * 權威存檔讀取路徑上的升級：用假的兩版升級鏈確認升級步驟接在真正的讀取路徑上。
 *
 * 假的第 1 版把某個欄位改名，第 2 版是目前的寫法，升級步驟把名稱改回來。
 */
class AuthoritativeStatePersistenceMigrationTest {
    /** 舊版封套先經過升級步驟，再解碼權威狀態。 */
    @Test
    fun `an older state runs its step before it is decoded`() {
        val codec = codec(
            migrationRegistry = PersistenceMigrationRegistry(
                currentVersion = 2,
                migrations = mapOf(1 to PersistenceMigration { state -> state.renamed(from = OLD_RECORDING_KEY, to = RECORDING_KEY) }),
            ),
        )
        val saved = currentCodec.encode(emptyList(), emptyList(), RECORDING).editState { state ->
            state.renamed(from = RECORDING_KEY, to = OLD_RECORDING_KEY)
        }

        assertEquals(RECORDING, codec.decode(saved).historyRecordingState)
    }

    /** 較新版本的存檔在解碼封套之前就被拒絕，即使封套的形狀已經讀不懂。 */
    @Test
    fun `a newer state is refused before its envelope is read`() {
        val saved = """{"schemaVersion":2,"renamedState":[]}"""

        val failure = assertFailsWith<UnsupportedPersistenceSchemaVersionException> { currentCodec.decode(saved) }

        assertEquals("authoritative state", failure.formatName)
    }

    /** 升級鏈中間缺一步的存檔被拒絕。 */
    @Test
    fun `a gap in the state chain is refused`() {
        val codec = codec(
            migrationRegistry = PersistenceMigrationRegistry(currentVersion = 3, migrations = mapOf(2 to PersistenceMigration { it })),
        )

        assertFailsWith<MissingPersistenceMigrationException> { codec.decode(currentCodec.encode(emptyList(), emptyList())) }
    }

    /** 舊版的歷史記錄快照在封套升級之後、解碼權威狀態之前升級。 */
    @Test
    fun `an older history recording runs its step before it is decoded`() {
        val codec = codec(
            historyRecordingMigrations = ConsecutiveMigrations(
                formatName = "history recording",
                currentVersion = 2,
                steps = mapOf(1 to { recording: JsonObject -> recording.renamed(from = OLD_EVENTS_KEY, to = EVENTS_KEY) }),
            ),
        )
        val saved = currentCodec.encode(emptyList(), emptyList(), RECORDING).editState { state ->
            JsonObject(state + (RECORDING_KEY to state.getValue(RECORDING_KEY).jsonObject.renamed(from = EVENTS_KEY, to = OLD_EVENTS_KEY)))
        }

        assertEquals(RECORDING, codec.decode(saved).historyRecordingState)
    }

    /** 較新版本的歷史記錄快照被拒絕，錯誤指出是歷史記錄。 */
    @Test
    fun `a newer history recording is refused`() {
        val saved = currentCodec.encode(emptyList(), emptyList(), RECORDING).editState { state ->
            val recording = state.getValue(RECORDING_KEY).jsonObject
            JsonObject(state + (RECORDING_KEY to JsonObject(recording + ("formatVersion" to JsonPrimitive(2)))))
        }

        val failure = assertFailsWith<UnsupportedPersistenceSchemaVersionException> { currentCodec.decode(saved) }

        assertEquals("history recording", failure.formatName)
    }

    /** 用目前內建升級鏈寫出存檔的 codec。 */
    private val currentCodec = codec()

    /**
     * 建立指定升級鏈的 codec。
     *
     * @param migrationRegistry 權威狀態的升級鏈。
     * @param historyRecordingMigrations 歷史記錄快照的升級鏈。
     * @return 使用內建 mapper 的 codec。
     */
    private fun codec(
        migrationRegistry: PersistenceMigrationRegistry = buildBuiltInPersistenceMigrationRegistry(),
        historyRecordingMigrations: ConsecutiveMigrations<JsonObject> = buildBuiltInHistoryRecordingMigrations(),
    ) = AuthoritativeStatePersistenceCodec(
        registries = bundledPersistenceRegistries(),
        componentValidator = bundledComponentValidator(),
        skippedHistoryEventReporter = failOnSkippedHistoryEvent,
        migrationRegistry = migrationRegistry,
        historyRecordingMigrations = historyRecordingMigrations,
    )

    /**
     * 改寫存檔中的權威狀態，其他欄位不變。
     *
     * @param edit 改寫權威狀態 JSON 的函式。
     * @return 改寫後的存檔文字。
     */
    private fun String.editState(edit: (JsonObject) -> JsonObject): String {
        val document = Json.parseToJsonElement(this).jsonObject
        return JsonObject(document + ("state" to edit(document.getValue("state").jsonObject))).toString()
    }

    /**
     * 把欄位改名，保留其他欄位。
     *
     * @param from 原本的欄位名稱。
     * @param to 新的欄位名稱。
     * @return 改名後的 JSON 物件。
     */
    private fun JsonObject.renamed(from: String, to: String): JsonObject {
        val value: JsonElement = getValue(from)
        return JsonObject((this - from) + (to to value))
    }

    /** 測試用的欄位名稱與歷史記錄。 */
    private companion object {
        /** 歷史記錄快照在權威狀態中的欄位名稱。 */
        const val RECORDING_KEY = "historyRecordingState"

        /** 假的舊版中歷史記錄快照的欄位名稱。 */
        const val OLD_RECORDING_KEY = "recording"

        /** 待寫事件在歷史記錄快照中的欄位名稱。 */
        const val EVENTS_KEY = "pendingEvents"

        /** 假的舊版中待寫事件的欄位名稱。 */
        const val OLD_EVENTS_KEY = "pending"

        /** 測試的對局 ID。 */
        val MATCH_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000001")

        /** 含一筆待寫事件的歷史記錄。 */
        val RECORDING = HistoryRecordingState(
            nextSequenceByMatchId = mapOf(MATCH_ID to 2L),
            pendingEvents = listOf(
                element = HistoryOutboxEvent(
                    matchId = MATCH_ID,
                    venueId = Uuid.parse("00000000-0000-0000-0000-000000000002"),
                    roundNumber = 1,
                    sequence = 1L,
                    occurredAtEpochMillis = 123L,
                    actorPlayerId = null,
                    fact = HistoryFact.ReturnedToRoom,
                ),
            ),
        )
    }
}
