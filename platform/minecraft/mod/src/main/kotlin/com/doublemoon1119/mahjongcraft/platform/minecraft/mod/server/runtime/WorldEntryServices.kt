package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.server.game.command.AutomatedAdvanceManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.SetHandSortPreferenceUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepository
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.ActiveDiceRolls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.AiCharacterManager
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.AiSeatPlacementService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.SeatedParticipantService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.WorldParticipantPresenceService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.ServerLifecycleAppCoroutineScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.ServerThreadCoroutineDispatchers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.SessionBackgroundScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config.ServerConfigCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config.ServerConfigManager
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config.ServerConfigRequestService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.MahjongTileCollisionService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.CommittedFactsDispatcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ServerThreadGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TablePropRefreshScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TableBusySourceEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningControls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.MinecraftTablePresentationQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement.SettlementPageAdvancer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action.InGameCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action.MahjongTableGameActionService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.AutomaticControlUpdateService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.DecisionTimerScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.PlayerDecisionPromptFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.WinCelebrationEffectScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.report.AiDecisionObservers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryQueryService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.AiCharacterSnapshotSender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.AutomaticControlResyncReplySender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.ObserverViewPacketSender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverViewReplicationService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.AuthoritativeStatePersistence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongDataStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.TableAdoptionPersistence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.TableLocationPersistence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.PlayerConnectionLifecycleService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerPlayerIdentityStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.MahjongLobbyInfoLifecycleService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.MahjongTableRoomService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.RoomCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.RoomConfigCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.RoomInvitationService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.ServerSelectableRules
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.MahjongStoolSeatService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.SeatingSessionFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics.MatchStatisticsService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics.PlayerStatisticsQueryService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics.PlayerStatisticsTotalsService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableLifecycleService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.admin.TableAdminCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.LoadedManagedEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.TableAdoptionCandidates
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.TableAdoptionCapture
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.ReplacedTableWorldCleanup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location.TableLocationValidationService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location.TableSpaceObstructionService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay.ServerTableStatusSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.TableSourceService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.state.TableSourceRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.ServerLoopTickScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.TickMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.WorldSimulationTicks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.WorldTickWaiter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.warmup.ServerWarmUp
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldReplyGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedbackPublisher
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryOutboxWriter

