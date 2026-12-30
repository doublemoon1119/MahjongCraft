package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryLimits
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemEvaluator
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsQuery
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsVisibility
import com.doublemoon1119.mahjongcraft.flow.server.statistics.storage.MatchStatisticsStore
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.NetworkDtoConverter
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryQueryErrorCodeDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsAccessDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsConditionsDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayerRowDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayersRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayersResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingActionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftStatisticsConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.PlayerStatisticsPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadge
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgePinsRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgePinsResponse
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgesPayload
import kotlin.uuid.Uuid

/**
 * 判斷能不能查看對局數據，並組成查詢、分享與尋找玩家的回覆。
 *
 * - 自己與公開的玩家隨時可以查看。沒有公開的玩家只有分享期間可以查看，管理員則依伺服器設定。
 * - 停用查閱時所有要求都拒絕。
 * - 讀完資料後再確認一次能不能查看，讀取途中停止分享或改成只有自己時不送出資料。
 *
 * @property store 對局數據的儲存。沒有接上資料庫時為 null。
 * @property isImporting 是否正在補算過去的對局。
 * @property evaluator 提供規則登記的統計項目。
 * @property networkRegistries 牌面特徵的網路轉換。
 * @property config 目前的伺服器設定。
 * @property shares 玩家目前的分享。
 * @property nameOf 玩家最後已知的名稱。
 * @property findPlayerIds 以名稱的一部分尋找玩家。
 * @property badgesOf 讀取玩家在一個規則的徽章。規則為 null 時只有不分規則的徽章。
 */
