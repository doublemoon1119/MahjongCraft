package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlResyncReplyDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlResyncRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlUpdateRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlUpdateResultDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.BeginEpochPayloadDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryArchiveStatusRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryArchiveStatusResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryListRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryListResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundEventsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundEventsResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRuleSettingsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRuleSettingsResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistorySummaryRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistorySummaryResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverViewPayloadDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.RoomActionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayersRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayersResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingResponseDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterHistoryPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSyncPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterTargetPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigResponse
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionPreviewPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.ManagedTileClickDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.ObserverDecisionPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSelectionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSubmissionResultDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryQuerySettingsPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.participant.ResultNamesPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.PlayerIdentityPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationObstaclesDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationRequestDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.MatchResultPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.SettlementPageConfirmationDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.PlayerStatisticsPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgePinsRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgePinsResponse
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableSpaceObstructionPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderEntryPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderResetPayloadDto
import kotlinx.serialization.builtins.serializer

/** `mahjongcraft:` 命名空間下實際使用的命令、事件更新與主動快照同步頻道。 */
object MahjongChannels {
    /** 只附在已授權摘要回覆旁的當場角色資料。 */
    val aiCharacterHistory = S2CChannel("ai_character_history", AiCharacterHistoryPayload.serializer(), AiCharacterSyncPayload.MAX_BYTES)

    /** 只與已授權桌況一起送出的有界角色外觀。 */
    val aiCharacterSnapshot = S2CChannel("ai_character_snapshot", AiCharacterSyncPayload.serializer(), AiCharacterSyncPayload.MAX_BYTES)

    /** 只向追蹤者同步公開角色標記，限制為小型回應。 */
    val aiCharacterTarget = S2CChannel(
        id = "ai_character_target",
        serializer = AiCharacterTargetPayload.serializer(),
        maxPayloadBytes = 128,
    )

    /** 已公開單局事件的有界查詢要求。 */
    val historyRoundEventsRequest = C2SChannel(
        id = "history_round_events_request",
        serializer = HistoryRoundEventsRequestDto.serializer(),
        rateLimit = C2SRateLimit.HandledByReceiver,
        maxPayloadBytes = HistoryQueryLimits.REQUEST_BYTES,
    )

    /** 只含已授權交易頁及截止牌目錄的回覆。 */
    val historyRoundEventsResponse = S2CChannel("history_round_events_response", HistoryRoundEventsResponseDto.serializer(), HistoryQueryLimits.RESPONSE_BYTES)

    /** 已公開單局初始或交易後桌況的有界要求。 */
    val historyRoundStateRequest = C2SChannel(
        id = "history_round_state_request",
        serializer = HistoryRoundStateRequestDto.serializer(),
        rateLimit = C2SRateLimit.HandledByReceiver,
        maxPayloadBytes = HistoryQueryLimits.REQUEST_BYTES,
    )

    /** 完整歷史狀態或安全錯誤，不傳送任意 persistence payload。 */
    val historyRoundStateResponse = S2CChannel("history_round_state_response", HistoryRoundStateResponseDto.serializer(), HistoryQueryLimits.RESPONSE_BYTES)

    /** 加入伺服器及設定重載後同步的歷史查詢操作間隔。 */
    val historyQuerySettings = S2CChannel("history_query_settings", HistoryQuerySettingsPayload.serializer(), HistoryQueryLimits.REQUEST_BYTES)

    /** 已授權快照／歷史參與者的有界名稱呈現資料。 */
    val playerIdentity = S2CChannel("player_identity", PlayerIdentityPayload.serializer(), PlayerIdentityPayload.MAX_BYTES)

    /** 有界保存狀態要求，伺服器驗證場次與查閱身分。 */
    val historyArchiveStatusRequest = C2SChannel(
        id = "history_archive_status_request",
        serializer = HistoryArchiveStatusRequestDto.serializer(),
        rateLimit = C2SRateLimit.HandledByReceiver,
        maxPayloadBytes = HistoryQueryLimits.REQUEST_BYTES,
    )

    /** 不包含牌面或內部診斷的保存狀態回應。 */
    val historyArchiveStatusResponse = S2CChannel("history_archive_status_response", HistoryArchiveStatusResponseDto.serializer(), HistoryQueryLimits.RESPONSE_BYTES)

    /** 查詢一位玩家對局數據的要求，由伺服器判斷能不能查看。 */
    val playerStatisticsRequest = C2SChannel(
        id = "player_statistics_request",
        serializer = PlayerStatisticsRequestDto.serializer(),
        rateLimit = C2SRateLimit.HandledByReceiver,
        maxPayloadBytes = HistoryQueryLimits.REQUEST_BYTES,
    )