/**
 * 一個存檔中，入口與生命週期需要的伺服器端服務。
 *
 * - 集中提供本體入口（事件、封包、指令、方塊、實體）與存檔生命週期需要的伺服器端服務，入口不在 mod 初始化時捕捉它們；
 *   開發工具的服務以附屬的方式掛在 [WorldRuntime] 上。
 * - 由根 Koin 容器以單例提供，每次開啟存檔時取得同一個物件。
 * - 由 Koin 建立，建構參數受編譯期檢查。
 * - [setHandSortPreference] 是 factory 的產物，在建立這個物件時取一次。
 *
 * @property serverHolder 目前的 Minecraft 伺服器。
 * @property playerIdentityStore 玩家身分的保存。
 * @property appScope 伺服器工作的 coroutine scope。
 * @property backgroundScope 不需要等待的背景工作。
 * @property dispatchers 伺服器執行緒與背景執行緒的 dispatcher。
 * @property advanceManager 自動推進。
 * @property statePersistence 權威狀態的保存接線；權威狀態、讀檔與清除都經由它的 session，見 [authoritativeStore]。
 * @property historyWriter 牌譜寫入器。
 * @property decisionTimerManager 決策計時器。
 * @property decisionAuthorityResolver 解析玩家目前的決策與計時資格。
 * @property tableLocationPersistence 牌桌位置索引的保存接線。
 * @property tableAdoptionPersistence 存檔時桌面紀錄的保存接線，讀檔後靠它接手原有桌面。
 * @property tableAdoptionCapture 擷取目前會寫入存檔的桌面紀錄。
 * @property tableAdoptionCandidates 讀檔後還沒判斷能否接手的桌面紀錄。
 * @property configManager 伺服器設定。
 * @property configState 目前的伺服器設定。
 * @property activeDiceRolls 仍有效的投擲，骰子與點數面板依它確認顯示。
 * @property activeTablePresentations 各張桌子目前的表演識別碼，一次性的桌上表演依它確認顯示。
 * @property tileCollisionService 牌的碰撞設定。
 * @property loadedManagedEntities 載入中的受管理實體，擁有者可能改變時立即重新判斷。
 * @property openingControls 各場地開局的呈現控制。
 * @property gamePresentationPublisher 對局呈現。
 * @property presentationBusyTracker 牌桌呈現是否忙碌。
 * @property presentationBusySources 把世界裡的忙碌來源登記到 [presentationBusyTracker]。
 * @property presentationQueue 牌桌呈現工作的佇列。
 * @property observerReplication 觀察者視圖同步。
 * @property observerViewSender 觀察者視圖與桌子移除的送出。
 * @property committedFactsDispatcher 已提交事實的分派。
 * @property matchStatistics 對局數據的記錄。
 * @property statisticsTotals 提供累計的對局數據給進度與擴充。
 * @property dataStatus 麻將資料的可用狀態。
 * @property gameRepository 對局查詢。
 * @property roomRepository 房間查詢。
 * @property offlineMatchPause 離線暫停。
 * @property tableStatusSource 桌面局況面板的即時資料。
 * @property playerConnections 玩家連線的生命週期。
 * @property characterSnapshots AI 角色快照的傳送。
 * @property aiCharacters AI 角色。
 * @property aiDecisionObservers 每次有結果的 AI 決策的轉送點。
 * @property participantPresence 參與者在場狀態。
 * @property seatedParticipants 入座的參與者。
 * @property aiSeatPlacement AI 座位放置。
 * @property tableLifecycle 牌桌生命週期。
 * @property replacedTableWorldCleanup 停止期間被替換的麻將桌只清世界實體。
 * @property replyGate 建立請求的回覆對象。
 * @property tableLocationValidation 牌桌位置檢查。
 * @property tableSources 牌桌的來源狀態與重建。
 * @property tableSourceRegistry 牌桌的來源狀態，開放一般寫入後交給權威狀態判斷場地是否可用。
 * @property tableLocationRegistry 牌桌位置索引。
 * @property tablePropRefresh 牌桌道具的更新。
 * @property tableSpaceObstruction 牌桌空間的阻擋檢查。
 * @property lobbyInfoLifecycle 大廳資訊。
 * @property decisionTimerScheduler 決策計時器的排程。
 * @property simulationTicks 世界模擬的 tick。
 * @property tickClock 對局的遊戲時間。
 * @property serverLoopTicks 伺服器維護工作的延遲排程。
 * @property tickWaiter 等待 tick 的工具。
 * @property winCelebrationEffects 和牌慶祝效果。
 * @property historyQueries 牌譜查詢。
 * @property statisticsQueries 對局數據查詢。
 * @property historyRetention 牌譜保留政策的協調。
 * @property roomService 牌桌房間操作。
 * @property roomInvitations 房間邀請。
 * @property gameActionService 對局操作。
 * @property settlementPageAdvancer 真人玩家都看完結算的一頁時提早換頁。
 * @property setHandSortPreference 手牌自動整理偏好的設定。
 * @property automaticControlUpdates 自動操作的更新。
 * @property automaticControlResync 自動操作重新同步請求的回覆。
 * @property stoolSeatService 凳子座位。
 * @property feedbackPublisher 玩家回饋訊息。
 * @property seatingSessionFactory 入座工作階段。
 * @property decisionPromptFactory 決策提示。
 * @property roomCommand 房間指令的處理。
 * @property roomConfigCommand 房間設定指令的處理。
 * @property inGameCommand 對局指令的處理。
 * @property historyCommand 牌譜指令的處理。
 * @property tableAdminCommand 管理進行中牌桌的指令的處理。
 * @property configCommand 設定指令的處理。
 * @property configRequests 設定畫面要求的處理。
 * @property warmUp 伺服器啟動後在背景跑的熱身。
 * @property selectableRules 目前開放的規則與它們的新房間設定。
 */
