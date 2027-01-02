package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryAccess
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryScope
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistorySummaryRequest
import com.doublemoon1119.mahjongcraft.flow.server.game.history.GetHistoryRoundEventsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.history.GetHistoryRoundStatesUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.history.GetHistoryRuleSettingsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.history.GetHistorySummaryUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.history.ListHistoryUseCase
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryManagementResult
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryArchiveStatusDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryArchiveStatusRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryArchiveStatusResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryListRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryListResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryQueryErrorCodeDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryQueryScopeDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundEventsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundEventsResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRuleSettingsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRuleSettingsResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistorySummaryRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistorySummaryResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.decodeHistoryCursor
import com.doublemoon1119.mahjongcraft.format.protocol.message.encode
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterHistoryPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshotCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSyncPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.toNetworkDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.environment.MinecraftEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryQuerySettingsPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.ADMIN_PERMISSION_LEVEL
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ClientRequestIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.HistoryQueryLimits
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.SessionBackgroundScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.PlayerIdentitySender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerPlayerIdentityStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.PlayerReplyTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldPacketHandlers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldReplyGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.hasNoOtherLiveConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.hasOperatorLevel
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryOutboxWriter
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.archiveStatus
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.confirmRoundPublication
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.encodedCharacterAppearances
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 接收連線身分的歷史查詢，限制頻率並於回覆前重新驗證權限與世界。
 *
 * @property writer 正式資料庫的唯一生命週期。
 * @property configState 目前有效的查詢政策。
 * @property store 檢查尚在進行及轉移中的權威對局。
 * @param scope 執行非同步查詢與設定同步的背景作用域。查詢只讀，關服時直接取消。世界有效性由 writer session 另行驗證。
 * @param dispatchers 確保資料讀取及回覆分別使用 I/O 與伺服器主執行緒。
 * @property json 線路序列化設定。
 * @property networkRegistries 將已保存的規則設定映射為網路 DTO 的正式註冊表。
 * @property playerIdentities 向已授權玩家同步參與者名稱及外觀身分。
 * @property identityStore 伺服器已知的玩家名稱索引。
 * @property stressTestHistory 壓力測試範圍讀取的壓力測試資料庫。
 * @property minecraftEnvironment 只在開發環境開放壓力測試範圍。
 * @property replyGate 建立請求的回覆對象；延後回覆只送給原要求的連線。
 */
