package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemEvaluator
import com.doublemoon1119.mahjongcraft.flow.server.time.MonotonicClockImpl
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryQueryErrorCodeDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsConditionsDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingActionDto
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryQuerySettingsPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.ADMIN_PERMISSION_LEVEL
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ClientRequestIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.HistoryQueryLimits
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.SessionBackgroundScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryQueryAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryQueryAdmissionLimits
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryQueryExecution
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryQuerySettingsPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.errorCode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerPlayerIdentityStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldPacketHandlers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldReplyGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.hasNoOtherLiveConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.nameText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.gameServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.hasOperatorLevel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.shownName
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.PlayerStatisticsItemDisplayRegistry
import kotlinx.coroutines.flow.map
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import kotlin.time.Duration
import kotlin.uuid.toKotlinUuid

/**
 * 接收玩家對對局數據的要求：查詢、公開與分享、釘選徽章，以及尋找其他玩家。能不能查看由 [PlayerStatisticsAnswers] 判斷。
 *
 * 這些要求共用一份查詢名額，和牌譜查詢分開計算。
 *
 * @param statistics 這個存檔的對局數據。
 * @param evaluator 提供規則登記的統計項目。
 * @property configState 目前的伺服器設定。
 * @param scope 執行查詢的背景作用域。關服時直接取消。
 * @param dispatchers 提供回覆時使用的伺服器主執行緒。
 * @property json 線路序列化設定。
 * @property replyGate 建立請求的回覆對象；延後回覆只送給原要求的連線。
 * @param identities 玩家最後已知的名稱。
 * @property ruleNames 分享訊息使用的規則名稱。
 * @param networkRegistries 牌面特徵的網路轉換。
 * @param server 這個存檔的伺服器。
 * @param displays 各規則登記的進度分頁。
 */
