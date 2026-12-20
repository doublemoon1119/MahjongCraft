package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryOutboxEventPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.migration.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.migration.MissingPersistenceMigrationException
import com.doublemoon1119.mahjongcraft.format.persistence.migration.PersistenceVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.migration.UnsupportedPersistenceSchemaVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.migration.buildBuiltInHistoryEventMigrations
import kotlinx.serialization.json.JsonObject

/**
 * 讀取與比較歷史資料庫中的待寫事件。
 *
 * - 讀取時先依資料列記錄的版本把內容升級到目前版本，再解碼並核對資料列的鍵與時間欄位。
 * - 比較兩筆資料列時比較升級後的事件資料，不比較文字：不同版本或不同欄位順序寫出的同一事件視為相同。
 * - 版本較新、升級鏈缺少一步或內容無法解碼時拋出例外；呼叫端保留該列並回報，不影響其他場次。只因版本讀不懂的失敗以
 *   [isVersionUnreadable] 區分，不當成缺口。
 *
 * @property migrations 單筆歷史事件的升級鏈。
 */
internal class PendingHistoryEvents(private val migrations: ConsecutiveMigrations<JsonObject> = buildBuiltInHistoryEventMigrations()) {
    /**
     * 把一筆權威事件編碼成以目前版本寫入資料庫的資料列。
     *
     * @param event 權威待寫佇列中的事件。
     * @param mapper 事件資料與權威事件之間的轉換器。
     * @return 帶有目前版本內容的資料列。
     */
    fun encode(event: HistoryOutboxEvent, mapper: HistoryRecordingPersistenceMapper): PendingHistoryRecord {
        val dto = mapper.encodePendingEvent(event)
        return PendingHistoryRecord(
            matchId = dto.matchId,
            sequence = dto.sequence,
            roundNumber = dto.roundNumber,
            occurredAtEpochMillis = dto.occurredAtEpochMillis,
            payloadVersion = migrations.currentVersion,
            payload = persistenceJson.encodeToString(HistoryOutboxEventPersistenceDto.serializer(), dto),
        )
    }

    /**
     * 把一筆資料列升級到目前版本並解碼成事件資料。
     *
     * @param record 資料庫中的待寫事件。
     * @return 目前版本的事件資料。
     * @throws IllegalArgumentException 內容不是 JSON 物件，或與資料列的鍵與時間欄位不一致時。
     * @throws IllegalStateException 版本無法升級時。
     */
    fun normalize(record: PendingHistoryRecord): HistoryOutboxEventPersistenceDto {
        val document = persistenceJson.parseToJsonElement(record.payload) as? JsonObject
            ?: throw IllegalArgumentException("History event payload is not a JSON object")
        try {
            migrations.preflight(record.payloadVersion)
        } catch (failure: UnsupportedPersistenceSchemaVersionException) {
            throw UnreadablePendingEventVersionException(failure)
        } catch (failure: MissingPersistenceMigrationException) {
            throw UnreadablePendingEventVersionException(failure)
        }
        val current = migrations.migrate(record.payloadVersion, document)
        val dto = persistenceJson.decodeFromJsonElement(HistoryOutboxEventPersistenceDto.serializer(), current)
        require(
            dto.matchId == record.matchId &&
                dto.sequence == record.sequence &&
                dto.roundNumber == record.roundNumber &&
                dto.occurredAtEpochMillis == record.occurredAtEpochMillis,
        ) { "History event payload does not match its SQLite envelope" }
        return dto
    }

    /**
     * 把一筆資料列升級、解碼成權威事件。
     *
     * @param record 資料庫中的待寫事件。
     * @param mapper 事件資料與權威事件之間的轉換器。
     * @return 權威事件。
     */
    fun decode(record: PendingHistoryRecord, mapper: HistoryRecordingPersistenceMapper): HistoryOutboxEvent = mapper.decodePendingEvent(normalize(record))

    /**
     * 判斷兩筆資料列是否為同一事件：鍵相同，且內容完全相同或升級後的事件資料相同。
     *
     * @param stored 資料庫中已有的資料列。
     * @param incoming 準備寫入或比對的資料列。
     * @return 是同一事件時為 `true`。
     * @throws IllegalArgumentException 見 [normalize]。
     * @throws IllegalStateException 見 [normalize]。
     */
    fun sameEvent(stored: PendingHistoryRecord, incoming: PendingHistoryRecord): Boolean = stored.matchId == incoming.matchId &&
        stored.sequence == incoming.sequence &&
        (stored == incoming || normalize(stored) == normalize(incoming))

    /**
     * 判斷讀取失敗是否只因為這個版本的程式不認得資料列的版本：升級前檢查資料列的版本時，版本比目前新，或升級鏈缺少其中一步。
     *
     * 這類資料列的內容沒有損壞，能讀懂它的版本之後仍可封存，因此不當成缺口；其他失敗（內容損壞、版本無效、與資料列的
     * 欄位不一致）表示事件已經遺失，當成缺口。
     *
     * @param failure [normalize] 或 [decode] 拋出的例外。
     * @return 只因版本讀不懂時為 `true`。
     */
    fun isVersionUnreadable(failure: Throwable): Boolean = failure is UnreadablePendingEventVersionException

    /**
     * 資料列自己的版本在升級前檢查時被拒絕：版本比目前新，或升級鏈缺少其中一步。升級步驟執行中拋出的同類例外不包裝，
     * 照一般讀取失敗處理。
     *
     * @param cause 版本檢查的例外。
     */
    private class UnreadablePendingEventVersionException(cause: PersistenceVersionException) : IllegalStateException(cause.message, cause)
}