class HistoryQueryService(
    private val writer: HistoryOutboxWriter,
    private val configState: MinecraftServerConfigState,
    private val store: AuthoritativeStateStore,
    scope: SessionBackgroundScope,
    dispatchers: CoroutineDispatchers,
    private val json: NetworkJson,
    private val networkRegistries: NetworkDtoRegistries,
    private val playerIdentities: PlayerIdentitySender,
    private val identityStore: ServerPlayerIdentityStore,
    private val stressTestHistory: StressTestHistorySource,
    private val minecraftEnvironment: MinecraftEnvironment,
    private val replyGate: WorldReplyGate,
) {
    /** 不向玩家傳送原始查詢例外的診斷 logger。 */
    private val logger = mahjongCraftLogger(HistoryQueryService::class)

    /**
     * 解碼一場牌譜保存的角色外觀。單一玩家的外觀無法解碼時略過該玩家並記錄警告，不影響其他玩家與牌譜內容。
     *
     * @param matchId 外觀所屬的場次。
     * @param encoded 依玩家 ID 排列的已編碼外觀。
     * @return 成功解碼的外觀。
     */
    private fun decodeCharacterAppearances(matchId: Uuid, encoded: Map<String, String>): Map<String, AiCharacterSnapshot> = encoded.mapNotNull { (player, text) ->
        try {
            player to AiCharacterSnapshotCodec().decode(text)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (cause: Exception) {
            logger.warn("Historical character appearance is unavailable matchId={} playerId={}", matchId, player, cause)
            null
        }
    }.toMap()

    /** 每連線最多一份待執行工作，不累積查詢佇列。測試讀取它，確認玩家離線時清除紀錄。 */
    internal val admission = HistoryQueryAdmission(limits = {
        configState.current.history.let { HistoryQueryAdmissionLimits(it.queryMinimumInterval, it.queryMaxOutstanding, it.queryRejectionReplyInterval) }
    })

    /** 六類查詢共用的執行與取消清理骨架。 */
    private val execution = HistoryQueryExecution(scope, dispatchers, admission, HistoryQueryLimits.timeout)

    /** 伺服器生命週期發布的同步目標。背景設定通知只在主執行緒操作其玩家。 */
    @Volatile private var settingsServer: MinecraftServer? = null

    /** 隨 server session 重建的設定同步 publisher。 */
    private val settingsPublisher = HistoryQuerySettingsPublisher(
        scope = scope,
        dispatchers = dispatchers,
        updates = configState.updates.map { it.history.queryMinimumInterval }.distinctUntilChanged(),
    )

    /**
     * 在所屬存檔登記有界要求與斷線清理，不提供歷史寫入操作。
     *
     * @param events 這個存檔的伺服器事件登記。
     * @param packets 這個存檔的客戶端→伺服器封包處理。
     */
    fun register(events: ServerEvents, packets: WorldPacketHandlers) {
        events.onServerStarted { server ->
            settingsServer = server
            settingsPublisher.start { interval ->
                if (settingsServer === server) {
                    server.playerList.players.forEach { player ->
                        MahjongChannels.historyQuerySettings.sendTo(player, json, HistoryQuerySettingsPayload(interval))
                    }
                }
            }
        }
        events.onServerStopped { server ->
            if (settingsServer === server) {
                settingsServer = null
                settingsPublisher.stop()
            }
        }
        events.onPlayerJoin { player -> sendQuerySettings(player) }
        packets.on(MahjongChannels.historyListRequest, ::receiveList)
        packets.on(MahjongChannels.historySummaryRequest, ::receiveSummary)
        packets.on(MahjongChannels.historyRuleSettingsRequest, ::receiveRuleSettings)
        packets.on(MahjongChannels.historyArchiveStatusRequest, ::receiveArchiveStatus)
        packets.on(MahjongChannels.historyRoundEventsRequest, ::receiveRoundEvents)
        packets.on(MahjongChannels.historyRoundStateRequest, ::receiveRoundState)
        events.withEntryKind(WorldEntryKind.CLEANUP).onPlayerDisconnect { player ->
            if (player.hasNoOtherLiveConnection()) admission.remove(player.uuid.toKotlinUuid())
        }
    }

    /**
     * 同步目前有效的間隔。不將工作上限或拒絕回覆政策交由客戶端決定。
     *
     * @param player 已建立連線的玩家。
     */
    private fun sendQuerySettings(player: ServerPlayer) {
        MahjongChannels.historyQuerySettings.sendTo(player, json, HistoryQuerySettingsPayload(configState.current.history.queryMinimumInterval))
    }

    /**
     * 接收單局事件要求，共用正式查詢准入與回覆驗證。
     *
     * @param server 目前伺服器。
     * @param player 已驗證連線玩家。
     * @param request 有界事件要求。
     */
    private fun receiveRoundEvents(server: MinecraftServer, player: ServerPlayer, request: HistoryRoundEventsRequestDto) {
        receiveRoundQuery(
            server = server, player = player, requestId = request.requestId, matchId = request.matchId, wireScope = request.scope,
            failure = { HistoryRoundEventsResponseDto(request.requestId, request.matchId, request.roundNumber, request.startTransactionIndex, errorCode = it, events = null) },
            query = { access, repository ->
                when (val result = GetHistoryRoundEventsUseCase(repository, ::policy)(access, request.toDomain())) {
                    is HistoryQueryResult.Failure -> HistoryRoundEventsResponseDto(request.requestId, request.matchId, request.roundNumber, request.startTransactionIndex, errorCode = result.error.code.toDto(), events = null)
                    is HistoryQueryResult.Success -> boundedHistoryRoundEvents(request, result.value, json, networkRegistries)
                }
            },
            hasContent = { it.events != null },
            participants = { it.events?.identity?.players.orEmpty().filter { identity -> identity.aiStrategyId == null }.mapNotNull { identity -> identity.playerId } },
            send = { target, response -> MahjongChannels.historyRoundEventsResponse.sendTo(target, json, response) },
        )
    }

    /**
     * 接收從指定位置起連續幾個位置的桌況要求，不建立可操作的遊戲狀態。
     *
     * @param server 目前伺服器。
     * @param player 已驗證連線玩家。
     * @param request 有界狀態要求。
     */
    private fun receiveRoundState(server: MinecraftServer, player: ServerPlayer, request: HistoryRoundStateRequestDto) {
        receiveRoundQuery(
            server = server, player = player, requestId = request.requestId, matchId = request.matchId, wireScope = request.scope,
            failure = { HistoryRoundStateResponseDto(request.requestId, request.matchId, request.roundNumber, request.position, errorCode = it, states = emptyList()) },
            query = { access, repository ->
                when (val result = GetHistoryRoundStatesUseCase(repository, ::policy)(access, request.toDomain())) {
                    is HistoryQueryResult.Failure -> HistoryRoundStateResponseDto(request.requestId, request.matchId, request.roundNumber, request.position, errorCode = result.error.code.toDto(), states = emptyList())
                    is HistoryQueryResult.Success -> boundedHistoryRoundStates(request, result.value, json, networkRegistries)
                }
            },
            hasContent = { it.states.isNotEmpty() },
            participants = { it.states.firstOrNull()?.identity?.players.orEmpty().filter { identity -> identity.aiStrategyId == null }.mapNotNull { identity -> identity.playerId } },
            send = { target, response -> MahjongChannels.historyRoundStateResponse.sendTo(target, json, response) },
        )
    }

    /**
     * 執行單局查詢的共同生命週期，同一 deadline 內完成讀取、預算與公開確認。
     *
     * @param R 線路回覆型別。
     * @param server 原伺服器。
     * @param player 原連線玩家。
     * @param requestId 原要求配對鍵。
     * @param matchId 原要求對局識別碼。
     * @param wireScope 原要求範圍，決定讀取的資料來源。
     * @param failure 不含內容的錯誤回覆建構器。
     * @param query 有界且已授權的背景查詢。
     * @param hasContent 判斷是否需再次確認公開性。
     * @param participants 只取成功內容中的真人身分。
     * @param send 主執行緒上以重驗過的目前玩家送出回覆。
     */
    private fun <R : Any> receiveRoundQuery(
        server: MinecraftServer,
        player: ServerPlayer,
        requestId: String,
        matchId: String,
        wireScope: HistoryQueryScopeDto,
        failure: (HistoryQueryErrorCodeDto) -> R,
        query: suspend (HistoryQueryAccess, WorldSessionHistoryQueryRepository) -> R,
        hasContent: (R) -> Boolean,
        participants: (R) -> Collection<String>,
        send: (ServerPlayer, R) -> Unit,
    ) {
        if (!validRequestId(requestId)) return
        val reply = replyGate.replyTo(player)
        val queryScope = wireScope.toDomain()
        val source = sourceFor(wireScope) ?: return send(player, failure(HistoryQueryErrorCodeDto.NOT_AVAILABLE))
        val access = player.queryAccess()
        val sessionId = source.writer.currentSessionId
        val accepted = admission.acquire(access.principalId)
        if (accepted !is HistoryQueryAdmission.Admission.Accepted) {
            if (admission.shouldSendRejection(access.principalId)) send(player, failure(accepted.errorCode()))
            return
        }
        execution.launchAccepted(
            principalId = access.principalId,
            token = accepted.token,
            canStart = { sameConnection(reply, source, sessionId) },
            query = {
                try {
                    val id = parseCanonicalUuid(matchId)
                    var result = query(access, WorldSessionHistoryQueryRepository(source.writer, sessionId, identityStore))
                    if (hasContent(result)) {
                        val confirmed = source.writer.confirmRoundPublication(access, id, queryScope, sessionId)
                        val invalid = confirmed.queryErrorCode() ?: (confirmed as? HistoryManagementResult.Success<*>)
                            ?.value?.let { (it as? HistoryQueryResult.Failure)?.error?.code?.toDto() }
                        if (invalid != null) result = failure(invalid)
                    }
                    result
                } catch (_: IllegalArgumentException) {
                    failure(HistoryQueryErrorCodeDto.INVALID_REQUEST)
                }
            },
            timeoutResponse = { failure(HistoryQueryErrorCodeDto.TIMEOUT) },
            failureResponse = { error ->
                logger.error("History round query failed", error)
                failure(HistoryQueryErrorCodeDto.NOT_AVAILABLE)
            },
            isCurrentSession = { sameConnection(reply, source, sessionId) },
            send = { initialResponse ->
                val requester = reply.currentPlayer() ?: return@launchAccepted
                var response = initialResponse
                val invalid = replyError(requester.queryAccess(), policy(), queryScope)
                if (invalid != null) response = failure(invalid)
                val canonicalMatchId = runCatching { Uuid.parse(matchId).toString() }.getOrNull()
                if (canonicalMatchId in activeMatches(source)) response = failure(HistoryQueryErrorCodeDto.NOT_AVAILABLE)
                sendIdentities(reply, participants(response))
                val target = reply.currentPlayer() ?: return@launchAccepted
                send(target, response)
            },
        )
    }

    /**
     * 接收單場保存狀態要求。狀態查詢與摘要查詢共用身分、session 與頻率限制。
     *
     * 回覆只含有界 request ID、固定狀態 enum 及固定錯誤 enum，欄位均有常數上限，
     * 因此不需額外套用可變內容回覆的 UTF-8 budget。
     *
     * @param server 目前伺服器。
     * @param player 已驗證連線玩家。
     * @param request 有界線路要求。
     */
    private fun receiveArchiveStatus(server: MinecraftServer, player: ServerPlayer, request: HistoryArchiveStatusRequestDto) {
        if (!validRequestId(request.requestId)) return
        val reply = replyGate.replyTo(player)
        val access = player.queryAccess()
        val initialPolicy = policy()
        val sessionId = writer.currentSessionId
        val accepted = admission.acquire(access.principalId)
        if (accepted !is HistoryQueryAdmission.Admission.Accepted) {
            if (admission.shouldSendRejection(access.principalId)) {
                MahjongChannels.historyArchiveStatusResponse.sendTo(
                    player = player,
                    json = json,
                    value = HistoryArchiveStatusResponseDto(request.requestId, HistoryArchiveStatusDto.MISSING, accepted.errorCode()),
                )
            }
            return
        }
        execution.launchAccepted(
            principalId = access.principalId,
            token = accepted.token,
            canStart = { sameConnection(reply, formalSource(), sessionId) },
            query = {
                try {
                    val matchId = parseCanonicalUuid(request.matchId)
                    when (val result = writer.archiveStatus(access, matchId, sessionId)) {
                        is HistoryManagementResult.Success -> HistoryArchiveStatusResponseDto(request.requestId, result.value.toDto(), errorCode = null)
                        else -> HistoryArchiveStatusResponseDto(request.requestId, HistoryArchiveStatusDto.MISSING, result.queryErrorCode())
                    }
                } catch (_: IllegalArgumentException) {
                    HistoryArchiveStatusResponseDto(request.requestId, HistoryArchiveStatusDto.MISSING, HistoryQueryErrorCodeDto.INVALID_REQUEST)
                }
            },
            timeoutResponse = { HistoryArchiveStatusResponseDto(request.requestId, HistoryArchiveStatusDto.MISSING, HistoryQueryErrorCodeDto.TIMEOUT) },
            failureResponse = { error ->
                logger.error("History archive status query failed", error)
                HistoryArchiveStatusResponseDto(request.requestId, HistoryArchiveStatusDto.MISSING, HistoryQueryErrorCodeDto.NOT_AVAILABLE)
            },
            isCurrentSession = { sameConnection(reply, formalSource(), sessionId) },
            send = { initialResponse ->
                val requester = reply.currentPlayer() ?: return@launchAccepted
                var response = initialResponse
                val currentPolicy = policy()
                if (!currentPolicy.queryEnabled) {
                    response = HistoryArchiveStatusResponseDto(request.requestId, HistoryArchiveStatusDto.DISABLED, errorCode = null)
                } else if (access.isAdministrator &&
                    (!requester.queryAccess().isAdministrator || initialPolicy.allowAdministratorQuery && !currentPolicy.allowAdministratorQuery)
                ) {
                    response = HistoryArchiveStatusResponseDto(request.requestId, HistoryArchiveStatusDto.DENIED, HistoryQueryErrorCodeDto.ACCESS_DENIED)
                }
                val target = reply.currentPlayer() ?: return@launchAccepted
                MahjongChannels.historyArchiveStatusResponse.sendTo(target, json, response)
            },
        )
    }

    /**
     * 接收清單要求，主執行緒取得可信身分與固定 session。
     *
     * @param server 目前伺服器。
     * @param player 已驗證連線玩家。
     * @param request 有界線路要求。
     */
    private fun receiveList(server: MinecraftServer, player: ServerPlayer, request: HistoryListRequestDto) {
        if (!validRequestId(request.requestId)) return
        val reply = replyGate.replyTo(player)
        val access = player.queryAccess()
        val source = sourceFor(request.scope) ?: return MahjongChannels.historyListResponse.sendTo(
            player = player,
            json = json,
            value = emptyHistoryListResponse(
                requestId = request.requestId,
                errorCode = HistoryQueryErrorCodeDto.NOT_AVAILABLE,
                allowAll = canQueryAll(access, policy()),
                allowStressTest = canQueryStressTest(access, policy()),
            ),
        )
        val sessionId = source.writer.currentSessionId
        val accepted = admission.acquire(access.principalId)
        if (accepted !is HistoryQueryAdmission.Admission.Accepted) {
            if (admission.shouldSendRejection(access.principalId)) {
                MahjongChannels.historyListResponse.sendTo(
                    player = player,
                    json = json,
                    value = emptyHistoryListResponse(
                        requestId = request.requestId,
                        errorCode = accepted.errorCode(),
                        allowAll = canQueryAll(access, policy()),
                        allowStressTest = canQueryStressTest(access, policy()),
                    ),
                )
            }
            return
        }
        execution.launchAccepted(
            principalId = access.principalId,
            token = accepted.token,
            canStart = { sameConnection(reply, source, sessionId) },
            query = {
                val response = try {
                    require((request.cursor?.length ?: 0) <= HistoryQueryLimits.CURSOR_LENGTH) { "History cursor exceeds its length limit" }
                    val domain = request.toDomain { it?.decodeHistoryCursor(json) }
                    val repository = WorldSessionHistoryQueryRepository(source.writer, sessionId, identityStore)
                    when (val result = ListHistoryUseCase(repository, ::policy)(access, domain)) {
                        is HistoryQueryResult.Failure -> emptyHistoryListResponse(request.requestId, result.error.code.toDto())
                        is HistoryQueryResult.Success -> boundedHistoryPage(request.requestId, result.value, domain, access.principalId, json, { it.encode(json) })
                    }
                } catch (_: IllegalArgumentException) {
                    emptyHistoryListResponse(request.requestId, HistoryQueryErrorCodeDto.INVALID_REQUEST)
                }
                val appearances = linkedMapOf<String, AiCharacterHistoryPayload>()
                var remainingBytes = AiCharacterSyncPayload.MAX_BYTES
                for (entry in response.entries) {
                    val domain = HistorySummaryRequest(parseCanonicalUuid(entry.matchId), request.scope.toDomain())
                    val result = source.writer.encodedCharacterAppearances(access, domain, sessionId)
                    val snapshots = when (result) {
                        is HistoryManagementResult.Success -> decodeCharacterAppearances(domain.matchId, result.value)
                        else -> emptyMap()
                    }
                    val allowed = entry.participants.map { it.playerId }.toSet()
                    val payload = AiCharacterHistoryPayload(request.requestId, entry.matchId, snapshots.filterKeys { it in allowed }.map { (id, appearance) -> appearance.toNetworkDto(id) })
                    val bytes = json.encodeToString(payload).encodeToByteArray().size
                    if (bytes <= remainingBytes) {
                        appearances[entry.matchId] = payload
                        remainingBytes -= bytes
                    }
                }
                PreparedCharacterList(response, appearances)
            },
            timeoutResponse = {
                PreparedCharacterList(
                    response = emptyHistoryListResponse(request.requestId, HistoryQueryErrorCodeDto.TIMEOUT),
                    appearances = emptyMap(),
                )
            },
            failureResponse = { error ->
                logger.error("History list query failed", error)
                PreparedCharacterList(
                    response = emptyHistoryListResponse(
                        requestId = request.requestId,
                        errorCode = HistoryQueryErrorCodeDto.NOT_AVAILABLE,
                        allowAll = canQueryAll(player.queryAccess(), policy()),
                        allowStressTest = canQueryStressTest(player.queryAccess(), policy()),
                    ),
                    appearances = emptyMap(),
                )
            },
            isCurrentSession = { sameConnection(reply, source, sessionId) },
            send = { initialResponse ->
                val requester = reply.currentPlayer() ?: return@launchAccepted
                var response = initialResponse.response
                val invalid = replyError(requester.queryAccess(), policy(), request.scope.toDomain())
                if (invalid != null) response = emptyHistoryListResponse(request.requestId, invalid)
                val active = activeMatches(source)
                if (response.entries.any { it.matchId in active }) {
                    response = emptyHistoryListResponse(request.requestId, HistoryQueryErrorCodeDto.NOT_AVAILABLE)
                }
                response = response.copy(
                    allowAll = canQueryAll(requester.queryAccess(), policy()),
                    allowStressTest = canQueryStressTest(requester.queryAccess(), policy()),
                )
                sendIdentities(reply, response.entries.flatMap { entry -> entry.participants.filter { it.aiStrategyId == null }.map { it.playerId } })
                val target = reply.currentPlayer() ?: return@launchAccepted
                MahjongChannels.historyListResponse.sendTo(target, json, response)
                response.entries.forEach { entry ->
                    initialResponse.appearances[entry.matchId]?.let { MahjongChannels.aiCharacterHistory.sendTo(target, json, it) }
                }
            },
        )
    }

    /**
     * 已授權清單與同頁外觀，附帶資料另有整頁位元組預算。
     *
     * @property response 原清單回覆。
     * @property appearances 依場次配對的外觀，不包含清單以外的對局。
     */
    private data class PreparedCharacterList(
        val response: HistoryListResponseDto,
        val appearances: Map<String, AiCharacterHistoryPayload>,
    )

    /**
     * 摘要與平台外觀共同完成查詢，失敗回覆不攜帶外觀。
     *
     * @property response 既有摘要線路結果。
     * @property appearances 同次查詢驗證可讀的固定角色描述。
     */
    private data class PreparedCharacterSummary(
        val response: HistorySummaryResponseDto,
        val appearances: Map<String, AiCharacterSnapshot>,
    )

    /**
     * 接收單場要求，不因任意 match ID 揭露存在與否。
     *
     * @param server 目前伺服器。
     * @param player 已驗證連線玩家。
     * @param request 有界線路要求。
     */
    private fun receiveSummary(server: MinecraftServer, player: ServerPlayer, request: HistorySummaryRequestDto) {
        if (!validRequestId(request.requestId)) return
        val reply = replyGate.replyTo(player)
        val access = player.queryAccess()
        val source = sourceFor(request.scope) ?: return MahjongChannels.historySummaryResponse.sendTo(
            player = player,
            json = json,
            value = HistorySummaryResponseDto(request.requestId, errorCode = HistoryQueryErrorCodeDto.NOT_AVAILABLE, detail = null),
        )
        val sessionId = source.writer.currentSessionId
        val accepted = admission.acquire(access.principalId)
        if (accepted !is HistoryQueryAdmission.Admission.Accepted) {
            if (admission.shouldSendRejection(access.principalId)) {
                MahjongChannels.historySummaryResponse.sendTo(player, json, HistorySummaryResponseDto(request.requestId, errorCode = accepted.errorCode(), detail = null))
            }
            return
        }
        execution.launchAccepted(
            principalId = access.principalId,
            token = accepted.token,
            canStart = { sameConnection(reply, source, sessionId) },
            query = {
                val response = try {
                    val domain = HistorySummaryRequest(parseCanonicalUuid(request.matchId), request.scope.toDomain())
                    val repository = WorldSessionHistoryQueryRepository(source.writer, sessionId, identityStore)
                    when (val result = GetHistorySummaryUseCase(repository, ::policy)(access, domain)) {
                        is HistoryQueryResult.Failure -> HistorySummaryResponseDto(request.requestId, errorCode = result.error.code.toDto(), detail = null)
                        is HistoryQueryResult.Success -> HistorySummaryResponseDto(request.requestId, result.value.toDto(), errorCode = null)
                    }
                } catch (_: IllegalArgumentException) {
                    HistorySummaryResponseDto(request.requestId, errorCode = HistoryQueryErrorCodeDto.INVALID_REQUEST, detail = null)
                }
                val appearances = if (response.detail != null) {
                    val domain = HistorySummaryRequest(parseCanonicalUuid(request.matchId), request.scope.toDomain())
                    when (val appearanceResult = source.writer.encodedCharacterAppearances(access, domain, sessionId)) {
                        is HistoryManagementResult.Success -> decodeCharacterAppearances(domain.matchId, appearanceResult.value)
                        else -> emptyMap()
                    }
                } else {
                    emptyMap()
                }
                PreparedCharacterSummary(response, appearances)
            },
            timeoutResponse = { PreparedCharacterSummary(HistorySummaryResponseDto(request.requestId, errorCode = HistoryQueryErrorCodeDto.TIMEOUT, detail = null), emptyMap()) },
            failureResponse = { error ->
                logger.error("History summary query failed", error)
                PreparedCharacterSummary(HistorySummaryResponseDto(request.requestId, errorCode = HistoryQueryErrorCodeDto.NOT_AVAILABLE, detail = null), emptyMap())
            },
            isCurrentSession = { sameConnection(reply, source, sessionId) },
            send = { initialResponse ->
                val requester = reply.currentPlayer() ?: return@launchAccepted
                var response = boundedHistorySummary(request.requestId, initialResponse.response, json)
                val invalid = replyError(requester.queryAccess(), policy(), request.scope.toDomain())
                if (invalid != null) response = HistorySummaryResponseDto(request.requestId, errorCode = invalid, detail = null)
                if (response.detail?.summary?.matchId in activeMatches(source)) response = HistorySummaryResponseDto(request.requestId, errorCode = HistoryQueryErrorCodeDto.NOT_AVAILABLE, detail = null)
                response.detail?.let { detail ->
                    sendIdentities(reply, detail.summary.participants.filter { it.aiStrategyId == null }.map { it.playerId })
                }
                val target = reply.currentPlayer() ?: return@launchAccepted
                MahjongChannels.historySummaryResponse.sendTo(target, json, response)
                response.detail?.let { detail ->
                    val allowed = detail.summary.participants.mapTo(mutableSetOf()) { it.playerId }
                    val payload = AiCharacterHistoryPayload(request.requestId, detail.summary.matchId, initialResponse.appearances.filterKeys { it in allowed }.map { (id, snapshot) -> snapshot.toNetworkDto(id) })
                    MahjongChannels.aiCharacterHistory.sendTo(target, json, payload)
                }
            },
        )
    }

    /**
     * 接收單場歷史規則設定要求。只回覆 Replay 開局 header 的設定。
     *
     * @param server 目前伺服器。
     * @param player 已驗證連線玩家。
     * @param request 有界線路要求。
     */
    private fun receiveRuleSettings(server: MinecraftServer, player: ServerPlayer, request: HistoryRuleSettingsRequestDto) {
        if (!validRequestId(request.requestId)) return
        val reply = replyGate.replyTo(player)
        val access = player.queryAccess()
        val source = sourceFor(request.scope) ?: return MahjongChannels.historyRuleSettingsResponse.sendTo(
            player = player,
            json = json,
            value = HistoryRuleSettingsResponseDto(request.requestId, errorCode = HistoryQueryErrorCodeDto.NOT_AVAILABLE, config = null),
        )
        val sessionId = source.writer.currentSessionId
        val accepted = admission.acquire(access.principalId)
        if (accepted !is HistoryQueryAdmission.Admission.Accepted) {
            if (admission.shouldSendRejection(access.principalId)) {
                MahjongChannels.historyRuleSettingsResponse.sendTo(
                    player = player,
                    json = json,
                    value = HistoryRuleSettingsResponseDto(request.requestId, errorCode = accepted.errorCode(), config = null),
                )
            }
            return
        }
        execution.launchAccepted(
            principalId = access.principalId,
            token = accepted.token,
            canStart = { sameConnection(reply, source, sessionId) },
            query = {
                try {
                    val domain = request.toDomain()
                    val repository = WorldSessionHistoryQueryRepository(source.writer, sessionId, identityStore)
                    when (val result = GetHistoryRuleSettingsUseCase(repository, ::policy)(access, domain)) {
                        is HistoryQueryResult.Failure -> HistoryRuleSettingsResponseDto(request.requestId, errorCode = result.error.code.toDto(), config = null)
                        is HistoryQueryResult.Success -> boundedHistoryRuleSettings(
                            requestId = request.requestId,
                            settings = result.value,
                            registries = networkRegistries,
                            json = json,
                            onConversionFailed = { failure ->
                                logger.warn("Rule settings of history match {} could not be sent to the client", request.matchId, failure)
                            },
                        )
                    }
                } catch (_: IllegalArgumentException) {
                    HistoryRuleSettingsResponseDto(request.requestId, errorCode = HistoryQueryErrorCodeDto.INVALID_REQUEST, config = null)
                }
            },
            timeoutResponse = { HistoryRuleSettingsResponseDto(request.requestId, errorCode = HistoryQueryErrorCodeDto.TIMEOUT, config = null) },
            failureResponse = { error ->
                logger.error("History rule settings query failed", error)
                HistoryRuleSettingsResponseDto(request.requestId, errorCode = HistoryQueryErrorCodeDto.NOT_AVAILABLE, config = null)
            },
            isCurrentSession = { sameConnection(reply, source, sessionId) },
            send = { initialResponse ->
                val requester = reply.currentPlayer() ?: return@launchAccepted
                var response = initialResponse
                val invalid = replyError(requester.queryAccess(), policy(), request.scope.toDomain())
                if (invalid != null) response = HistoryRuleSettingsResponseDto(request.requestId, errorCode = invalid, config = null)
                val requestedMatchId = runCatching { Uuid.parse(request.matchId).toString() }.getOrNull()
                if (requestedMatchId != null && requestedMatchId in activeMatches(source)) {
                    response = HistoryRuleSettingsResponseDto(
                        requestId = request.requestId,
                        errorCode = HistoryQueryErrorCodeDto.NOT_AVAILABLE,
                        config = null,
                    )
                }
                val target = reply.currentPlayer() ?: return@launchAccepted
                MahjongChannels.historyRuleSettingsResponse.sendTo(target, json, response)
            },
        )
    }

    /**
     * 讀取目前政策，不使用要求開始時的舊設定。
     *
     * @return 獨立於記錄開關的查詢政策。
     */
    private fun policy(): HistoryQueryPolicy = configState.current.history.let { HistoryQueryPolicy(it.queryEnabled, it.allowAdminQuery) }

    /**
     * 依查詢範圍選擇資料來源。壓力測試範圍只在開發環境且壓力測試資料庫存在時可用。
     *
     * @param scope 原要求範圍。
     * @return 資料來源。壓力測試資料庫不可用時為 null。
     */
    private fun sourceFor(scope: HistoryQueryScopeDto): HistoryDataSource? = selectHistoryDataSource(
        scope = scope,
        formal = formalSource(),
        stressTest = stressTestHistory.current,
        isDevelopment = minecraftEnvironment.isDevelopment,
    )

    /** 正式歷史的資料來源。 */
    private fun formalSource(): HistoryDataSource = HistoryDataSource(writer, store)

    /**
     * 判斷目前連線是否可使用壓力測試範圍：與全部對局相同的權限，且開發環境中存在壓力測試資料庫。
     *
     * @param access 目前可信連線身分。
     * @param policy 目前查詢政策。
     * @return 全部對局權限、開發環境與壓力測試資料庫皆可用時為 `true`。
     */
    private fun canQueryStressTest(access: HistoryQueryAccess, policy: HistoryQueryPolicy): Boolean = canQueryStressTest(
        canQueryAll = canQueryAll(access, policy),
        isDevelopment = minecraftEnvironment.isDevelopment,
        stressTestAvailable = stressTestHistory.current != null,
    )

    /**
     * 確認回覆仍屬於原要求的連線與資料來源的 session。
     *
     * @param reply 原要求的回覆對象。
     * @param source 原要求讀取的資料來源。
     * @param sessionId 原資料來源 session。
     * @return 仍可安全回覆原要求。
     */
    private fun sameConnection(reply: PlayerReplyTarget, source: HistoryDataSource, sessionId: Uuid?): Boolean = reply.currentPlayer() != null &&
        (source.writer.isCurrentSession(sessionId) || sessionId == null && source.writer.currentSessionId == null)

    /**
     * 在回覆前取得資料來源中仍可接續的場次。
     *
     * @param source 原要求讀取的資料來源。
     * @return 必須排除的對局 ID。
     */
    private suspend fun activeMatches(source: HistoryDataSource): Set<String> {
        val snapshot = source.store.snapshot()
        return snapshot.games.values.mapTo(mutableSetOf()) { it.matchId.toString() } +
            snapshot.historyRecordingState.transfersByMatchId.keys.map { it.toString() }
    }

    /**
     * 只同步本次已授權回應涉及的真人身分，不建立全伺服器名單。
     *
     * @param reply 原要求的回覆對象。
     * @param playerIds 回應中涉及的玩家 UUID 字串。
     */
    private suspend fun sendIdentities(reply: PlayerReplyTarget, playerIds: Collection<String>) {
        playerIdentities.send(
            reply = reply,
            playerIds = playerIds.mapNotNull { parseCanonicalUuidOrNull(it) },
        )
    }
}

/**
 * 只讀取連線身分，不接受 payload 宣稱的權限。
 *
 * @return 目前 UUID 與 OP 2 資格。
 */
private fun ServerPlayer.queryAccess(): HistoryQueryAccess = HistoryQueryAccess(uuid.toKotlinUuid(), hasOperatorLevel(ADMIN_PERMISSION_LEVEL))

/**
 * 判斷目前連線是否可使用全部對局查詢範圍。
 *
 * @param access 目前可信連線身分。
 * @param policy 目前查詢政策。
 * @return 查詢已啟用且管理員資格與政策均允許時為 `true`。
 */
private fun canQueryAll(access: HistoryQueryAccess, policy: HistoryQueryPolicy): Boolean = policy.queryEnabled && access.isAdministrator && policy.allowAdministratorQuery

/**
 * 驗證有界且非空的回應配對鍵。
 *
 * @param id 原要求識別字串。
 * @return 是否可安全保留並回覆。
 */
private fun validRequestId(id: String): Boolean = ClientRequestIds.isValid(id)

/**
 * 將非排隊准入結果映射為線路錯誤。
 *
 * @return 忙碌或頻率過高。
 */
internal fun HistoryQueryAdmission.Admission.errorCode(): HistoryQueryErrorCodeDto = when (this) {
    HistoryQueryAdmission.Admission.Busy -> HistoryQueryErrorCodeDto.BUSY
    HistoryQueryAdmission.Admission.RateLimited -> HistoryQueryErrorCodeDto.RATE_LIMITED
    is HistoryQueryAdmission.Admission.Accepted -> error("Accepted admission has no error code")
}

/**
 * 重新載入與降權後，回覆前的最後授權檢查。
 *
 * @param access 目前可信連線身分。
 * @param policy 目前有效政策。
 * @param scope 原要求範圍。
 * @return 無效資格的穩定代碼。null 表示仍可回覆。
 */
internal fun replyError(access: HistoryQueryAccess, policy: HistoryQueryPolicy, scope: HistoryQueryScope): HistoryQueryErrorCodeDto? = when {
    !policy.queryEnabled -> HistoryQueryErrorCodeDto.QUERY_DISABLED
    scope == HistoryQueryScope.ALL && (!access.isAdministrator || !policy.allowAdministratorQuery) -> HistoryQueryErrorCodeDto.ACCESS_DENIED
    else -> null
}