class PlayerStatisticsQueryService(
    statistics: MatchStatisticsService,
    evaluator: PlayerStatisticsItemEvaluator,
    private val configState: MinecraftServerConfigState,
    scope: SessionBackgroundScope,
    dispatchers: CoroutineDispatchers,
    private val json: NetworkJson,
    private val replyGate: WorldReplyGate,
    identities: ServerPlayerIdentityStore,
    private val ruleNames: RuleModuleDisplayNameRegistry,
    networkRegistries: NetworkDtoRegistries,
    server: MinecraftServer,
    displays: PlayerStatisticsItemDisplayRegistry,
) {
    /** 不向玩家傳送原始查詢例外的診斷 logger。 */
    private val logger = mahjongCraftLogger(PlayerStatisticsQueryService::class)

    /** 每連線最多一份待執行工作。 */
    private val admission = HistoryQueryAdmission(limits = {
        configState.current.statistics.let { HistoryQueryAdmissionLimits(it.queryMinimumInterval, it.queryMaxOutstanding, it.queryRejectionReplyInterval) }
    })

    /** 執行查詢與取消清理。 */
    private val execution = HistoryQueryExecution(scope, dispatchers, admission, HistoryQueryLimits.timeout)

    /** 玩家目前的分享。 */
    private val shares = PlayerStatisticsShares(MonotonicClockImpl()::now)

    /** 判斷權限並組成回覆。 */
    private val answers = PlayerStatisticsAnswers(
        store = statistics::store,
        isImporting = statistics::isImporting,
        evaluator = evaluator,
        networkRegistries = networkRegistries,
        config = { configState.current.statistics },
        shares = shares,
        nameOf = identities::nameOf,
        findPlayerIds = identities::findPlayerIdsByName,
        badgesOf = PlayerBadges(server = server, displays = displays, dispatchers = dispatchers)::read,
    )

    /** 把查詢間隔的更新通知線上玩家。 */
    private val settingsPublisher = HistoryQuerySettingsPublisher(
        scope = scope,
        dispatchers = dispatchers,
        updates = configState.updates.map { it.statistics.queryMinimumInterval },
    )

    /** 自動測試用：沒有開放給其他玩家的世界也提供公開與分享。 */
    @MahjongCraftPlatformApi
    var automationTreatsWorldAsShared: Boolean = false

    /**
     * 登記要求的接收、查詢間隔的同步與斷線清理。
     *
     * @param events 這個存檔的伺服器事件登記。
     * @param packets 這個存檔的客戶端→伺服器封包處理。
     */
    fun register(events: ServerEvents, packets: WorldPacketHandlers) {
        events.onServerStarted { server -> settingsPublisher.start { interval -> server.playerList.players.forEach { sendQuerySettings(it, interval) } } }
        events.onServerStopped { settingsPublisher.stop() }
        events.onPlayerJoin { player -> sendQuerySettings(player, configState.current.statistics.queryMinimumInterval) }
        packets.on(MahjongChannels.playerStatisticsRequest) { _, player, request ->
            receive(
                player = player,
                requestId = request.requestId,
                failure = { PlayerStatisticsAnswers.failedStatistics(request, it) },
                answer = { viewer ->
                    // 對局數據本身很大時不附徽章，仍然可以查看。
                    answers.statistics(viewer, request).let { if (MahjongChannels.playerStatisticsResponse.encode(json, it) == null) it.copy(badges = null) else it }
                },
                send = { target, response -> MahjongChannels.playerStatisticsResponse.sendTo(target, json, response) },
            )
        }
        packets.on(MahjongChannels.statisticsSharingRequest) { _, player, request ->
            receive(
                player = player,
                requestId = request.requestId,
                failure = { PlayerStatisticsAnswers.failedSharing(request, it) },
                answer = { viewer -> answers.changeSharing(viewer, request) },
                send = { target, response ->
                    MahjongChannels.statisticsSharingResponse.sendTo(target, json, response)
                    if (request.action == StatisticsSharingActionDto.SHARE && response.errorCode == null) announce(target, request.conditions)
                },
            )
        }
        packets.on(MahjongChannels.statisticsBadgePinsRequest) { _, player, request ->
            receive(
                player = player,
                requestId = request.requestId,
                failure = { PlayerStatisticsAnswers.failedPins(request, it) },
                answer = { viewer -> answers.pinBadges(viewer, request) },
                send = { target, response -> MahjongChannels.statisticsBadgePinsResponse.sendTo(target, json, response) },
            )
        }
        packets.on(MahjongChannels.statisticsPlayersRequest) { server, player, request ->
            val online = server.playerList.players.associate { it.uuid.toKotlinUuid() to it.gameProfile.name }
            receive(
                player = player,
                requestId = request.requestId,
                failure = { PlayerStatisticsAnswers.failedPlayers(request, it) },
                answer = { viewer -> answers.players(viewer, online, request) },
                send = { target, response -> MahjongChannels.statisticsPlayersResponse.sendTo(target, json, response) },
            )
        }
        events.withEntryKind(WorldEntryKind.CLEANUP).onPlayerDisconnect { player ->
            if (player.hasNoOtherLiveConnection()) admission.remove(player.uuid.toKotlinUuid())
        }
    }

    /**
     * 接收一次要求，在背景處理後回覆原要求的連線。
     *
     * @param R 回覆的線路型別。
     * @param player 已驗證連線玩家。
     * @param requestId 配對識別碼。無效時不回覆。
     * @param failure 組成錯誤回覆。
     * @param answer 處理要求並組成回覆。
     * @param send 在伺服器主執行緒送出回覆。
     */
    private fun <R : Any> receive(
        player: ServerPlayer,
        requestId: String,
        failure: (HistoryQueryErrorCodeDto) -> R,
        answer: suspend (StatisticsViewer) -> R,
        send: (ServerPlayer, R) -> Unit,
    ) {
        if (!ClientRequestIds.isValid(requestId)) return
        val reply = replyGate.replyTo(player)
        val viewer = StatisticsViewer(
            playerId = reply.playerId,
            name = player.gameProfile.name,
            isAdmin = player.hasOperatorLevel(ADMIN_PERMISSION_LEVEL),
            worldIsShared = player.gameServer.isPublished || automationTreatsWorldAsShared,
        )
        execution.launch(
            principalId = reply.playerId,
            onRejected = { rejected -> send(player, failure(rejected.errorCode())) },
            canStart = { reply.currentPlayer() != null },
            query = { answer(viewer) },
            timeoutResponse = { failure(HistoryQueryErrorCodeDto.TIMEOUT) },
            failureResponse = { error ->
                logger.error("Match data request failed", error)
                failure(HistoryQueryErrorCodeDto.NOT_AVAILABLE)
            },
            isCurrentSession = { reply.currentPlayer() != null },
            send = { response -> reply.currentPlayer()?.let { send(it, response) } },
        )
    }

    /**
     * 把分享送到所有玩家的聊天室。
     *
     * @param player 分享的玩家。
     * @param conditions 分享的條件。
     */
    private fun announce(player: ServerPlayer, conditions: StatisticsConditionsDto) {
        val ruleModuleId = conditions.ruleModuleId ?: return
        val message = StatisticsShareMessage.text(
            playerName = player.shownName,
            ruleName = ruleNames.nameText(ruleModuleId),
            command = StatisticsShareMessage.command(player.uuid.toKotlinUuid(), ruleModuleId, conditions),
        )
        player.gameServer.playerList.broadcastSystemMessage(message, false)
    }

    /**
     * 公布目前的查詢間隔。
     *
     * @param player 已建立連線的玩家。
     * @param interval 查詢間隔。
     */
    private fun sendQuerySettings(player: ServerPlayer, interval: Duration) {
        MahjongChannels.statisticsQuerySettings.sendTo(player, json, HistoryQuerySettingsPayload(interval))
    }
}