    /** 只送給要求者本人的對局數據與徽章。 */
    val playerStatisticsResponse = S2CChannel("player_statistics_response", PlayerStatisticsPayload.serializer(), HistoryQueryLimits.RESPONSE_BYTES)

    /** 改變自己公開範圍與分享的要求，玩家身分取自連線。 */
    val statisticsSharingRequest = C2SChannel(
        id = "statistics_sharing_request",
        serializer = StatisticsSharingRequestDto.serializer(),
        rateLimit = C2SRateLimit.HandledByReceiver,
        maxPayloadBytes = HistoryQueryLimits.REQUEST_BYTES,
    )

    /** 改變之後的公開與分享狀態。 */
    val statisticsSharingResponse = S2CChannel("statistics_sharing_response", StatisticsSharingResponseDto.serializer(), HistoryQueryLimits.REQUEST_BYTES)

    /** 改變自己釘選徽章的要求，玩家身分取自連線。 */
    val statisticsBadgePinsRequest = C2SChannel(
        id = "statistics_badge_pins_request",
        serializer = StatisticsBadgePinsRequest.serializer(),
        rateLimit = C2SRateLimit.HandledByReceiver,
        maxPayloadBytes = StatisticsBadgePinsRequest.MAX_BYTES,
    )

    /** 改變之後釘選的徽章。 */
    val statisticsBadgePinsResponse = S2CChannel("statistics_badge_pins_response", StatisticsBadgePinsResponse.serializer(), StatisticsBadgePinsRequest.MAX_BYTES)

    /** 尋找其他玩家以查看對局數據的要求。 */
    val statisticsPlayersRequest = C2SChannel(
        id = "statistics_players_request",
        serializer = StatisticsPlayersRequestDto.serializer(),
        rateLimit = C2SRateLimit.HandledByReceiver,
        maxPayloadBytes = HistoryQueryLimits.REQUEST_BYTES,
    )

    /** 其他玩家與能不能查看的有界清單。 */
    val statisticsPlayersResponse = S2CChannel("statistics_players_response", StatisticsPlayersResponseDto.serializer(), HistoryQueryLimits.RESPONSE_BYTES)

    /** 加入伺服器及設定重載後同步的對局數據查詢間隔。 */
    val statisticsQuerySettings = S2CChannel("statistics_query_settings", HistoryQuerySettingsPayload.serializer(), HistoryQueryLimits.REQUEST_BYTES)

    /** 讀取或修改伺服器設定的要求，伺服器依連線的玩家檢查權限。 */
    val serverConfigRequest = C2SChannel(
        id = "server_config_request",
        serializer = ServerConfigRequest.serializer(),
        rateLimit = C2SRateLimits.serverConfig,
        maxPayloadBytes = ServerConfigRequest.MAX_BYTES,
    )

    /** 只送給有權限的要求者的伺服器設定。 */
    val serverConfigResponse = S2CChannel("server_config_response", ServerConfigResponse.serializer(), ServerConfigRequest.MAX_BYTES)

    /** 有界歷史清單要求，不允許攜帶他人的查詢身分。 */
    val historyListRequest = C2SChannel(
        id = "history_list_request",
        serializer = HistoryListRequestDto.serializer(),
        rateLimit = C2SRateLimit.HandledByReceiver,
        maxPayloadBytes = HistoryQueryLimits.REQUEST_BYTES,
    )

    /** 有界歷史清單回應，不含手牌、牌山或原始事件。 */
    val historyListResponse = S2CChannel("history_list_response", HistoryListResponseDto.serializer(), HistoryQueryLimits.RESPONSE_BYTES)

    /** 有界單場摘要要求，伺服器仍須驗證公開條件。 */
    val historySummaryRequest = C2SChannel(
        id = "history_summary_request",
        serializer = HistorySummaryRequestDto.serializer(),
        rateLimit = C2SRateLimit.HandledByReceiver,
        maxPayloadBytes = HistoryQueryLimits.REQUEST_BYTES,
    )

    /** 有界單場摘要與局級時間索引回應。 */
    val historySummaryResponse = S2CChannel("history_summary_response", HistorySummaryResponseDto.serializer(), HistoryQueryLimits.RESPONSE_BYTES)

    /** 延遲查閱指定歷史場次開局設定的有界要求。 */
    val historyRuleSettingsRequest = C2SChannel(
        id = "history_rule_settings_request",
        serializer = HistoryRuleSettingsRequestDto.serializer(),
        rateLimit = C2SRateLimit.HandledByReceiver,
        maxPayloadBytes = HistoryQueryLimits.REQUEST_BYTES,
    )

