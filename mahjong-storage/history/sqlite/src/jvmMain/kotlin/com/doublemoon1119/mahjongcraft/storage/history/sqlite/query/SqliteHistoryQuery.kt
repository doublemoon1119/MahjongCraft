package com.doublemoon1119.mahjongcraft.storage.history.sqlite.query

import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryAiFilter
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryIntegrityFilter
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryListRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryOutcomeFilter
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryPageDirection
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryAccess
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryScope
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistorySortDirection
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistorySortField
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStoredMatchState
import kotlin.uuid.Uuid

/** SQLite 查詢可用的排序欄位。 */
enum class SqliteHistorySortField {
    /** 依終局時間排序。 */
    ENDED_AT,

    /** 依對局持續時間排序。 */
    DURATION,

    /** 依查詢玩家的最終名次排序。 */
    OWN_RANK,

    /** 依查詢玩家的最終分數排序。 */
    OWN_SCORE,
}

/** SQLite 查詢的排序方向。 */
enum class SqliteHistorySortDirection {
    /** 升冪排序。 */
    ASC,

    /** 降冪排序。 */
    DESC,
}

/** SQLite 查詢從游標往哪一邊取一頁。 */
enum class SqliteHistoryPageDirection {
    /** 取游標之後的列。沒有游標時從第一列開始。 */
    AFTER,

    /** 取游標之前的列。沒有游標時取最後一頁。 */
    BEFORE,
}

/** 對局是否正常完成或由終端證據確認中斷。 */
enum class SqliteHistoryOutcomeFilter {
    /** 只包含正常完成的對局。 */
    NORMAL_COMPLETED,

    /** 只包含已確認中斷的對局。 */
    INTERRUPTED,
}

/** 封存摘要實際記錄的結束狀態。 */
enum class SqliteHistoryMatchOutcome {
    /** 權威流程確認正常完成。 */
    COMPLETED,

    /** 有可靠終端證據但未完成完整 Replay。 */
    INTERRUPTED,
}

/** 是否包含 AI 參與者的篩選。 */
enum class SqliteHistoryAiFilter {
    /** 只包含有 AI 的對局。 */
    CONTAINS_AI,

    /** 只包含沒有 AI 的對局。 */
    NO_AI,
}

/** 對局 Replay 完整性篩選。 */
enum class SqliteHistoryIntegrityFilter {
    /** 只包含完整 Replay。 */
    COMPLETE,

    /** 只包含有可靠終止證據但缺少完整 Replay 的摘要。 */
    INCOMPLETE,
}

/**
 * 已驗證且已綁定權限範圍的 SQLite 查詢。
 *
 * @property playerId 查詢玩家 UUID。全部範圍查詢時為 null。
 * @property includeAll 是否查詢所有已發布對局。
 * @property sortField 排序欄位。
 * @property sortDirection 排序方向。
 * @property ruleId 規則 ID 篩選。null 表示不篩選。
 * @property outcome 終局狀態篩選。null 表示不篩選。
 * @property aiFilter AI 參與者篩選。null 表示不篩選。
 * @property integrityFilter Replay 完整性篩選。null 表示不篩選。
 * @property endedAtLowerInclusive 終局時間下界，包含此值。
 * @property endedAtUpperExclusive 終局時間上界，不包含此值。
 * @property minimumRank 名次下界，包含此值。
 * @property maximumRank 名次上界，包含此值。
 * @property pageSize 單頁筆數。
 * @property cursor 延續的 keyset 游標。沒有游標時從第一列或最後一列開始。
 * @property direction 從游標往哪一邊取一頁。
 * @property excludedMatchIds 不可公開的活動或轉移中對局。
 * @property matchId 僅查詢指定對局時使用的 UUID。清單查詢為 null。
 * @property participantIds 名稱篩選解析出的玩家 UUID。null 表示不限制參與者名稱。
 */
data class SqliteHistoryQuery(
    val playerId: String?,
    val includeAll: Boolean,
    val sortField: SqliteHistorySortField,
    val sortDirection: SqliteHistorySortDirection,
    val ruleId: String? = null,
    val outcome: SqliteHistoryOutcomeFilter? = null,
    val aiFilter: SqliteHistoryAiFilter? = null,
    val integrityFilter: SqliteHistoryIntegrityFilter? = null,
    val endedAtLowerInclusive: Long? = null,
    val endedAtUpperExclusive: Long? = null,
    val minimumRank: Int? = null,
    val maximumRank: Int? = null,
    val pageSize: Int = 20,
    val cursor: SqliteHistoryCursor? = null,
    val direction: SqliteHistoryPageDirection = SqliteHistoryPageDirection.AFTER,
    val excludedMatchIds: Set<String> = emptySet(),
    val matchId: String? = null,
    val participantIds: Set<String>? = null,
)

/**
 * 不依賴資料列位置的 keyset 游標。
 *
 * @property sortValue 上一列的排序值。null 排序值以 [nullBucket] 表示。
 * @property matchId 上一列的對局 ID，用於同值穩定排序。
 * @property nullBucket 上一列是否屬於 null 排序群組。
 */
data class SqliteHistoryCursor(
    val sortValue: Long?,
    val matchId: String,
    val nullBucket: Boolean,
)

/**
 * SQLite 查詢回傳的安全摘要。
 *
 * @property matchId 對局 UUID。
 * @property tableId 保存 metadata 的牌桌 UUID。
 * @property state 完整或已確認中斷狀態。
 * @property outcome 權威終端狀態。與 Replay 完整性分開保存。
 * @property startedAtEpochMillis 開始時間。無法證實時為 null。
 * @property endedAtEpochMillis 終局或中止確認時間。
 * @property ruleId 規則 ID。未知時為 null。
 * @property durationMillis 對局持續時間。未知時為 null。
 * @property participants 公開的參與者摘要。
 * @property ownFinalScore 查詢玩家的最終分數。未知時為 null。
 * @property ownFinalRank 查詢玩家的最終名次。未知時為 null。
 * @property rounds 已知的局級摘要。
 */
