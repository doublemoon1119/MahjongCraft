package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.game.command.AutomatedAdvanceManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.playerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.checkGameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.guarding
import com.doublemoon1119.mahjongcraft.flow.server.game.start.StartGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.MembershipClaimResult
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.room.AiStrategyReplacement
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.claimPublishedParticipant
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.AddAiPlayerUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.AllowRoomParticipantUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.ChangeAiStrategyUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.CreateRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.JoinRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.KickPlayerUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.LeaveRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.ToggleReadyUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.UpdateConfigUseCase
import com.doublemoon1119.mahjongcraft.flow.server.session.ServerSessionAuthority
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import com.doublemoon1119.mahjongcraft.format.protocol.config.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.config.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.RoomActionDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.toDto
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterParticipantCapture
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.LocatedMahjongTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.SeatedParticipantService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.AuthoritativeStatePersistence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongDataStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location.TableSpaceObstructionScanner
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomConfigChange
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomConfigChanger
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomConfigSubmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RulePresentationRequirements
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedbackPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableLayoutFitChecker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 把 Minecraft 麻將桌互動路由到既有 Room／Game use case 的正式平台進場服務。
 *
 * 目前由右鍵／蹲下右鍵桌子（[interact]／[leave]）與 `/mahjongcraft` 玩家指令
 * （[ready]／[start]）共用。日後若互動方式改成懸浮 HUD 等其他觸發，只需要新增呼叫端，這裡的方法
 * 本身不需要更動。
 *
 * @property scope 執行房間與遊戲操作的協程作用域。
 * @property persistence 讓已預檢角色與開局共用保存交易。
 * @param authority 這個世界 session 的權威狀態、對局、房間與玩家佔用關係，全部屬於同一個 session。
 * @property selectableRules 伺服器開放的規則：新房間的設定、選規則與開局只用開放的規則。
 * @property createRoom 建立房間的權威操作。
 * @property joinRoom 加入房間的權威操作。
 * @property leaveRoom 離開房間的權威操作。
 * @property toggleReady 切換準備狀態的權威操作。
 * @property startGame 開始對局的權威操作。
 * @property addAiPlayer 新增 AI 成員的權威操作。
 * @property changeAiStrategy 變更 AI 策略的權威操作。
 * @property kickPlayer 移除房間成員的權威操作。
 * @property updateConfig 更新房間設定的權威操作。
 * @property feedbackPublisher 發布玩家回饋。
 * @property tableLocationRegistry 查詢麻將桌座標。
 * @property reachableTableResolver 驗證玩家能否互動桌子。
 * @property memberCandidateResolver 查詢房間成員候選。
 * @property advanceManager 請求自動推進對局。
 * @property serverHolder 查詢目前伺服器與線上玩家。
 * @property tableStateDelivery 桌況回覆的共同來源檢查及主執行緒交付序列。
 * @property dispatchers 提供伺服器主執行緒調度器。
 * @property json 編碼網路訊息的 JSON 設定。
 * @property networkRegistries 轉換網路 DTO 所需的規則註冊表。
 * @property dataStatus 麻將資料無法讀取時拒絕操作並提示玩家。
 * @property presentations 判斷房間設定的規則是否可選。
 * @property configChanger 算出指令要求的房間設定。
 * @property moduleRegistry 建立房間設定使用的規則模組，檢查能否在麻將桌上呈現。
 * @property seatedParticipants 外部實體的開局前席位複核。
 * @property allowParticipant 房主解除排除的權威操作。
 * @property actionContextResolver 判斷對局目前是否正在等某位玩家做決定。
 * @property occupancyReplies 會開啟桌子畫面的占用回覆。
 * @property gameplayAdmission 是否准許遊戲推進。不准許時（例如世界暫停）拒絕開局，提示稍後再試。
 * @property tableLayoutFit 依房間選項排出的牌桌放不放得下所有的牌。放不下時拒絕開局。
 */