    /** 僅包含歷史開局設定或安全錯誤碼的有界回應。 */
    val historyRuleSettingsResponse = S2CChannel("history_rule_settings_response", HistoryRuleSettingsResponseDto.serializer(), HistoryQueryLimits.RESPONSE_BYTES)

    /** 操作面板中玩家選定的決策項目。 */
    val decisionSelection = C2SChannel(
        id = "decision_selection",
        serializer = PlayerDecisionSelectionDto.serializer(),
        rateLimit = C2SRateLimits.decisionSelection,
        maxPayloadBytes = C2SRateLimits.DECISION_SELECTION_BYTES,
    )

    /** 玩家右鍵受牌局管理的牌。 */
    val managedTileClick = C2SChannel(
        id = "managed_tile_click",
        serializer = ManagedTileClickDto.serializer(),
        rateLimit = C2SRateLimits.decisionSelection,
        maxPayloadBytes = C2SRateLimits.DECISION_SELECTION_BYTES,
    )

    /** 玩家在滑鼠模式中表示結算面板的一頁看完了。 */
    val settlementPageConfirmation = C2SChannel(
        id = "settlement_page_confirmation",
        serializer = SettlementPageConfirmationDto.serializer(),
        rateLimit = C2SRateLimits.decisionSelection,
        maxPayloadBytes = C2SRateLimits.SETTLEMENT_PAGE_CONFIRMATION_BYTES,
    )

    /** 等待室內玩家送出的房間操作。 */
    val roomAction = C2SChannel(
        id = "room_action",
        serializer = RoomActionDto.serializer(),
        rateLimit = C2SRateLimits.roomAction,
        maxPayloadBytes = C2SRateLimits.ROOM_ACTION_BYTES,
    )

    /** 房主在選擇玩家的畫面發出邀請，或查詢目前哪些玩家不能邀請。 */
    val roomInvitationRequest = C2SChannel(
        id = "room_invitation_request",
        serializer = RoomInvitationRequestDto.serializer(),
        rateLimit = C2SRateLimits.roomAction,
        maxPayloadBytes = C2SRateLimits.ROOM_INVITATION_REQUEST_BYTES,
    )

    /** 回覆 [roomInvitationRequest]：房主目前不能邀請的玩家與原因。 */
    val roomInvitationObstacles = S2CChannel("room_invitation_obstacles", RoomInvitationObstaclesDto.serializer())

    /** 玩家是否接收房間邀請，加入世界與修改設定時送出。 */
    val acceptRoomInvitations = C2SChannel(
        id = "accept_room_invitations",
        serializer = Boolean.serializer(),
        rateLimit = C2SRateLimits.preferenceUpdate,
        maxPayloadBytes = C2SRateLimits.SIGNAL_BYTES,
    )

    /**
     * 玩家（重新）加入世界後，主動要求伺服器重建一份目前歸屬的房間／對局快照，見
     * `PlayerConnectionLifecycleService.onSnapshotRequested`——由客戶端自己決定「我剛加入、還沒有任何
     * 快照」這件事並主動詢問，不依賴伺服器猜測何時該推送，理由見該方法 KDoc。沒有實際內容，用
     * `Unit` 表示純粹的請求信號。
     */
    val requestSnapshot = C2SChannel(
        id = "request_snapshot",
        serializer = Unit.serializer(),
        rateLimit = C2SRateLimits.snapshotRequest,
        maxPayloadBytes = C2SRateLimits.SIGNAL_BYTES,
    )

    /**
     * 玩家重新加入世界時恢復伺服器記憶體中的自動理牌偏好。這個同步不得移動或翻起任何手牌。
     */
    val restoreAutoSortHand = C2SChannel(
        id = "restore_auto_sort_hand",
        serializer = Boolean.serializer(),
        rateLimit = C2SRateLimits.snapshotRequest,
        maxPayloadBytes = C2SRateLimits.SIGNAL_BYTES,
    )

    /**
     * 玩家實際切換「自動整理手牌」偏好時送出，見 `MahjongCraftBootstrap.registerSetAutoSortHandReceiver`／
     * `SetHandSortPreferenceUseCase`——手牌 tile entity 是伺服器端共用的實體，這個偏好必須讓伺服器
     * 知道才能實際重新排列座標，不像牌角標籤那種純客戶端疊加。
     */
    val setAutoSortHand = C2SChannel(
        id = "set_auto_sort_hand",
        serializer = Boolean.serializer(),
        rateLimit = C2SRateLimits.preferenceUpdate,
        maxPayloadBytes = C2SRateLimits.SIGNAL_BYTES,
    )