@MahjongCraftPlatformApi
class WorldEntryServices internal constructor(
    val serverHolder: ServerHolder,
    val playerIdentityStore: ServerPlayerIdentityStore,
    val appScope: ServerLifecycleAppCoroutineScope,
    val backgroundScope: SessionBackgroundScope,
    val dispatchers: ServerThreadCoroutineDispatchers,
    val advanceManager: AutomatedAdvanceManager,
    val statePersistence: AuthoritativeStatePersistence,
    val historyWriter: HistoryOutboxWriter,
    val decisionTimerManager: GameDecisionTimerManager,
    val decisionAuthorityResolver: GameDecisionAuthorityResolver,
    val tableLocationPersistence: TableLocationPersistence,
    val tableAdoptionPersistence: TableAdoptionPersistence,
    val tableAdoptionCapture: TableAdoptionCapture,
    val tableAdoptionCandidates: TableAdoptionCandidates,
    val configManager: ServerConfigManager,
    val configState: MinecraftServerConfigState,
    val activeDiceRolls: ActiveDiceRolls,
    val activeTablePresentations: ActiveTablePresentations,
    val tileCollisionService: MahjongTileCollisionService,
    val loadedManagedEntities: LoadedManagedEntities,
    val openingControls: OpeningControls,
    val gamePresentationPublisher: ServerThreadGamePresentationPublisher,
    val presentationBusyTracker: TablePresentationBusyTracker,
    val presentationBusySources: TableBusySourceEvents,
    val presentationQueue: MinecraftTablePresentationQueue,
    val observerReplication: ObserverViewReplicationService,
    val observerViewSender: ObserverViewPacketSender,
    val committedFactsDispatcher: CommittedFactsDispatcher,
    val matchStatistics: MatchStatisticsService,
    val statisticsTotals: PlayerStatisticsTotalsService,
    val dataStatus: MahjongDataStatus,
    val gameRepository: GameRepository,
    val roomRepository: RoomRepository,
    val offlineMatchPause: OfflineMatchPause,
    val tableStatusSource: ServerTableStatusSource,
    val playerConnections: PlayerConnectionLifecycleService,
    val characterSnapshots: AiCharacterSnapshotSender,
    val aiCharacters: AiCharacterManager,
    val aiDecisionObservers: AiDecisionObservers,
    internal val participantPresence: WorldParticipantPresenceService,
    internal val seatedParticipants: SeatedParticipantService,
    internal val aiSeatPlacement: AiSeatPlacementService,
    val tableLifecycle: TableLifecycleService,
    val replacedTableWorldCleanup: ReplacedTableWorldCleanup,
    val replyGate: WorldReplyGate,
    val tableLocationValidation: TableLocationValidationService,
    val tableSources: TableSourceService,
    val tableSourceRegistry: TableSourceRegistry,
    val tableLocationRegistry: TableLocationRegistry,
    val tablePropRefresh: TablePropRefreshScheduler,
    val tableSpaceObstruction: TableSpaceObstructionService,
    val lobbyInfoLifecycle: MahjongLobbyInfoLifecycleService,
    val decisionTimerScheduler: DecisionTimerScheduler,
    val simulationTicks: WorldSimulationTicks,
    val tickClock: TickMonotonicClock,
    val serverLoopTicks: ServerLoopTickScheduler,
    val tickWaiter: WorldTickWaiter,
    val winCelebrationEffects: WinCelebrationEffectScheduler,
    val historyQueries: HistoryQueryService,
    val statisticsQueries: PlayerStatisticsQueryService,
    val historyRetention: HistoryRetentionCoordinator,
    val roomService: MahjongTableRoomService,
    val roomInvitations: RoomInvitationService,
    val gameActionService: MahjongTableGameActionService,
    val settlementPageAdvancer: SettlementPageAdvancer,
    val setHandSortPreference: SetHandSortPreferenceUseCase,
    val automaticControlUpdates: AutomaticControlUpdateService,
    val automaticControlResync: AutomaticControlResyncReplySender,
    val stoolSeatService: MahjongStoolSeatService,
    val feedbackPublisher: MinecraftPlayerFeedbackPublisher,
    val seatingSessionFactory: SeatingSessionFactory,
    val decisionPromptFactory: PlayerDecisionPromptFactory,
    val roomCommand: RoomCommand,
    val roomConfigCommand: RoomConfigCommand,
    val inGameCommand: InGameCommand,
    val historyCommand: HistoryCommand,
    val tableAdminCommand: TableAdminCommand,
    val configCommand: ServerConfigCommand,
    internal val configRequests: ServerConfigRequestService,
    internal val warmUp: ServerWarmUp,
    internal val selectableRules: ServerSelectableRules,
) {
    /** 與 [appScope] 相同的物件，以 flow 的介面型別提供。 */
    val coroutineScope: AppCoroutineScope get() = appScope

    /** [statePersistence] 所屬 session 的權威狀態。 */
    val authoritativeStore: AuthoritativeStateStore get() = statePersistence.authority.store
}
