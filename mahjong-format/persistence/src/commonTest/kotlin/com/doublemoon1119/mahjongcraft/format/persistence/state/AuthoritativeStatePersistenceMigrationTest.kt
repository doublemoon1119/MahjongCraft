package com.doublemoon1119.mahjongcraft.format.persistence.state

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.format.persistence.core.PersistenceSchema
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.migration.PersistenceMigration
import com.doublemoon1119.mahjongcraft.format.persistence.migration.PersistenceMigrationRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.migration.buildBuiltInHistoryRecordingMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.migration.buildBuiltInPersistenceMigrationRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.version.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.version.MissingPersistenceMigrationException
import com.doublemoon1119.mahjongcraft.format.persistence.version.PersistenceVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.version.UnsupportedPersistenceSchemaVersionException
import com.doublemoon1119.mahjongcraft.rules.testing.bundledComponentValidator
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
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
        val saved = savedWithVersions(state = 1).editState { state ->
            state.renamed(from = RECORDING_KEY, to = OLD_RECORDING_KEY)
        }

        assertEquals(RECORDING, codec.decode(saved).historyRecordingState)
    }

    /** 較新版本的存檔在解碼封套之前就被拒絕，即使封套的形狀已經讀不懂。 */
    @Test
    fun `a newer state is refused before its envelope is read`() {
        val saved = """{"schemaVersion":${PersistenceSchema.CURRENT_VERSION + 1},"renamedState":[]}"""

        val failure = assertFailsWith<UnsupportedPersistenceSchemaVersionException> { currentCodec.decode(saved) }

        assertEquals("authoritative state", failure.formatName)
    }

    /** 升級鏈中間缺一步的存檔被拒絕。 */
    @Test
    fun `a gap in the state chain is refused`() {
        val codec = codec(
            migrationRegistry = PersistenceMigrationRegistry(currentVersion = 3, migrations = mapOf(2 to PersistenceMigration { it })),
        )

        assertFailsWith<MissingPersistenceMigrationException> { codec.decode(savedWithVersions(state = 1)) }
    }

    /** 舊版的歷史記錄快照在封套升級之後、解碼權威狀態之前升級。 */
    @Test
    fun `an older history recording runs its step before it is decoded`() {
        val codec = codec(
            historyRecordingMigrations = ConsecutiveMigrations(
                formatName = HISTORY_FORMAT,
                currentVersion = 2,
                steps = mapOf(1 to { recording: JsonObject -> recording.renamed(from = OLD_EVENTS_KEY, to = EVENTS_KEY) }),
            ),
        )
        val saved = savedWithVersions(history = 1).editState { state ->
            JsonObject(state + (RECORDING_KEY to state.getValue(RECORDING_KEY).jsonObject.renamed(from = EVENTS_KEY, to = OLD_EVENTS_KEY)))
        }

        assertEquals(RECORDING, codec.decode(saved).historyRecordingState)
    }

    /** 較新版本的歷史記錄快照被拒絕，錯誤指出是歷史記錄。 */
    @Test
    fun `a newer history recording is refused`() {
        val saved = savedWithVersions(history = HistoryRecordingPersistenceDto.FORMAT_VERSION + 1)

        val failure = assertFailsWith<UnsupportedPersistenceSchemaVersionException> { currentCodec.decode(saved) }

        assertEquals("history recording", failure.formatName)
    }

    /** 封套與歷史記錄快照都是舊版時，依版本逐步升級，封套的步驟全部先於歷史記錄的步驟。 */
    @Test
    fun `older envelope and history recording run every step in order`() {
        val trace = mutableListOf<String>()
        val codec = codec(
            migrationRegistry = PersistenceMigrationRegistry(
                currentVersion = 3,
                migrations = mapOf(
                    1 to PersistenceMigration { state -> state.renamed(from = OLDEST_RECORDING_KEY, to = OLD_RECORDING_KEY).also { trace += "state 1" } },
                    2 to PersistenceMigration { state -> state.renamed(from = OLD_RECORDING_KEY, to = RECORDING_KEY).also { trace += "state 2" } },
                ),
            ),
            historyRecordingMigrations = ConsecutiveMigrations(
                formatName = HISTORY_FORMAT,
                currentVersion = 3,
                steps = mapOf(
                    1 to { recording: JsonObject -> recording.renamed(from = OLDEST_EVENTS_KEY, to = OLD_EVENTS_KEY).also { trace += "history 1" } },
                    2 to { recording: JsonObject -> recording.renamed(from = OLD_EVENTS_KEY, to = EVENTS_KEY).also { trace += "history 2" } },
                ),
            ),
        )
        val saved = savedWithVersions(state = 1, history = 1).editState { state ->
            val recording = state.getValue(RECORDING_KEY).jsonObject.renamed(from = EVENTS_KEY, to = OLDEST_EVENTS_KEY)
            JsonObject(state + (RECORDING_KEY to recording)).renamed(from = RECORDING_KEY, to = OLDEST_RECORDING_KEY)
        }

        assertEquals(RECORDING, codec.decode(saved).historyRecordingState)
        assertEquals(listOf("state 1", "state 2", "history 1", "history 2"), trace)
    }

    /** 已是目前版本的存檔不執行任何一步。 */
    @Test
    fun `a current state runs no step`() {
        val codec = codec(
            migrationRegistry = PersistenceMigrationRegistry(currentVersion = 2, migrations = mapOf(1 to PersistenceMigration { fail() })),
            historyRecordingMigrations = ConsecutiveMigrations(formatName = HISTORY_FORMAT, currentVersion = 2, steps = mapOf(1 to { _: JsonObject -> fail() })),
        )
        val saved = savedWithVersions(state = 2, history = 2)

        assertEquals(RECORDING, codec.decode(saved).historyRecordingState)
    }

    /** 第一步存在、後面缺一步時，連第一步也不執行，錯誤指出缺的那一步；封套的缺口在解碼封套之前就被發現。 */
    @Test
    fun `a gap after a valid first step runs no step`() {
        val stateGap = codec(
            migrationRegistry = PersistenceMigrationRegistry(currentVersion = 3, migrations = mapOf(1 to PersistenceMigration { fail() })),
        )
        val historyGap = codec(
            historyRecordingMigrations = ConsecutiveMigrations(formatName = HISTORY_FORMAT, currentVersion = 3, steps = mapOf(1 to { _: JsonObject -> fail() })),
        )
        val saved = savedWithVersions(history = 1)
        val undecodableEnvelope = """{"schemaVersion":1,"renamedState":[]}"""

        val stateFailure = assertFailsWith<MissingPersistenceMigrationException> { stateGap.decode(undecodableEnvelope) }
        val historyFailure = assertFailsWith<MissingPersistenceMigrationException> { historyGap.decode(saved) }

        assertEquals(listOf(STATE_FORMAT, 2, 3), listOf(stateFailure.formatName, stateFailure.sourceVersion, stateFailure.targetVersion))
        assertEquals(listOf(HISTORY_FORMAT, 2, 3), listOf(historyFailure.formatName, historyFailure.sourceVersion, historyFailure.targetVersion))
    }

    /** 版本欄位不存在、加了引號、不是正整數或不是數字時，在任何一步之前拒絕，錯誤指出是哪一種資料。 */
    @Test
    fun `malformed versions are refused before any step`() {
        val codec = codec(
            migrationRegistry = PersistenceMigrationRegistry(currentVersion = 2, migrations = mapOf(1 to PersistenceMigration { fail() })),
            historyRecordingMigrations = ConsecutiveMigrations(formatName = HISTORY_FORMAT, currentVersion = 2, steps = mapOf(1 to { _: JsonObject -> fail() })),
        )
        val saved = currentCodec.encode(emptyList(), emptyList(), RECORDING)
        val valid = JsonPrimitive(2)

        MALFORMED_VERSIONS.forEach { (description, version) ->
            val stateFailure = assertFailsWith<PersistenceVersionException>(description) { codec.decode(saved.withVersions(state = version, history = valid)) }
            val historyFailure = assertFailsWith<PersistenceVersionException>(description) { codec.decode(saved.withVersions(state = valid, history = version)) }

            assertEquals(STATE_FORMAT, stateFailure.formatName, description)
            assertEquals(HISTORY_FORMAT, historyFailure.formatName, description)
        }
    }

    /** 後面的步驟失敗時，讀取以那個錯誤結束，不回傳只升級一半的狀態。 */
    @Test
    fun `a failing later step stops the load with its cause`() {
        val trace = mutableListOf<String>()
        val codec = codec(
            migrationRegistry = PersistenceMigrationRegistry(
                currentVersion = 3,
                migrations = mapOf(
                    1 to PersistenceMigration { state -> state.also { trace += "state 1" } },
                    2 to PersistenceMigration { throw StepFailure() },
                ),
            ),
        )

        assertFailsWith<StepFailure> { codec.decode(savedWithVersions(state = 1)) }
        assertEquals(listOf("state 1"), trace)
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
     * 寫出含 [RECORDING] 的存檔，並標上指定的版本。內容仍是目前的寫法。
     *
     * @param state 封套的版本。
     * @param history 歷史記錄快照的版本。
     * @return 存檔文字。
     */
    private fun savedWithVersions(state: Int = PersistenceSchema.CURRENT_VERSION, history: Int = HistoryRecordingPersistenceDto.FORMAT_VERSION): String = currentCodec.encode(emptyList(), emptyList(), RECORDING).withVersions(state = JsonPrimitive(state), history = JsonPrimitive(history))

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
     * 改寫存檔的封套版本與歷史記錄快照版本。
     *
     * @param state 封套的 schema version 欄位值；null 時移除欄位。
     * @param history 歷史記錄快照的版本欄位值；null 時移除欄位。
     * @return 改寫後的存檔文字。
     */
    private fun String.withVersions(state: JsonElement?, history: JsonElement?): String {
        val document = Json.parseToJsonElement(this).jsonObject
        val recording = document.getValue("state").jsonObject.getValue(RECORDING_KEY).jsonObject
        val editedRecording = if (history == null) recording - HISTORY_VERSION_KEY else recording + (HISTORY_VERSION_KEY to history)
        val editedState = JsonObject(document.getValue("state").jsonObject + (RECORDING_KEY to JsonObject(editedRecording)))
        val envelope = document + ("state" to editedState)
        return JsonObject(if (state == null) envelope - STATE_VERSION_KEY else envelope + (STATE_VERSION_KEY to state)).toString()
    }

    /**
     * 不該被執行的步驟。
     *
     * @return 不會回傳。
     */
    private fun fail(): Nothing = throw AssertionError("No step may run")

    /** 測試中升級步驟丟出的錯誤。 */
    private class StepFailure : RuntimeException("step failed")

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

        /** 假的更舊版本中歷史記錄快照的欄位名稱。 */
        const val OLDEST_RECORDING_KEY = "recordingV1"

        /** 假的更舊版本中待寫事件的欄位名稱。 */
        const val OLDEST_EVENTS_KEY = "pendingV1"

        /** 封套記錄版本的欄位名稱。 */
        const val STATE_VERSION_KEY = "schemaVersion"

        /** 歷史記錄快照記錄版本的欄位名稱。 */
        const val HISTORY_VERSION_KEY = "formatVersion"

        /** 權威狀態在錯誤中的格式名稱。 */
        const val STATE_FORMAT = "authoritative state"

        /** 歷史記錄快照在錯誤中的格式名稱。 */
        const val HISTORY_FORMAT = "history recording"

        /** 讀不出有效版本的欄位內容；null 代表欄位不存在。 */
        val MALFORMED_VERSIONS: List<Pair<String, JsonElement?>> = listOf(
            "missing" to null,
            "quoted" to JsonPrimitive("1"),
            "zero" to JsonPrimitive(0),
            "negative" to JsonPrimitive(-1),
            "fraction" to JsonPrimitive(1.5),
            "beyond Int" to JsonPrimitive(Long.MAX_VALUE),
            "null" to JsonNull,
            "object" to JsonObject(emptyMap()),
        )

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