    /** 更新本局由玩家指定的自動操作集合。 */
    val automaticControlUpdate = C2SChannel(
        id = "automatic_control_update",
        serializer = AutomaticControlUpdateRequestDto.serializer(),
        rateLimit = C2SRateLimits.preferenceUpdate,
        maxPayloadBytes = C2SRateLimits.DECISION_SELECTION_BYTES,
    )

    /** 自動操作更新等不到回覆時，要求伺服器重新送出本人目前的自動操作狀態。 */
    val requestAutomaticControlSnapshot = C2SChannel(
        id = "request_automatic_control_snapshot",
        serializer = AutomaticControlResyncRequestDto.serializer(),
        rateLimit = C2SRateLimits.snapshotRequest,
        maxPayloadBytes = C2SRateLimits.AUTOMATIC_CONTROL_RESYNC_BYTES,
    )

    /** 同步一張桌子目前決策階段的倒數與操作提示。與觀察者視圖使用同一組同步輪次。 */
    val observerDecision = S2CChannel("observer_decision", ObserverDecisionPayloadDto.serializer())

    /** 開發用：不經對局，直接在客戶端顯示固定的決策提示。 */
    val decisionPreview = S2CChannel("decision_preview", DecisionPreviewPayloadDto.serializer())

    /** 回覆玩家送出的操作選擇是否被伺服器接受。 */
    val decisionSubmissionResult = S2CChannel("decision_submission_result", PlayerDecisionSubmissionResultDto.serializer())

    /** 一筆局結算的身分，緊接著由 [roundResult] 送出正文。 */
    val roundResultIdentity = S2CRoundResultIdentityChannel("round_result_identity")

    /** 和牌或流局結算的前後分數與名次，只送給結算排行中的真人玩家。前面一定先有 [roundResultIdentity]。 */
    val roundResult = S2CChannel("round_result", RoundResultPayloadDto.serializer())

    /** 一場對局的終局名次，只送給該場的真人參與者。 */
    val matchResult = S2CResultChannel("match_result", MatchResultPayloadDto.serializer(), MatchResultPayloadDto.MAX_BYTES)

    /** 解析一場對局結果聊天名稱所需的資料，在該場第一筆結果之前送出。 */
    val resultNames = S2CResultChannel("result_names", ResultNamesPayload.serializer(), ResultNamesPayload.MAX_BYTES)

    /** 開始接收一份本人手牌排列紀錄，只送給該手牌的主人。之後的項目以 [handOrderEntry] 送出。 */
    val handOrderReset = S2CChannel("hand_order_reset", HandOrderResetPayloadDto.serializer())

    /** 本人手牌排列紀錄的一個項目，只送給該手牌的主人。前面一定先有同一份紀錄的 [handOrderReset]。 */
    val handOrderEntry = S2CChannel("hand_order_entry", HandOrderEntryPayloadDto.serializer())

    /** 開始一輪新的視圖同步：客戶端清掉所有桌子的視圖，之後只接受同一輪的一般視圖；桌子的移除不受輪次限制。 */
    val beginEpoch = S2CChannel("begin_epoch", BeginEpochPayloadDto.serializer())

    /** 一張桌子的觀察者視圖：一般更新只在同一輪次套用，整份替換帶來的元件；桌子的這一次登記被移除時送出不帶輪次、不比對輪次的移除。 */
    val observerView = S2CChannel("observer_view", ObserverViewPayloadDto.serializer())

    /** 回覆點擊、離房或被移出房間：以這個位置開啟桌子畫面。桌子內容由觀察者視圖提供。 */
    val tableOccupancy = S2CChannel("table_occupancy", TableOccupancyPayloadDto.serializer())

    /** 等待開局的桌子被擋住的擺牌格，送給該房間的成員。格子為空時清除該桌的標示。 */
    val tableSpaceObstruction = S2CChannel("table_space_obstruction", TableSpaceObstructionPayloadDto.serializer())

    /** 回覆自動操作集合更新的權威結果。 */
    val automaticControlUpdateResult = S2CChannel(
        id = "automatic_control_update_result",
        serializer = AutomaticControlUpdateResultDto.serializer(),
    )

    /** 回覆自動操作的重新同步請求。 */
    val automaticControlResyncReply = S2CChannel(
        id = "automatic_control_resync_reply",
        serializer = AutomaticControlResyncReplyDto.serializer(),
    )
}