data class SqliteHistoryQueryEntry(
    val matchId: String,
    val tableId: String,
    val state: HistoryStoredMatchState,
    val outcome: SqliteHistoryMatchOutcome,
    val startedAtEpochMillis: Long?,
    val endedAtEpochMillis: Long?,
    val ruleId: String?,
    val durationMillis: Long?,
    val participants: List<HistoryQueryParticipant>,
    val ownFinalScore: Int?,
    val ownFinalRank: Int?,
    val rounds: List<HistoryQueryRound>,
)

/**
 * 對局摘要中可公開的參與者資訊。
 *
 * @property seatIndex 開局座位。
 * @property playerId 玩家 UUID 字串。
 * @property aiStrategyId AI 策略 ID。真人玩家為 null。
 * @property finalScore 最終分數。資料不足時為 null。
 * @property finalRank 依規則比較器計算的最終名次。資料不足時為 null。
 */
data class HistoryQueryParticipant(
    val seatIndex: Int,
    val playerId: String,
    val aiStrategyId: String?,
    val finalScore: Int?,
    val finalRank: Int?,
)

/**
 * 對局中可公開的局級時間摘要。
 *
 * @property roundNumber 實際局序號。
 * @property startedAtEpochMillis 該局開始時間。
 * @property endedAtEpochMillis 該局結束時間。
 */
data class HistoryQueryRound(
    val roundNumber: Int,
    val startedAtEpochMillis: Long?,
    val endedAtEpochMillis: Long?,
)

/**
 * 有界的 SQLite 對局摘要頁，依顯示順序排列。
 *
 * @property entries 本頁安全摘要。
 * @property nextCursor 尚有下一頁時，本頁最後一列的位置。
 * @property previousCursor 尚有上一頁時，本頁第一列的位置。
 * @property totalCount 符合篩選條件的總列數，不受游標影響。
 * @property firstEntryIndex 本頁第一筆在所有符合列中的位置，從 1 開始。空頁為 0。
 */
data class SqliteHistoryQueryPage(
    val entries: List<SqliteHistoryQueryEntry>,
    val nextCursor: SqliteHistoryCursor?,
    val previousCursor: SqliteHistoryCursor?,
    val totalCount: Int,
    val firstEntryIndex: Int,
)

/**
 * 將已授權要求映射為資料庫明確的查詢條件。
 *
 * @param access 可信查詢身分。
 * @param excluded 仍在進行或轉移中的對局。
 * @param participantIds 名稱解析出的玩家 UUID。null 不限，空集合不匹配任何對局。
 * @return 同時含身分限制與游標的 SQL 要求。
 */
internal fun HistoryListRequest.toSqliteQuery(
    access: HistoryQueryAccess,
    excluded: Set<String>,
    participantIds: Set<String>? = null,
): SqliteHistoryQuery = SqliteHistoryQuery(
    playerId = access.principalId.toString(),
    includeAll = scope == HistoryQueryScope.ALL,
    sortField = when (sortField) {
        HistorySortField.ENDED_AT -> SqliteHistorySortField.ENDED_AT
        HistorySortField.DURATION -> SqliteHistorySortField.DURATION
        HistorySortField.OWN_RANK -> SqliteHistorySortField.OWN_RANK
        HistorySortField.OWN_SCORE -> SqliteHistorySortField.OWN_SCORE
    },
    sortDirection = when (sortDirection) {
        HistorySortDirection.ASC -> SqliteHistorySortDirection.ASC
        HistorySortDirection.DESC -> SqliteHistorySortDirection.DESC
    },
    ruleId = filters.ruleId,
    outcome = when (filters.outcome) {
        HistoryOutcomeFilter.COMPLETED -> SqliteHistoryOutcomeFilter.NORMAL_COMPLETED
        HistoryOutcomeFilter.INTERRUPTED -> SqliteHistoryOutcomeFilter.INTERRUPTED
        null -> null
    },
    aiFilter = when (filters.ai) {
        HistoryAiFilter.CONTAINS_AI -> SqliteHistoryAiFilter.CONTAINS_AI
        HistoryAiFilter.NO_AI -> SqliteHistoryAiFilter.NO_AI
        null -> null
    },
    integrityFilter = when (filters.integrity) {
        HistoryIntegrityFilter.COMPLETE -> SqliteHistoryIntegrityFilter.COMPLETE
        HistoryIntegrityFilter.INCOMPLETE -> SqliteHistoryIntegrityFilter.INCOMPLETE
        null -> null
    },
    endedAtLowerInclusive = filters.endedAtFromEpochMillis,
    endedAtUpperExclusive = filters.endedAtBeforeEpochMillis,
    minimumRank = filters.ownRank?.minimum,
    maximumRank = filters.ownRank?.maximum,
    pageSize = pageSize,
    cursor = cursor?.let { SqliteHistoryCursor(it.sortValue.numericValue, it.matchId.toString(), it.sortValue.nullBucket) },
    direction = when (direction) {
        HistoryPageDirection.AFTER -> SqliteHistoryPageDirection.AFTER
        HistoryPageDirection.BEFORE -> SqliteHistoryPageDirection.BEFORE
    },
    excludedMatchIds = excluded,
    matchId = filters.matchId?.let { Uuid.parse(it).toString() },
    participantIds = participantIds,
)