internal class PlayerStatisticsAnswers(
    private val store: () -> MatchStatisticsStore?,
    private val isImporting: () -> Boolean,
    private val evaluator: PlayerStatisticsItemEvaluator,
    private val networkRegistries: NetworkDtoConverter,
    private val config: () -> MinecraftStatisticsConfig,
    private val shares: PlayerStatisticsShares,
    private val nameOf: (Uuid) -> String?,
    private val findPlayerIds: (String) -> Set<Uuid>,
    private val badgesOf: suspend (Uuid, String?) -> List<StatisticsBadge>,
) {
    /**
     * 查詢一位玩家的對局數據與徽章。
     *
     * @param viewer 查詢的玩家。
     * @param request 玩家的要求。
     * @return 對局數據，或不含對局數據的錯誤回覆。
     */
    suspend fun statistics(viewer: StatisticsViewer, request: PlayerStatisticsRequestDto): PlayerStatisticsPayload {
        val target = if (request.playerId == null) viewer.playerId else request.playerId?.let(Uuid::parseOrNull)
        if (!config().queryEnabled) return failedStatistics(request, HistoryQueryErrorCodeDto.QUERY_DISABLED)
        if (target == null || !request.conditions.isValid()) return failedStatistics(request, HistoryQueryErrorCodeDto.INVALID_REQUEST)
        val store = store() ?: return failedStatistics(request, HistoryQueryErrorCodeDto.NOT_AVAILABLE)
        if (access(viewer, target, visibility(store, target), config()) == null) return failedStatistics(request, HistoryQueryErrorCodeDto.ACCESS_DENIED)
        val conditions = request.conditions
        val played = store.readPlayedRuleModuleIds(target)
        val ruleModuleId = conditions.ruleModuleId ?: played.firstOrNull()
        val statistics = ruleModuleId?.let {
            store.readStatistics(target, PlayerStatisticsQuery(ruleModuleId = it, humans = conditions.humans.toDomain(), recentMatchLimit = conditions.recentMatchLimit))
        }
        val pinnedIds = store.readPinnedBadgeIds(target)
        val badges = StatisticsBadgesPayload.limit(StatisticsBadgesPayload.arrange(badgesOf(target, ruleModuleId), pinnedIds))
        val visibility = visibility(store, target)
        val settings = config()
        val access = access(viewer, target, visibility, settings) ?: return failedStatistics(request, HistoryQueryErrorCodeDto.ACCESS_DENIED)
        val response = PlayerStatisticsResponseDto(
            requestId = request.requestId,
            errorCode = null,
            playerName = if (access == StatisticsAccessDto.OWN) viewer.name else nameOf(target) ?: target.toString(),
            access = access,
            playedRuleModuleIds = played,
            ruleModuleId = ruleModuleId,
            statistics = statistics?.toDto(itemKinds = evaluator.kindsOf(ruleModuleId), patternFieldId = evaluator.patternFieldIdOf(ruleModuleId), registries = networkRegistries),
            importInProgress = isImporting(),
            recordingEnabled = settings.enabled,
            sharing = if (access == StatisticsAccessDto.OWN && viewer.worldIsShared) sharing(target, visibility, settings) else null,
        )
        return PlayerStatisticsPayload(response = response, badges = StatisticsBadgesPayload(earned = badges, pinnedIds = pinnedIds))
    }

    /**
     * 讀取一位玩家的公開範圍。
     *
     * @param store 對局數據的儲存。
     * @param playerId 玩家。
     * @return 玩家選擇的公開範圍。還沒選擇過時為伺服器的預設。
     */
    private suspend fun visibility(store: MatchStatisticsStore, playerId: Uuid): PlayerStatisticsVisibility = store.readPlayers(setOf(playerId)).getValue(playerId).visibility ?: config().defaultVisibility

    /**
     * 改變自己的公開範圍，或開始、停止分享。分享成功後由呼叫端送出聊天訊息。
     *
     * @param viewer 提出要求的玩家。
     * @param request 玩家的要求。
     * @return 動作之後的狀態，或錯誤回覆。
     */
    suspend fun changeSharing(viewer: StatisticsViewer, request: StatisticsSharingRequestDto): StatisticsSharingResponseDto {
        val settings = config()
        if (!settings.queryEnabled) return failedSharing(request, HistoryQueryErrorCodeDto.QUERY_DISABLED)
        val store = store() ?: return failedSharing(request, HistoryQueryErrorCodeDto.NOT_AVAILABLE)
        val playerId = viewer.playerId
        when (request.action) {
            StatisticsSharingActionDto.SHARE -> {
                if (!settings.sharingEnabled) return failedSharing(request, HistoryQueryErrorCodeDto.ACCESS_DENIED)
                val ruleModuleId = request.conditions.ruleModuleId
                if (!request.conditions.isValid() || ruleModuleId !in store.readPlayedRuleModuleIds(playerId)) return failedSharing(request, HistoryQueryErrorCodeDto.INVALID_REQUEST)
                if (!shares.share(playerId, settings.shareInterval, settings.shareDuration)) return failedSharing(request, HistoryQueryErrorCodeDto.RATE_LIMITED)
            }
            StatisticsSharingActionDto.STOP_SHARING -> shares.stop(playerId)
            StatisticsSharingActionDto.MAKE_PUBLIC -> store.writeVisibility(playerId, PlayerStatisticsVisibility.PUBLIC)
            StatisticsSharingActionDto.MAKE_PRIVATE -> {
                shares.stop(playerId)
                store.writeVisibility(playerId, PlayerStatisticsVisibility.ONLY_SELF)
            }
        }
        val visibility = visibility(store, playerId)
        return StatisticsSharingResponseDto(requestId = request.requestId, errorCode = null, sharing = sharing(playerId, visibility, settings))
    }

    /**
     * 以新的內容取代自己釘選的徽章。
     *
     * @param viewer 提出要求的玩家。
     * @param request 玩家的要求。
     * @return 保存的順序，或錯誤回覆。
     */
    suspend fun pinBadges(viewer: StatisticsViewer, request: StatisticsBadgePinsRequest): StatisticsBadgePinsResponse {
        if (!config().queryEnabled) return failedPins(request, HistoryQueryErrorCodeDto.QUERY_DISABLED)
        if (!request.isValid()) return failedPins(request, HistoryQueryErrorCodeDto.INVALID_REQUEST)
        val store = store() ?: return failedPins(request, HistoryQueryErrorCodeDto.NOT_AVAILABLE)
        store.writePinnedBadgeIds(viewer.playerId, request.pinnedIds)
        return StatisticsBadgePinsResponse(requestId = request.requestId, errorCode = null, pinnedIds = request.pinnedIds)
    }

    /**
     * 列出其他玩家：線上玩家在前，有輸入名稱時也列出有對局數據的離線玩家。
     *
     * @param viewer 提出要求的玩家。
     * @param online 線上玩家的名稱，以 UUID 索引。
     * @param request 玩家的要求。
     * @return 最多 [MAX_PLAYER_ROWS] 位玩家，或錯誤回覆。
     */
    suspend fun players(viewer: StatisticsViewer, online: Map<Uuid, String>, request: StatisticsPlayersRequestDto): StatisticsPlayersResponseDto {
        val settings = config()
        val query = request.nameQuery.trim()
        if (!settings.queryEnabled) return failedPlayers(request, HistoryQueryErrorCodeDto.QUERY_DISABLED)
        if (query.length > MAX_NAME_QUERY_LENGTH) return failedPlayers(request, HistoryQueryErrorCodeDto.INVALID_REQUEST)
        val store = store() ?: return failedPlayers(request, HistoryQueryErrorCodeDto.NOT_AVAILABLE)
        val rows = online.filter { (id, name) -> id != viewer.playerId && name.contains(query, ignoreCase = true) }
            .toRows(viewer, isOnline = true, store = store, settings = settings, limit = MAX_PLAYER_ROWS)
        val offline = if (query.isEmpty()) emptyMap() else (findPlayerIds(query) - online.keys - viewer.playerId).associateWith { nameOf(it) ?: it.toString() }
        return StatisticsPlayersResponseDto(
            requestId = request.requestId,
            errorCode = null,
            players = rows + offline.toRows(viewer, isOnline = false, store = store, settings = settings, limit = MAX_PLAYER_ROWS - rows.size),
        )
    }

    /**
     * 依名稱排列玩家並查詢能不能查看。離線玩家只保留有對局數據的。
     *
     * @receiver 玩家名稱，以 UUID 索引。
     * @param viewer 提出要求的玩家。
     * @param isOnline 這些玩家是否在線上。
     * @param store 對局數據的儲存。
     * @param settings 目前的伺服器設定。
     * @param limit 最多幾列。
     * @return 清單的各列。
     */
    private suspend fun Map<Uuid, String>.toRows(viewer: StatisticsViewer, isOnline: Boolean, store: MatchStatisticsStore, settings: MinecraftStatisticsConfig, limit: Int): List<StatisticsPlayerRowDto> {
        val rows = mutableListOf<StatisticsPlayerRowDto>()
        entries.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.value }).chunked(MatchStatisticsStore.MAX_PLAYER_RECORDS).forEach { chunk ->
            if (rows.size >= limit) return@forEach
            val records = store.readPlayers(chunk.map { it.key }.toSet())
            chunk.forEach { (id, name) ->
                val record = records.getValue(id)
                if (rows.size >= limit || !isOnline && !record.hasMatches) return@forEach
                val access = access(viewer, id, record.visibility ?: settings.defaultVisibility, settings)
                rows += StatisticsPlayerRowDto(playerId = id.toString(), name = name, isOnline = isOnline, access = access, hasMatches = access != null && record.hasMatches)
            }
        }
        return rows
    }

    /**
     * 判斷一位玩家能不能查看另一位玩家。
     *
     * @param viewer 查看的玩家。
     * @param target 被查看的玩家。
     * @param visibility 被查看玩家的公開範圍。
     * @param settings 目前的伺服器設定。
     * @return 可以查看的理由。不能查看時為 null。
     */
    private fun access(viewer: StatisticsViewer, target: Uuid, visibility: PlayerStatisticsVisibility, settings: MinecraftStatisticsConfig): StatisticsAccessDto? = when {
        target == viewer.playerId -> StatisticsAccessDto.OWN
        visibility == PlayerStatisticsVisibility.PUBLIC -> StatisticsAccessDto.PUBLIC
        settings.sharingEnabled && shares.remaining(target) != null -> StatisticsAccessDto.SHARED
        viewer.isAdmin && settings.allowAdminQuery -> StatisticsAccessDto.ADMIN
        else -> null
    }

    /**
     * 一位玩家目前的公開與分享狀態。
     *
     * @param playerId 玩家。
     * @param visibility 公開範圍。
     * @param settings 目前的伺服器設定。
     * @return 線路資料。
     */
    private fun sharing(playerId: Uuid, visibility: PlayerStatisticsVisibility, settings: MinecraftStatisticsConfig): StatisticsSharingDto {
        val isPublic = visibility == PlayerStatisticsVisibility.PUBLIC
        return StatisticsSharingDto(
            isPublic = isPublic,
            sharingEnabled = settings.sharingEnabled,
            shareRemainingMillis = if (isPublic || !settings.sharingEnabled) null else shares.remaining(playerId)?.inWholeMilliseconds,
            shareDurationMillis = settings.shareDuration.inWholeMilliseconds,
            shareCooldownMillis = shares.cooldown(playerId, settings.shareInterval).inWholeMilliseconds,
        )
    }

    /** 條件的規則 ID 與對局數是否合理。 */
    private fun StatisticsConditionsDto.isValid(): Boolean {
        val validRule = ruleModuleId?.let { it.isNotBlank() && it.length <= HistoryQueryLimits.MAX_RULE_ID_LENGTH } ?: true
        return validRule && recentMatchLimit?.let { it in 1..MAX_RECENT_MATCH_LIMIT } ?: true
    }

    /** 錯誤回覆與要求的上限。 */
    companion object {
        /** 要求可以指定的最近對局數上限。 */
        private const val MAX_RECENT_MATCH_LIMIT = 1000

        /** 尋找玩家的文字長度上限。 */
        private const val MAX_NAME_QUERY_LENGTH = 64

        /** 玩家清單最多回覆的玩家數。 */
        const val MAX_PLAYER_ROWS: Int = 50

        /**
         * 組成不含對局數據的錯誤回覆。
         *
         * @param request 玩家的要求。
         * @param errorCode 失敗原因。
         * @return 錯誤回覆。
         */
        fun failedStatistics(request: PlayerStatisticsRequestDto, errorCode: HistoryQueryErrorCodeDto): PlayerStatisticsPayload = PlayerStatisticsPayload(
            response = PlayerStatisticsResponseDto(
                requestId = request.requestId,
                errorCode = errorCode,
                playerName = null,
                access = null,
                playedRuleModuleIds = emptyList(),
                ruleModuleId = null,
                statistics = null,
                importInProgress = false,
                recordingEnabled = true,
                sharing = null,
            ),
            badges = null,
        )

        /**
         * 組成公開與分享的錯誤回覆。
         *
         * @param request 玩家的要求。
         * @param errorCode 失敗原因。
         * @return 錯誤回覆。
         */
        fun failedSharing(request: StatisticsSharingRequestDto, errorCode: HistoryQueryErrorCodeDto): StatisticsSharingResponseDto = StatisticsSharingResponseDto(requestId = request.requestId, errorCode = errorCode, sharing = null)

        /**
         * 組成釘選徽章的錯誤回覆。
         *
         * @param request 玩家的要求。
         * @param errorCode 失敗原因。
         * @return 錯誤回覆。
         */
        fun failedPins(request: StatisticsBadgePinsRequest, errorCode: HistoryQueryErrorCodeDto): StatisticsBadgePinsResponse = StatisticsBadgePinsResponse(requestId = request.requestId, errorCode = errorCode, pinnedIds = null)

        /**
         * 組成玩家清單的錯誤回覆。
         *
         * @param request 玩家的要求。
         * @param errorCode 失敗原因。
         * @return 錯誤回覆。
         */
        fun failedPlayers(request: StatisticsPlayersRequestDto, errorCode: HistoryQueryErrorCodeDto): StatisticsPlayersResponseDto = StatisticsPlayersResponseDto(requestId = request.requestId, errorCode = errorCode, players = emptyList())
    }
}