class MahjongTableRoomService internal constructor(
    private val scope: AppCoroutineScope,
    private val persistence: AuthoritativeStatePersistence,
    authority: ServerSessionAuthority,
    private val selectableRules: ServerSelectableRules,
    private val createRoom: CreateRoomUseCase,
    private val joinRoom: JoinRoomUseCase,
    private val leaveRoom: LeaveRoomUseCase,
    private val toggleReady: ToggleReadyUseCase,
    private val startGame: StartGameUseCase,
    private val addAiPlayer: AddAiPlayerUseCase,
    private val changeAiStrategy: ChangeAiStrategyUseCase,
    private val kickPlayer: KickPlayerUseCase,
    private val updateConfig: UpdateConfigUseCase,
    private val feedbackPublisher: MinecraftPlayerFeedbackPublisher,
    private val tableLocationRegistry: TableLocationRegistry,
    private val reachableTableResolver: ReachableMahjongTableResolver,
    private val memberCandidateResolver: RoomMemberCandidateResolver,
    private val advanceManager: AutomatedAdvanceManager,
    private val serverHolder: ServerHolder,
    private val tableStateDelivery: TableStateDelivery,
    private val dispatchers: CoroutineDispatchers,
    private val json: NetworkJson,
    private val networkRegistries: NetworkDtoRegistries,
    private val dataStatus: MahjongDataStatus,
    private val presentations: GameConfigPresentationRegistry,
    private val configChanger: RoomConfigChanger,
    private val moduleRegistry: MahjongModuleRegistry,
    private val seatedParticipants: SeatedParticipantService,
    private val allowParticipant: AllowRoomParticipantUseCase,
    private val actionContextResolver: PlayerActionContextResolver,
    private val occupancyReplies: TableOccupancyReplies,
    private val gameplayAdmission: GameplayAdmission,
    private val tableLayoutFit: TableLayoutFitChecker,
) {
    /** 開局前檢查的診斷記錄。 */
    private val logger = mahjongCraftLogger(MahjongTableRoomService::class)

    /** 讓讀取房間設定、計算與寫回依序進行，後一次修改以前一次的結果為基礎。 */
    private val configUpdates = Mutex()

    /** [authority] 的房間倉庫。 */
    private val roomRepository = authority.rooms

    /** [authority] 的對局倉庫。 */
    private val gameRepository = authority.games

    /** [authority] 的權威狀態儲存。 */
    private val authoritativeStateStore = authority.store

    /** [authority] 的玩家佔用關係。 */
    private val membershipRepository = authority.memberships

    /**
     * 將 RoomScreen 的強型別操作路由到既有權威 use case。封包中的玩家身分一律忽略。
     *
     * @param player 載入器驗證過的封包來源玩家。
     * @param action RoomScreen 傳來的操作 DTO。
     */
    fun handleRoomAction(player: ServerPlayer, action: RoomActionDto) {
        if (dataStatus.rejectIfUnavailable(player)) return
        val tableId = parseCanonicalUuidOrNull(action.venueId) ?: return
        when (action) {
            is RoomActionDto.Create -> createFromScreen(tableId, player)
            is RoomActionDto.Join -> joinFromScreen(tableId, player)
            is RoomActionDto.ToggleReady -> withMatchingMembership(player, tableId, ::ready)
            is RoomActionDto.Start -> withMatchingMembership(player, tableId, ::start)
            is RoomActionDto.Leave,
            is RoomActionDto.Disband,
            -> leaveFromScreen(tableId, player)
            is RoomActionDto.AddAi -> withMatchingMembership(player, tableId) { addAi(it, action.strategyKey) }
            is RoomActionDto.ChangeAiStrategy -> withMatchingMembership(player, tableId) {
                val targetId = parseCanonicalUuidOrNull(action.targetPlayerId) ?: return@withMatchingMembership
                changeAiStrategy(it, targetId, action.strategyKey)
            }
            is RoomActionDto.AllowAllParticipants -> withMatchingMembership(player, tableId) { allowRejoining(it, null) }
            is RoomActionDto.AllowParticipant -> withMatchingMembership(player, tableId) {
                val targetId = parseCanonicalUuidOrNull(action.targetPlayerId) ?: return@withMatchingMembership
                allowRejoining(it, targetId)
            }
            is RoomActionDto.Kick -> withMatchingMembership(player, tableId) {
                val targetId = parseCanonicalUuidOrNull(action.targetPlayerId) ?: return@withMatchingMembership
                kick(it, targetId)
            }
            is RoomActionDto.UpdateConfig -> withMatchingMembership(player, tableId) { member ->
                val config = try {
                    action.config.toDomain(networkRegistries)
                } catch (_: IllegalArgumentException) {
                    null
                }
                if (config == null) {
                    feedbackPublisher.publish(member.uuid.toKotlinUuid(), MinecraftPlayerFeedback.GameConfigInvalid)
                } else {
                    updateConfig(member, config)
                }
            }
        }
    }

    /**
     * 防止客戶端以另一張桌子的 ID 操作自己目前所在的房間。
     *
     * @param player 經伺服器驗證的玩家。
     * @param tableId 操作要求指定的桌子 UUID。
     * @param action membership 相符時執行的操作。
     */
    private fun withMatchingMembership(player: ServerPlayer, tableId: Uuid, action: (ServerPlayer) -> Unit) {
        val playerId = player.uuid.toKotlinUuid()
        scope.launch {
            if (membershipRepository.getVenueId(playerId) == tableId) {
                action(player)
            } else {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.PlayerNotInGame)
            }
        }
    }

    /**
     * 只送出桌子目前的公開佔用狀態並開啟 RoomScreen，不建立、加入或離開房間。
     *
     * 這張桌子的對局正在等這位玩家做決定時不開啟、也不提示：此時點到桌子幾乎都是想點麻將牌時的誤觸。
     *
     * @param table 要顯示的麻將桌。
     * @param player 接收桌子狀態的玩家。
     */
    internal fun openRoomScreen(table: LocatedMahjongTable, player: ServerPlayer) {
        if (dataStatus.rejectIfUnavailable(player)) return
        val tableId = table.tableId
        val game = authoritativeStateStore.state.value.games[tableId]
        if (game?.playerDecisionIdentity(player.uuid.toKotlinUuid(), actionContextResolver) != null) return
        val ticket = tableStateDelivery.capture(tableId) ?: return
        occupancyReplies.requestForClick(player, ticket)
    }

    /**
     * RoomScreen 明確建立空桌房間。
     *
     * @param tableId 要建立房間的桌子 UUID。
     * @param player 發起建立操作的玩家。
     * @return 排入的工作，操作提交或被拒絕時結束。資料無法使用而沒有排入時為 null。
     */
    fun createFromScreen(tableId: Uuid, player: ServerPlayer): Job? {
        if (dataStatus.rejectIfUnavailable(player)) return null
        val playerId = player.uuid.toKotlinUuid()
        return scope.launch {
            if (!isTableReachable(tableId, player)) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.TableNotReachable)
                return@launch
            }
            when (val result = createRoom(tableId, playerId, selectableRules.newRoomConfig())) {
                is Outcome.Success -> feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.GameCreated(tableLocationRegistry.get(tableId)?.location))
                is Outcome.Error -> publishRoomError(playerId, result.error)
            }
        }
    }

    /**
     * RoomScreen 明確加入既有等待房間。
     *
     * @param tableId 要加入的桌子 UUID。
     * @param player 發起加入操作的玩家。
     * @return 排入的工作，操作提交或被拒絕時結束。資料無法使用而沒有排入時為 null。
     */
    fun joinFromScreen(tableId: Uuid, player: ServerPlayer): Job? {
        if (dataStatus.rejectIfUnavailable(player)) return null
        val playerId = player.uuid.toKotlinUuid()
        return scope.launch {
            if (!isTableReachable(tableId, player)) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.TableNotReachable)
                return@launch
            }
            when (val result = joinRoom(tableId, playerId)) {
                is Outcome.Success -> feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.GameJoined)
                is Outcome.Error -> publishRoomError(playerId, result.error)
            }
        }
    }

    /**
     * 建立與加入屬於桌旁操作，拒絕偽造的遠端 table ID。
     *
     * @param tableId 要確認位置的桌子 UUID。
     * @param player 執行桌旁操作的玩家。
     * @return 玩家與桌子位於同一維度且距離在設定範圍內時為 true。
     */
    private fun isTableReachable(tableId: Uuid, player: ServerPlayer): Boolean {
        val location = tableLocationRegistry.get(tableId)?.location ?: return false
        if (player.serverLevel().dimension().location().toString() != location.dimensionId) return false
        return player.distanceToSqr(location.x + 0.5, location.y + 0.5, location.z + 0.5) <= MAX_ROOM_SCREEN_DISTANCE_SQUARED
    }

    /**
     * RoomScreen 明確離開等待房間。房主離開即解散房間。
     *
     * @param tableId 要離開的桌子 UUID。
     * @param player 發起離開操作的玩家。
     */
    private fun leaveFromScreen(tableId: Uuid, player: ServerPlayer) {
        val playerId = player.uuid.toKotlinUuid()
        val ticket = tableStateDelivery.capture(tableId) ?: return
        scope.launch(dispatchers.main) {
            if (membershipRepository.getVenueId(playerId) != tableId) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.PlayerNotInGame)
                return@launch
            }
            val room = roomRepository.getRoom(tableId)
            if (room == null) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.GameLeaveDeniedWhilePlaying)
                return@launch
            }
            val wasHost = room.hostId == playerId
            when (leaveRoom(tableId, playerId)) {
                is Outcome.Success -> {
                    feedbackPublisher.publish(playerId, MinecraftRoomFeedbackResolver.successfulLeave(wasHost))
                    occupancyReplies.requestAfterDeparture(player, ticket, departedRoomInstanceId = room.admission.instanceId)
                }
                is Outcome.Error -> feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.GameLeaveFailed)
            }
        }
    }

    /**
     * 依麻將桌目前處於空桌、等待室或遊戲階段，建立、加入房間，或讓已在桌上的玩家重新認領這張桌子。
     *
     * 畫面資料由觀察者同步依權威狀態送達，這裡不另外推送。
     *
     * @param table 玩家互動的麻將桌。
     * @param player 發起互動的玩家。
     */
    internal fun interact(table: LocatedMahjongTable, player: ServerPlayer) {
        if (dataStatus.rejectIfUnavailable(player)) return
        val tableId = table.tableId
        val playerId = player.uuid.toKotlinUuid()
        scope.launch {
            val game = gameRepository.getTableState(tableId)
            if (game != null) {
                if (game.players.none { it.id == playerId }) {
                    feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.GameAlreadyStarted)
                    return@launch
                }
                reclaim(playerId, tableId)
                return@launch
            }

            val room = roomRepository.getRoom(tableId)
            if (room == null) {
                when (val result = createRoom(tableId, playerId, selectableRules.newRoomConfig())) {
                    is Outcome.Success -> {
                        val location = tableLocationRegistry.get(tableId)?.location
                        feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.GameCreated(location))
                    }
                    is Outcome.Error -> publishRoomError(playerId, result.error)
                }
                return@launch
            }

            if (playerId in room.playerIds) {
                reclaim(playerId, tableId)
                return@launch
            }

            when (val result = joinRoom(tableId, playerId)) {
                is Outcome.Success -> feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.GameJoined)
                is Outcome.Error -> publishRoomError(playerId, result.error)
            }
        }
    }

    /**
     * 讓已在桌上的玩家重新認領這張桌子，已屬於其他桌子時回覆。
     *
     * 認領在歸屬倉庫的鎖內以已發布的場地重驗，玩家已離開或被移出時不認領也不回覆。
     *
     * @param playerId 右鍵桌子的玩家。
     * @param tableId 玩家所在的桌子。
     */
    private suspend fun reclaim(playerId: Uuid, tableId: Uuid) {
        val result = membershipRepository.claimPublishedParticipant(roomRepository, playerId, tableId)
        if (result == MembershipClaimResult.HELD_ELSEWHERE) feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.PlayerAlreadyInGame)
    }

    /**
     * 讓玩家以蹲下右鍵離開目前麻將桌的等待階段。進行中的對局暫時禁止離開。
     *
     * @param table 玩家互動的麻將桌。
     * @param player 發起離開操作的玩家。
     * @return 排入的工作，操作提交或被拒絕時結束。資料無法使用而沒有排入時為 null。
     */
    internal fun leave(table: LocatedMahjongTable, player: ServerPlayer): Job? {
        if (dataStatus.rejectIfUnavailable(player)) return null
        val tableId = table.tableId
        val playerId = player.uuid.toKotlinUuid()
        return scope.launch {
            if (membershipRepository.getVenueId(playerId) != tableId) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.PlayerNotInGame)
                return@launch
            }
            if (gameRepository.getTableState(tableId) != null) {
                feedbackPublisher.publish(
                    playerId = playerId,
                    feedback = MinecraftPlayerFeedback.GameLeaveDeniedWhilePlaying,
                )
                return@launch
            }

            val room = roomRepository.getRoom(tableId)
            if (room == null || playerId !in room.playerIds) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.PlayerNotInGame)
                return@launch
            }
            val wasHost = room.hostId == playerId
            when (leaveRoom(tableId, playerId)) {
                is Outcome.Success -> feedbackPublisher.publish(
                    playerId = playerId,
                    feedback = MinecraftRoomFeedbackResolver.successfulLeave(wasHost),
                )
                is Outcome.Error -> feedbackPublisher.publish(
                    playerId = playerId,
                    feedback = MinecraftPlayerFeedback.GameLeaveFailed,
                )
            }
        }
    }

    /**
     * 切換玩家在房間等待階段的準備狀態。以玩家目前的房間歸屬（[PlayerMembershipRepository]）解析
     * 目標房間，並要求玩家目前實際在桌子的可互動範圍內（[isPlayerReachable]）。[start] 另外會在真正
     * 開局前，對所有已準備成員各自重新驗證一次同樣的條件，兩處合起來確保開局當下每個成員都確實在場。
     *
     * 房主不參與準備機制（開局用 [start]），這裡先擋在呼叫 [toggleReady] 之前給出專屬回饋，避免
     * [ToggleReadyUseCase] 內部對房主的無操作分支被誤讀成一次真正的狀態切換。
     *
     * @param player 要切換準備狀態的玩家。
     * @return 排入的工作，操作提交或被拒絕時結束。資料無法使用而沒有排入時為 null。
     */
    fun ready(player: ServerPlayer): Job? {
        if (dataStatus.rejectIfUnavailable(player)) return null
        val playerId = player.uuid.toKotlinUuid()
        return scope.launch {
            val tableId = membershipRepository.getVenueId(playerId)
            if (tableId == null) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.PlayerNotInGame)
                return@launch
            }
            if (!withContext(dispatchers.main) { isPlayerReachable(player, tableId) }) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.TableNotReachable)
                return@launch
            }
            val room = roomRepository.getRoom(tableId)
            if (room != null && room.hostId == playerId) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.HostReadyNotRequired)
                return@launch
            }
            when (val result = toggleReady(tableId, playerId)) {
                is Outcome.Success -> feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.ReadyToggled(result.value))
                is Outcome.Error -> feedbackPublisher.publish(playerId, MinecraftRoomFeedbackResolver.readyError(result.error))
            }
        }
    }

    /**
     * 讓房主在所有人都已準備完成時開始遊戲。
     *
     * - 以玩家目前的房間歸屬解析目標房間。
     * - 開始之前，對房間內每一位非 AI 成員（含房主自己）檢查：是否在線，以及是否在桌子的可互動範圍內（[isPlayerReachable]）。
     * - 任何一人離線或太遠，就整批擋下開局，並在回饋中列出是哪些人。不能只檢查房主，否則其他成員可以先在附近按 [ready]、
     *   再走遠，靠房主開局把自己傳送過去。
     * - 座位傳送與其他呈現由 `StartGameUseCase` 內部觸發，這裡不需要額外處理。
     * - 開局後向 [AutomatedAdvanceManager] 請求推進。第一位是 AI 時驅動自動操作，第一位是真人時推進最後的自動摸牌。
     * - 不准許遊戲推進時（見 [gameplayAdmission]）拒絕，提示稍後再試；開局的提交在遊戲推進的守門下執行，提交前變成不准許時同樣拒絕。
     *
     * @param player 發起開始操作的房主。
     * @param seatOrder 指定開場的座位順序，例如除錯時固定某位玩家的座位。null 時依種子隨機排座，不符合房間成員時拒絕開局。
     * @param matchSeed 指定這場對局的種子，例如自動測試每次打同一場對局。null 時以安全亂數產生。
     * @param matchId 這一場的場次識別碼，見 `StartGameUseCase`。預設以亂數產生。
     * @param expectedRoom 只在玩家所在的房間仍是這個狀態時開局，例如呼叫端事先讀過房間、要確定開的是讀到的那一間。
     *   房間不同（例如玩家換到別張桌子、房間解散後重開，或中間有一場開始又結束）時拒絕開局；之後到提交前再有任何變更，
     *   提交時同樣拒絕。null 時開玩家所在的房間。
     * @param initialAutomaticControls 新的一場一開始就為真人玩家啟用的自動操作，見 `StartGameUseCase`。非空時必須提供 [expectedRoom]。
     * @param outcome 接收開局結果，例如開發工具要知道開局是否被採用：成功時為對局 UUID；被拒絕時為錯誤；檢查沒通過、
     *   不准許遊戲推進而沒有提交時為 null。開局工作失敗或被取消時以同樣的原因結束。null 時不回報。
     * @return 排入的開局工作，開局提交、被拒絕或檢查沒通過時結束。資料無法使用而沒有排入時為 null，[outcome] 收到 null。
     */
    fun start(
        player: ServerPlayer,
        seatOrder: List<Uuid>? = null,
        matchSeed: MatchSeed? = null,
        matchId: Uuid = Uuid.random(),
        expectedRoom: Room? = null,
        initialAutomaticControls: Map<Uuid, Set<String>> = emptyMap(),
        outcome: CompletableDeferred<Outcome<Uuid, RoomError>?>? = null,
    ): Job? {
        if (dataStatus.rejectIfUnavailable(player)) return null.also { outcome?.complete(null) }
        val playerId = player.uuid.toKotlinUuid()
        val job = scope.launch {
            val result = startChecked(playerId, seatOrder, matchSeed, matchId, expectedRoom, initialAutomaticControls)
            outcome?.complete(result)
        }
        if (outcome != null) {
            job.invokeOnCompletion { cause -> if (cause != null) outcome.completeExceptionally(cause) }
        }
        return job
    }

    /**
     * [start] 排入的工作：預檢、提交開局並登記推進。參數見 [start]。
     *
     * @param playerId 發起開始操作的房主。
     * @param seatOrder 指定開場的座位順序。
     * @param matchSeed 指定這場對局的種子。
     * @param matchId 這一場的場次識別碼。
     * @param expectedRoom 只在玩家所在的房間仍是這個狀態時開局。
     * @param initialAutomaticControls 一開始就啟用的自動操作。
     * @return 開局結果；檢查沒通過或不准許遊戲推進而沒有提交時為 null，原因已回覆開局者。
     */
    private suspend fun startChecked(
        playerId: Uuid,
        seatOrder: List<Uuid>?,
        matchSeed: MatchSeed?,
        matchId: Uuid,
        expectedRoom: Room?,
        initialAutomaticControls: Map<Uuid, Set<String>>,
    ): Outcome<Uuid, RoomError>? {
        if (!gameplayAdmission.isOpen()) {
            feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.WorldPaused)
            return null
        }
        val tableId = membershipRepository.getVenueId(playerId)
        if (tableId == null) {
            feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.PlayerNotInGame)
            return null
        }
        val room = roomRepository.getRoom(tableId)
        if (expectedRoom != null && room != expectedRoom) {
            feedbackPublisher.publish(playerId, MinecraftRoomFeedbackResolver.startError(RoomError.RoomLayoutConflict(tableId)))
            return null
        }
        if (room != null) {
            if (!isPlayable(room.gameConfig.ruleConfig, room.playerIds.size)) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.RuleUnavailable)
                return null
            }
            if (!selectableRules.isOpen(room.gameConfig)) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.RuleNotOpen)
                return null
            }
            val offlinePlayerIds = mutableListOf<Uuid>()
            val distantPlayerIds = mutableListOf<Uuid>()
            withContext(dispatchers.main) {
                room.humanPlayerIds.forEach { memberId ->
                    val member = serverHolder.findPlayer(memberId)
                    when {
                        member == null -> offlinePlayerIds.add(memberId)
                        !isPlayerReachable(member, tableId) -> distantPlayerIds.add(memberId)
                    }
                }
            }
            if (offlinePlayerIds.isNotEmpty() || distantPlayerIds.isNotEmpty()) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.StartBlockedByPlayers(offlinePlayerIds, distantPlayerIds))
                return null
            }
            if (withContext(dispatchers.main) { isTableSpaceObstructed(tableId) }) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.StartBlockedByTableSpace)
                return null
            }
            val layoutProblem = tableLayoutFit.problem(room.gameConfig.ruleConfig, room.playerIds.size)
            if (layoutProblem != null) {
                logger.warn("Table {} cannot start: the room options lay out a table that does not fit: {}", tableId, layoutProblem)
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.StartBlockedByTableLayout)
                return null
            }
            tableLayoutFit.centreDiscardReason(room.gameConfig.ruleConfig, room.playerIds.size)?.let { reason ->
                logger.warn("The room options of table {} use a deprecated table layout: {}. MahjongCraft 0.5.0 will not start such a match.", tableId, reason)
            }
        }
        val participants = if (room == null) emptyList() else withContext(dispatchers.main) { seatedParticipants.prepareStart(room) }
        if (participants == null) {
            feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.SeatedParticipantUnavailable)
            return null
        }
        return startAndReport(
            start = {
                gameplayAdmission.guarding {
                    startPreparedGame(tableId, playerId, room, participants, matchSeed, seatOrder, matchId, initialAutomaticControls)
                }
            },
            reportFailure = { error -> feedbackPublisher.publish(playerId, MinecraftRoomFeedbackResolver.startError(error)) },
            reportHeld = { feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.WorldPaused) },
        )
    }

    /**
     * 在主執行緒提交已預檢的開局並完成入座收尾。
     *
     * @param tableId 開局的桌子 UUID。
     * @param playerId 開局者 UUID。
     * @param room 預檢時的房間。沒有房間時為 null。
     * @param participants 預檢取得的入座參與者。
     * @param matchSeed 指定的對局種子。沒有時為 null。
     * @param seatOrder 指定的座位順序。沒有時為 null。
     * @param matchId 這一場的場次識別碼。
     * @param initialAutomaticControls 一開始就啟用的自動操作。
     * @return 開局結果，成功時為對局 UUID。
     */
    private suspend fun startPreparedGame(
        tableId: Uuid,
        playerId: Uuid,
        room: Room?,
        participants: List<AiCharacterParticipantCapture>,
        matchSeed: MatchSeed?,
        seatOrder: List<Uuid>?,
        matchId: Uuid,
        initialAutomaticControls: Map<Uuid, Set<String>>,
    ): Outcome<Uuid, RoomError> = withContext(dispatchers.main) {
        persistence.withParticipants(
            captures = participants,
            validate = { room == null || seatedParticipants.prepareStart(room) == participants },
            rejected = { Outcome.Error(RoomError.RoomLayoutConflict(tableId)) },
        ) {
            val prepared = if (room != null && participants.isNotEmpty()) {
                val prepareResult = startGame.prepare(
                    room = room,
                    operatorId = playerId,
                    matchSeed = matchSeed ?: MatchSeed.generate(),
                    seatOrder = seatOrder,
                )
                when (val result = prepareResult) {
                    is Outcome.Success -> result.value
                    is Outcome.Error -> return@withParticipants Outcome.Error(result.error)
                }
            } else {
                null
            }
            // 入座會移動玩家；不准許遊戲推進時在入座之前停下，不等到開局的交易才拒絕。
            checkGameplayAdmission()
            val seating = prepared?.let { seatedParticipants.startSeating(it.room, it.playerIds) }
            if (prepared != null && seating == null) return@withParticipants Outcome.Error(RoomError.RoomLayoutConflict(tableId))
            try {
                if (seating != null && !seating.arrange()) return@withParticipants Outcome.Error(RoomError.RoomLayoutConflict(tableId))
                if (prepared != null && !seatedParticipants.startSeatsMatch(prepared.room, prepared.playerIds, participants)) {
                    return@withParticipants Outcome.Error(RoomError.RoomLayoutConflict(tableId))
                }
                startGame(
                    roomId = tableId,
                    operatorId = playerId,
                    expectedRoom = room,
                    requireImmediateCommit = participants.isNotEmpty(),
                    preparedStart = prepared,
                    matchSeed = matchSeed.takeIf { prepared == null },
                    seatOrder = seatOrder.takeIf { prepared == null },
                    matchId = matchId,
                    initialAutomaticControls = initialAutomaticControls,
                    onAdopted = advanceManager::request,
                )
            } finally {
                // 已提交的對局不能因後續通知失敗而按舊房間恢復位置。
                if (room != null && persistence.characterSnapshot()?.authoritative?.rooms?.get(room.id) == room) seating?.rollback()
            }
        }
    }

    /**
     * 桌子的擺牌層目前是否被擋住。查不到桌子位置、世界或區塊未載入時視為沒有擋住，由開局後的呈現自行處理。
     *
     * 只能在伺服器主執行緒呼叫。
     *
     * @param tableId 桌子 UUID。
     * @return 擺牌層有任何一格被擋住時為 true。
     */
    private fun isTableSpaceObstructed(tableId: Uuid): Boolean {
        val location = tableLocationRegistry.get(tableId)?.location ?: return false
        val dimension = ResourceLocation.tryParse(location.dimensionId) ?: return false
        val world = serverHolder.current()?.getLevel(ResourceKey.create(Registries.DIMENSION, dimension)) ?: return false
        val cells = TableSpaceObstructionScanner.obstructedCells(world, BlockPos(location.x, location.y, location.z))
        return !cells.isNullOrEmpty()
    }

    /**
     * 該玩家目前是否在指定桌子的可互動範圍內，沿用一般右鍵桌子互動的距離／維度規則
     * （[ReachableMahjongTableResolver]），不另外維護一套獨立的距離常數。查不到桌子位置索引時視為
     * 不可達。
     *
     * 只能在伺服器主執行緒呼叫，因為會讀取 [TableLocationRegistry] 與世界的 BlockEntity 狀態。
     *
     * @param player 要驗證的線上玩家。
     * @param tableId 玩家所屬桌子 UUID。
     * @return 玩家可在桌旁互動時為 true。
     */
    private fun isPlayerReachable(player: ServerPlayer, tableId: Uuid): Boolean {
        val location = tableLocationRegistry.get(tableId)?.location ?: return false
        return reachableTableResolver.resolve(player, BlockPos(location.x, location.y, location.z)) != null
    }

    /**
     * 房間設定的規則能否用於房間與開局。客戶端畫面只列出可選規則，伺服器仍自行檢查，不信任客戶端送來的設定。
     *
     * @param ruleConfig 房間設定使用的規則設定。
     * @param playerCount 房間完整玩家名單的人數，包含由 AI 操控的玩家。
     * @return 規則有可選的設定呈現且能在麻將桌上呈現時為 true。
     */
    private fun isPlayable(ruleConfig: MahjongRuleConfig, playerCount: Int): Boolean = RulePresentationRequirements.isPlayable(
        ruleConfig = ruleConfig,
        presentations = presentations,
        moduleRegistry = moduleRegistry,
        playerCount = playerCount,
    )

    /**
     * 讓房主替房間新增一名 AI 玩家。同樣以玩家目前的房間歸屬解析目標房間。
     *
     * @param player 發起新增操作的房主。
     * @param strategyKey AI 使用的策略登記 key。不傳時使用 [AddAiPlayerUseCase] 的預設策略。
     * @return 排入的工作，操作提交或被拒絕時結束。資料無法使用而沒有排入時為 null。
     */
    fun addAi(player: ServerPlayer, strategyKey: String?): Job? {
        if (dataStatus.rejectIfUnavailable(player)) return null
        val playerId = player.uuid.toKotlinUuid()
        return scope.launch {
            val tableId = membershipRepository.getVenueId(playerId)
            if (tableId == null) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.PlayerNotInGame)
                return@launch
            }
            when (val result = addAiPlayer(tableId, playerId, strategyKey)) {
                is Outcome.Success -> feedbackPublisher.publish(
                    playerId = playerId,
                    feedback = MinecraftPlayerFeedback.AiAdded(result.value.strategyKey),
                )
                is Outcome.Error -> feedbackPublisher.publish(playerId, MinecraftRoomFeedbackResolver.addAiError(result.error))
            }
        }
    }

    /**
     * 讓房主將指定玩家（含 AI）移出房間。同樣以玩家目前的房間歸屬解析目標房間。成功時被踢者與房主
     * 各自收到專屬回饋。
     *
     * @param player 發起踢除操作的房主。
     * @param targetPlayerId 要移出房間的成員 UUID。
     * @return 排入的工作，操作提交或被拒絕時結束。資料無法使用而沒有排入時為 null。
     */
    fun kick(player: ServerPlayer, targetPlayerId: Uuid): Job? {
        if (dataStatus.rejectIfUnavailable(player)) return null
        val playerId = player.uuid.toKotlinUuid()
        return scope.launch(dispatchers.main) {
            val tableId = membershipRepository.getVenueId(playerId)
            if (tableId == null) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.PlayerNotInGame)
                return@launch
            }
            val ticket = tableStateDelivery.capture(tableId) ?: return@launch
            val roomInstanceId = roomRepository.getRoom(tableId)?.admission?.instanceId
            // 離開回覆帶著讀到的房間實例，所以只從同一個房間實例踢除。
            when (val result = kickPlayer(tableId, playerId, targetPlayerId, expectedInstanceId = roomInstanceId)) {
                is Outcome.Success -> {
                    feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.PlayerKicked)
                    feedbackPublisher.publish(targetPlayerId, MinecraftPlayerFeedback.KickedFromGame)
                    // 被踢者不是請求者：送給他在踢除當下的連線，之後換線或離線就不送。
                    val target = serverHolder.findPlayer(targetPlayerId)
                    if (target != null) occupancyReplies.requestAfterDeparture(target, ticket, departedRoomInstanceId = roomInstanceId)
                }
                is Outcome.Error -> feedbackPublisher.publish(playerId, MinecraftRoomFeedbackResolver.kickError(result.error))
            }
        }
    }

    /**
     * 解除房主指定的排除記錄。不把對方直接加入房間。
     *
     * @param player 操作者，權限由權威用例重驗。
     * @param previousPlayerId 被排除者上次的成員編號。null 表示解除全部。
     * @param allowed 成功時送給操作者的回饋。null 時不回饋，例如畫面上的名單本身就會更新。
     */
    fun allowRejoining(player: ServerPlayer, previousPlayerId: Uuid?, allowed: MinecraftPlayerFeedback? = null) {
        if (dataStatus.rejectIfUnavailable(player)) return
        val playerId = player.uuid.toKotlinUuid()
        scope.launch(dispatchers.main) {
            val tableId = membershipRepository.getVenueId(playerId) ?: return@launch
            when (val result = allowParticipant(tableId, playerId, previousPlayerId)) {
                is Outcome.Success -> allowed?.let { feedbackPublisher.publish(playerId, it) }
                is Outcome.Error -> feedbackPublisher.publish(playerId, MinecraftRoomFeedbackResolver.allowRejoiningError(result.error))
            }
        }
    }

    /**
     * 讓房主替房間內既有的 AI 玩家更換策略。同樣以玩家目前的房間歸屬解析目標房間。
     *
     * @param player 發起策略變更操作的房主。
     * @param targetAiId 欲更換策略的 AI 玩家 Uuid，必須是房間內的 AI。
     * @param strategyKey 新的策略登記 key。
     */
    fun changeAiStrategy(player: ServerPlayer, targetAiId: Uuid, strategyKey: String) {
        if (dataStatus.rejectIfUnavailable(player)) return
        val playerId = player.uuid.toKotlinUuid()
        scope.launch {
            val tableId = membershipRepository.getVenueId(playerId)
            if (tableId == null) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.PlayerNotInGame)
                return@launch
            }
            when (val result = changeAiStrategy(tableId, playerId, targetAiId, strategyKey)) {
                is Outcome.Success -> {
                    // 換策略成功後 targetAiId 一定還在房間裡，序號查不到理論上不會發生，仍優雅退回 0。
                    val aiSequence = memberCandidateResolver.listAiCandidates(playerId)
                        .firstOrNull { it.playerId == targetAiId }
                        ?.aiSequence
                        ?: 0
                    feedbackPublisher.publish(
                        playerId = playerId,
                        feedback = MinecraftPlayerFeedback.AiStrategyChanged(aiSequence, result.value, strategyKey),
                    )
                }
                is Outcome.Error ->
                    feedbackPublisher.publish(playerId, MinecraftRoomFeedbackResolver.changeAiStrategyError(result.error))
            }
        }
    }

    /**
     * 顯示玩家目前所在房間的完整遊戲設定，供指令印出可 hover／可點擊開啟編輯畫面的訊息。同樣以玩家
     * 目前的房間歸屬解析目標房間。沒有房主限制，任何在房間內的玩家都能查看目前設定。
     *
     * @param player 要查看房間設定的玩家。
     */
    fun showConfig(player: ServerPlayer) {
        if (dataStatus.rejectIfUnavailable(player)) return
        val playerId = player.uuid.toKotlinUuid()
        scope.launch {
            val tableId = membershipRepository.getVenueId(playerId)
            val room = tableId?.let { roomRepository.getRoom(it) }
            if (room == null) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.PlayerNotInAnyGame)
                return@launch
            }
            val configJson = json.encodeToString(room.gameConfig.toDto(networkRegistries))
            feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.ShowGameConfig(configJson))
        }
    }

    /**
     * 讓房主以強型別設定更新目前所在房間。同樣以玩家目前的房間歸屬解析目標房間。
     *
     * 送來的設定先經 [RoomConfigSubmission] 以房間目前的設定為基礎重建審查，只有房間畫面能做到的修改才會套用。
     *
     * @param player 發起更新操作的房主。
     * @param newConfig 要套用的新設定。
     * @return 排入的工作，操作提交或被拒絕時結束。資料無法使用而沒有排入時為 null。
     */
    fun updateConfig(player: ServerPlayer, newConfig: GameConfig): Job? {
        if (dataStatus.rejectIfUnavailable(player)) return null
        val playerId = player.uuid.toKotlinUuid()
        return scope.launch {
            configUpdates.withLock {
                val tableId = membershipRepository.getVenueId(playerId)
                val room = tableId?.let { roomRepository.getRoom(it) }
                if (room == null) {
                    feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.PlayerNotInGame)
                } else {
                    submitConfig(tableId, playerId, room, newConfig)
                }
            }
        }
    }

    /**
     * 讓房主以指令修改目前所在房間的設定。輸入不能套用時說明原因，設定保持不變。
     *
     * 依送出的順序處理，連續的修改都以前一次的結果為基礎。
     *
     * @param player 發起修改的房主。
     * @param change 要求的修改。
     */
    fun changeConfig(player: ServerPlayer, change: RoomConfigChange) {
        if (dataStatus.rejectIfUnavailable(player)) return
        val playerId = player.uuid.toKotlinUuid()
        scope.launch(dispatchers.main) {
            configUpdates.withLock {
                val tableId = membershipRepository.getVenueId(playerId)
                if (tableId == null) {
                    feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.PlayerNotInAnyGame)
                    return@launch
                }
                val room = roomRepository.getRoom(tableId)
                if (room == null) {
                    feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.GameAlreadyStarted)
                    return@launch
                }
                if (room.hostId != playerId) {
                    feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.NotGameHost)
                    return@launch
                }
                when (val result = configChanger.change(change, room.gameConfig, selectableRules.current(), room.playerIds.size)) {
                    is RoomConfigChanger.Result.Changed -> submitConfig(tableId, playerId, room, result.config)
                    RoomConfigChanger.Result.RuleUnavailable -> feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.RuleUnavailable)
                    RoomConfigChanger.Result.RuleNotOpen -> feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.RuleNotOpen)
                    is RoomConfigChanger.Result.Rejected -> feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.RoomConfigInputRejected(result.problem))
                }
            }
        }
    }

    /**
     * 審查新設定並套用到讀到的房間，把結果告訴操作者。
     *
     * @param tableId 房間所在的桌子。
     * @param playerId 操作者，權限由權威用例重驗。
     * @param room 讀到的房間。
     * @param newConfig 要套用的新設定。
     */
    private suspend fun submitConfig(
        tableId: Uuid,
        playerId: Uuid,
        room: Room,
        newConfig: GameConfig,
    ) {
        val reviewedConfig = when (val review = RoomConfigSubmission.review(newConfig, room.gameConfig, presentations, moduleRegistry)) {
            is RoomConfigSubmission.Result.Accepted -> review.config.takeIf(selectableRules::isOpen) ?: run {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.RuleNotOpen)
                return
            }
            RoomConfigSubmission.Result.RuleUnavailable -> {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.RuleUnavailable)
                return
            }
            RoomConfigSubmission.Result.Invalid -> {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.GameConfigInvalid)
                return
            }
        }
        // 審查以讀到的房間為基礎，只套用到同一個房間實例。
        when (val result = updateConfig(tableId, playerId, reviewedConfig, expectedInstanceId = room.admission.instanceId)) {
            is Outcome.Success -> {
                val oldConfig = result.value.previousConfig
                val updated = result.value.room
                val newConfigJson = json.encodeToString(updated.gameConfig.toDto(networkRegistries))
                if (oldConfig == updated.gameConfig) {
                    feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.GameConfigUnchanged(newConfigJson))
                } else {
                    val oldConfigJson = json.encodeToString(oldConfig.toDto(networkRegistries))
                    feedbackPublisher.publish(
                        playerId = playerId,
                        feedback = MinecraftPlayerFeedback.GameConfigChanged(oldConfigJson, newConfigJson),
                    )
                }
                publishStrategyReplacements(updated, result.value.strategyReplacements)
            }
            is Outcome.Error ->
                feedbackPublisher.publish(playerId, MinecraftRoomFeedbackResolver.updateConfigError(result.error))
        }
    }

    /**
     * 告訴房間裡的每位玩家，哪些 AI 因為換了規則而改用預設策略。
     *
     * @param room 更換後的房間，通知對象是當時的成員。
     * @param replacements 這次更換的 AI。沒有時不通知。
     */
    private fun publishStrategyReplacements(room: Room, replacements: List<AiStrategyReplacement>) {
        if (replacements.isEmpty()) return
        val characters = persistence.characterSnapshot()?.characters
        val messages = aiStrategyReplacementFeedback(
            room = room,
            replacements = replacements,
            ruleModuleId = moduleRegistry.getModule(room.gameConfig.ruleConfig).id,
            characters = room.aiPlayerIds.mapNotNull { id -> characters?.participant(id)?.let { id to it } }.toMap(),
        )
        room.humanPlayerIds.forEach { playerId -> messages.forEach { feedbackPublisher.publish(playerId, it) } }
    }

    /**
     * 將可辨識的房間錯誤映射成結構化回饋，其餘錯誤使用通用加入失敗提示。
     *
     * @param playerId 收到回饋的玩家 UUID。
     * @param error 權威房間操作回傳的錯誤。
     */
    private fun publishRoomError(playerId: Uuid, error: RoomError) {
        feedbackPublisher.publish(playerId, MinecraftRoomFeedbackResolver.joinError(error))
    }

    private companion object {
        const val MAX_ROOM_SCREEN_DISTANCE_SQUARED: Double = RoomInvitationService.MAX_JOIN_DISTANCE * RoomInvitationService.MAX_JOIN_DISTANCE
    }
}

/**
 * 執行已預檢的開局 [start]，失敗或沒有提交時回覆開局者。這一場的推進由開局在採用時自行登記。
 *
 * 開局在提交後錯誤的延後範圍內：提交通知丟出嚴重錯誤時，先完成入座收尾再往外丟，見 [deferringCommitFailures]。
 *
 * @param start 提交開局並完成入座收尾，回傳開局結果。開局因不准許遊戲推進而沒有提交時為 null。
 * @param reportFailure 開局失敗時回覆開局者。
 * @param reportHeld 開局因不准許遊戲推進而沒有提交時回覆開局者。
 * @return [start] 的結果。
 */
internal suspend fun startAndReport(
    start: suspend () -> Outcome<Uuid, RoomError>?,
    reportFailure: (RoomError) -> Unit,
    reportHeld: () -> Unit,
): Outcome<Uuid, RoomError>? = deferringCommitFailures {
    start().also { result ->
        when (result) {
            is Outcome.Success -> Unit
            is Outcome.Error -> reportFailure(result.error)
            null -> reportHeld()
        }
    }
}
