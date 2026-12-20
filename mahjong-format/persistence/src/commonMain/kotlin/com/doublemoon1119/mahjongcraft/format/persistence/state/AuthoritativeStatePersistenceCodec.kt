package com.doublemoon1119.mahjongcraft.format.persistence.state

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.format.persistence.core.PersistenceEnvelopeDto
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.format.persistence.core.requireNoDuplicateJsonKeys
import com.doublemoon1119.mahjongcraft.format.persistence.history.SkippedHistoryEventReporter
import com.doublemoon1119.mahjongcraft.format.persistence.migration.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.migration.PersistenceMigrationRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.migration.buildBuiltInHistoryRecordingMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.migration.buildBuiltInPersistenceMigrationRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.migration.migrateJson
import com.doublemoon1119.mahjongcraft.format.persistence.registry.PersistenceRegistries
import com.doublemoon1119.mahjongcraft.logic.component.table.platform.AuthoritativeComponentValidator
import kotlinx.serialization.json.JsonObject

/**
 * 權威狀態的 JSON 編解碼、版本遷移與 DTO 對應，不依賴平台 API。
 *
 * - 各版本、各載入器的轉接層只需保存 [encode] 回傳的字串。
 * - 讀取時把 [decode] 的結果載入共用狀態儲存。
 *
 * @property registries 可擴充領域型別的持久化註冊表集合。
 * @property componentValidator 與正式寫入共用的完整組件驗證，不補建缺少的值。
 * @property skippedHistoryEventReporter 接收保存或讀取時因無法轉換而略過的待寫歷史事件。
 * @property migrationRegistry schema 版本遷移註冊表。
 * @property historyRecordingMigrations 狀態中歷史記錄快照的升級鏈，在封套升級之後、解碼權威狀態之前執行。
 */
class AuthoritativeStatePersistenceCodec(
    private val registries: PersistenceRegistries,
    private val componentValidator: AuthoritativeComponentValidator,
    private val skippedHistoryEventReporter: SkippedHistoryEventReporter,
    private val migrationRegistry: PersistenceMigrationRegistry = buildBuiltInPersistenceMigrationRegistry(),
    private val historyRecordingMigrations: ConsecutiveMigrations<JsonObject> = buildBuiltInHistoryRecordingMigrations(),
) {
    /**
     * 將完整 Room／Game 狀態編碼成帶目前 schema version 的 JSON 字串。
     *
     * @param rooms 要保存的 Room 狀態。
     * @param games 要保存的 Game 狀態。
     * @param historyRecordingState 要保存的歷史記錄狀態，預設為空狀態。
     * @return 編碼後的權威狀態 JSON 字串。
     */
    fun encode(
        rooms: Collection<Room>,
        games: Collection<Game>,
        historyRecordingState: HistoryRecordingState = HistoryRecordingState(),
    ): String {
        games.forEach { componentValidator.validate(it.tableState) }
        val state = createAuthoritativeStatePersistenceDto(
            rooms = rooms,
            games = games,
            registries = registries,
            historyRecordingState = historyRecordingState,
            skippedHistoryEventReporter = skippedHistoryEventReporter,
        )
        return persistenceJson.encodeToString(PersistenceEnvelopeDto.serializer(), state.toEnvelope())
    }

    /**
     * 將 JSON 字串 migration 至目前 schema，驗證後還原完整 Room／Game 狀態。
     *
     * 依序執行：
     *
     * - 解碼封套之前先讀出 schema version，拒絕較新或升級鏈不完整的存檔。
     * - 升級封套中的權威狀態。
     * - 升級狀態中的歷史記錄快照，再解碼權威狀態。
     *
     * 任何物件重複使用同一個鍵時拒絕載入，不讓同鍵的兩筆資料被合併成一筆。
     *
     * @param encoded 權威狀態 JSON 字串。
     * @return 驗證並還原的 Room、Game 與歷史記錄狀態。
     */
    fun decode(encoded: String): DecodedAuthoritativeState {
        val document = persistenceJson.parseToJsonElement(encoded)
        requireNoDuplicateJsonKeys(encoded)
        migrationRegistry.preflight(document)
        val envelope = migrationRegistry.migrate(persistenceJson.decodeFromJsonElement(PersistenceEnvelopeDto.serializer(), document))
        val state = persistenceJson.decodeFromJsonElement(AuthoritativeStatePersistenceDto.serializer(), withCurrentHistoryRecording(envelope.state))
        return DecodedAuthoritativeState(
            rooms = state.toRooms(registries.ruleConfigs),
            games = state.toGames(
                ruleConfigRegistry = registries.ruleConfigs,
                discardPileRegistry = registries.discardPiles,
                exhaustiveDrawReasonRegistry = registries.exhaustiveDrawReasons,
                extensionGameActionRegistry = registries.extensionGameActions,
                componentRegistry = registries.components,
                componentViewRegistry = registries.componentViews,
            ).also { games ->
                games.values.forEach { game ->
                    componentValidator.validate(game.tableState)
                    (game.pendingTransition as? PendingGameTransition.ConcludeRound)?.let { componentValidator.validate(it.previousTableState) }
                }
            },
            historyRecordingState = state.toHistoryRecordingState(registries, skippedHistoryEventReporter),
        )
    }

    /**
     * 把狀態中的歷史記錄快照升級到目前版本。快照不存在或不是物件時原樣回傳，由之後的解碼回報格式錯誤。
     *
     * @param state 目前 schema version 的權威狀態 JSON。
     * @return 歷史記錄快照已是目前版本的權威狀態 JSON。
     */
    private fun withCurrentHistoryRecording(state: JsonObject): JsonObject {
        val recording = state[HISTORY_RECORDING_KEY] as? JsonObject ?: return state
        val current = historyRecordingMigrations.migrateJson(recording, HISTORY_RECORDING_VERSION_KEY)
        return if (current === recording) state else JsonObject(state + (HISTORY_RECORDING_KEY to current))
    }

    /** 權威狀態 JSON 中與升級有關的欄位名稱。 */
    private companion object {
        /** 歷史記錄快照在權威狀態中的欄位名稱。 */
        const val HISTORY_RECORDING_KEY: String = "historyRecordingState"

        /** 歷史記錄快照記錄自身版本的欄位名稱。 */
        const val HISTORY_RECORDING_VERSION_KEY: String = "formatVersion"
    }
}
