package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.api.extension.TableStep
import com.doublemoon1119.mahjongcraft.flow.api.extension.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.api.extension.WinPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.AppliedActionScoring
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPreparation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.game.service.OpeningWallStructure
import com.doublemoon1119.mahjongcraft.flow.common.game.service.PresentationReservation
import com.doublemoon1119.mahjongcraft.flow.common.game.service.toPresentation
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.playerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.layout.PhysicalWallLayoutTransitionPhase
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.logic.table.opening.OpeningDiceRoll
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.WinPresentationCleanupPlan
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.WinCelebrationShowcaseDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDicePresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollTimeline
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TableEndListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinCelebrationRequestAdjusters
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinPresentationProbes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongSoundTimelineEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MeldActionPopupTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.TileActionPopupKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.AiCharacterManager
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.dice.ActiveDiceRolls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.ResolvedTableContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.TableContextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.CenterReservationRelease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.DiceOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningControl
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningControls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.RetirementObligation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.RolledDice
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.SeatOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.WallOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.PendingLeaseReservation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TablePresentationOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.MinecraftPresentationServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationEntryContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationSettlementAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.restore.TablePropRestoration
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.restore.TablePropRestoreDebts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement.ExhaustiveDrawLaunch
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement.ExhaustiveDrawPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement.MatchSettlementReplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement.ObserverResultPublication
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement.WinPresentationProgress
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action.TileEntityLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.ExhaustiveDrawSettlementPresentationScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.MatchSettlementPresentationScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.WinCelebrationEffectScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.WinCelebrationShowcaseScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.WinSettlementPresentationScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.showcaseWingCards
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerAiPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerPlayerIdentityStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableLifecycleService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay.PersistentTableOverlayCoordinator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.TablePropRefreshRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile.TileAnimationSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile.spawnTableTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.WorldTickWaiter
import com.doublemoon1119.mahjongcraft.platform.minecraft.seating.MahjongSeatingPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.seating.MahjongSeatingTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.sound.GameActionSoundPresentationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.MahjongTileSelectionConfirmPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.MahjongTileSelectionConfirmPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerInfoPresentationFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerInfoPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerScoreChange
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongRoundInfoPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongRoundInfoPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.cornerWidthsBySeat
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.settlement.exhaustiveDrawSettlementStageInputs
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.settlement.findTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.settlement.tileAssetKeysById
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.CenterReservation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.BuiltInMinecraftTileAppearances
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.UNKNOWN_TILE_ASSET_KEY
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.backAppearance
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.MahjongWinCelebrationPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.WinCelebrationEffectSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrder
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrderEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrderSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.UnsortedHandTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.ArrangedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongMeldTileGroup
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongPlayerAreaLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongPlayerAreaPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongPlayerAreaPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileArrangement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.PlannedTileMotion
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.PlannedTileMotionSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TableStepMotionPlanner
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileMotionKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileMotionPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongInitialDealPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTableWallClearance
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallOpeningPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallProjectionContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallTransitionPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallTransitionResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.TileWallTransitionMotionDecision
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.TileWallTransitionMotionPlanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.phys.Vec3
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random
import kotlin.uuid.Uuid

/**
 * 將對局呈現請求交給 Minecraft 呈現元件。世界與實體操作在伺服器主執行緒執行。
 *
 * - 每個請求屬於「場地 + 場次」。改動世界、平台暫存或送出封包的每一段工作都在佇列的效果區段內執行，區段的條件是場地仍是
 *   這一場（帶開局世代的請求還要是同一個開局世代；和牌與流局的結果還要是產生結果的那一局；開局項目還要是同一局，且是這個開局的控制；
 *   清除被移除的場次與刷新不限定場次），不符就略過，見 [TablePresentationOwnership]。開局結果的完成（座位結果、擲骰失敗、
 *   發牌屏障）是記憶體內的信號，在本體的 `finally` 與結算動作各做一次。
 * - 所有呈現工作經 [ownership] 加入存檔的呈現佇列，依發布順序在主執行緒開始。開局的座位、牌牆、擲骰與發牌各是一個項目，
 *   以 [openingControls] 中這個開局的控制交接依賴結果：擲骰與發牌等牌牆結果，桌況步驟等發牌屏障。
 * - 開局的牌牆在呈現前做一次重設：換成新的一場時重設兩條呈現時間軸，並履行前一個開局留下、轉給這個開局的清理
 *   （例如它的骰子與桌中央預約），見 [resetOpening]。同一場換局不重設時間軸。舊場的實體依擁有者自行退休。
 * - 對局移除後以 [clearRemovedMatch] 只清除被移除的那一場。
 *
 * @property characters 世界角色的名冊收斂入口。
 * @property aiDisplayNames 以當場角色描述及房間順序解析 AI 名稱。
 * @property seatingPresenter 開局座位傳送的實際呈現邏輯。
 * @property diceRollPresenter 正式擲骰的實際呈現邏輯。
 * @property tileWallPresenter 正式牌牆的實際呈現邏輯。
 * @property playerAreaPresenter 手牌、摸牌位、副露與另置牌的呈現元件。
 * @property tablePropPresenter 規則桌面物件（例如點棒）的差量同步邏輯。
 * @property roundInfoPresenter 桌面中央局況顯示的實際呈現邏輯。
 * @property roundInfoLineDisplayRegistry 依規則模組建立局況行並查詢其翻譯資訊。
 * @property playerInfoPresenter 座位玩家資訊的呈現邏輯。
 * @property tileSelectionConfirmPresenter 實體選牌確認提示的呈現邏輯。
 * @property tableLocationRegistry 麻將桌最後已知位置索引。
 * @property tableContexts 解析桌子所在的世界與方塊實體。
 * @property arranger 依桌況算出整桌牌的擺放與擺放用到的規則資料。
 * @property tableProps 擺放與重擺規則的桌上物件，並更新重擺債務。
 * @property serverHolder 目前運行中的 server，只供加入佇列之前判斷伺服器是否運行。
 * @property playerIdentities 真人最後已知普通名稱來源。
 * @property busyTracker 查詢／標記該桌是否呈現動畫播放中，供輸入分派入口與自動操作心跳擋下操作，見
 *   [TablePresentationBusyTracker] KDoc。
 * @property openingControls 各場地開局的座位、牌牆、擲骰、發牌之間的依賴與共用資料。
 * @property presentedTables 各桌最後一次呈現的場次、桌況與擺放。
 * @property activeDiceRolls 仍有效的投擲。開局每次投擲擺出骰子之前登記。
 * @property activeTablePresentations 各張桌子目前的表演識別碼。一次性的表演工作在加入佇列時擷取，生成前確認仍有效。
 * @property restoreDebts 桌中央預約移除物件後欠重擺的桌子。
 * @property spawnGateway 主執行緒實體生成閘道。
 * @property winCelebrationAdjusters 和牌演出開始前調整展示請求。
 * @property winPresentationProbes 開發工具觀察和牌與流局演出步驟的探針。
 * @property tableEndListeners 對局結束時通知，清掉只屬於這桌的暫存設定。
 * @property ownership 呈現工作的場次歸屬與加入呈現佇列的入口。
 * @property removedMatchCleanup 對局移除後清除被移除的那一場留下的資源。
 * @property moduleRegistry 解析對局採用的規則模組，取得 [publishWinCelebration] 算牌序需要的 `tileOrder`。
 * @property effectScheduler 胡牌慶祝演出降臨特效（粒子聚合光柱）的排程器。
 * @property showcaseScheduler 胡牌手牌展示排程器。
 * @property exhaustiveDrawSettlementScheduler 流局結算呈現排程器。
 * @property winSettlementScheduler 胡牌結算呈現排程器。
 * @property matchSettlementScheduler 整場排名結算呈現排程器。
 * @property tableOverlayCoordinator 桌級持久面板協調器。
 * @property tileAssetRegistry 牌面資產與材質註冊表。
 * @property gameActionSoundPresentationRegistry 動作聲音與宣告語音呈現註冊表。
 * @property resultPublication 在和牌或流局結算呈現開始時揭曉局結算並送給結算排行中的真人。
 * @property handOrders 記錄並交付本人手牌排列，與牌張動作同時生效。
 * @property tableStateDelivery 在呈現排定時捕捉桌子來源，手牌排列以這個來源寫入。
 * @property worldTickWaiter 等待指定世界時間的工具。
 * @property visibilityPolicy 以公共讀取者裁切全桌共用演出的牌面與外觀。
 * @property actionContextResolver 選牌面板生效前重算玩家目前的決策。
 */
class ServerThreadGamePresentationPublisher(
    private val characters: AiCharacterManager,
    private val aiDisplayNames: ServerAiPlayerDisplayNameResolver,
    private val seatingPresenter: MahjongSeatingPresenter,
    private val diceRollPresenter: MahjongDiceRollPresenter,
    private val tileWallPresenter: MahjongTileWallPresenter,
    private val playerAreaPresenter: MahjongPlayerAreaPresenter,
    private val tablePropPresenter: TablePropPresenter,
    private val roundInfoPresenter: MahjongRoundInfoPresenter,
    private val roundInfoLineDisplayRegistry: RoundInfoLineDisplayRegistry,
    private val playerInfoPresenter: MahjongPlayerInfoPresenter,
    private val tileSelectionConfirmPresenter: MahjongTileSelectionConfirmPresenter,
    private val tableLocationRegistry: TableLocationRegistry,
    private val tableContexts: TableContextResolver,
    private val arranger: TableTileArranger,
    private val tableProps: TablePropRestoration,
    private val serverHolder: ServerHolder,
    private val playerIdentities: ServerPlayerIdentityStore,
    private val busyTracker: TablePresentationBusyTracker,
    private val openingControls: OpeningControls,
    private val presentedTables: PresentedTables,
    private val activeDiceRolls: ActiveDiceRolls,
    private val activeTablePresentations: ActiveTablePresentations,
    private val restoreDebts: TablePropRestoreDebts,
    private val spawnGateway: EntitySpawnGateway,
    private val winCelebrationAdjusters: WinCelebrationRequestAdjusters,
    private val winPresentationProbes: WinPresentationProbes,
    private val tableEndListeners: TableEndListeners,
    private val ownership: TablePresentationOwnership<MinecraftPresentationServerThread>,
    private val removedMatchCleanup: RemovedMatchCleanup,
    private val moduleRegistry: MahjongModuleRegistry,
    private val effectScheduler: WinCelebrationEffectScheduler,
    private val showcaseScheduler: WinCelebrationShowcaseScheduler,
    private val exhaustiveDrawSettlementScheduler: ExhaustiveDrawSettlementPresentationScheduler,
    private val winSettlementScheduler: WinSettlementPresentationScheduler,
    private val matchSettlementScheduler: MatchSettlementPresentationScheduler,
    private val tableOverlayCoordinator: PersistentTableOverlayCoordinator,
    private val tileAssetRegistry: MinecraftTileAssetRegistry,
    private val gameActionSoundPresentationRegistry: GameActionSoundPresentationRegistry,
    private val resultPublication: ObserverResultPublication,
    private val handOrders: HandOrderDelivery,
    private val tableStateDelivery: TableStateDelivery,
    private val worldTickWaiter: WorldTickWaiter,
    private val visibilityPolicy: GameVisibilityPolicy,
    private val actionContextResolver: PlayerActionContextResolver,
) : GamePresentationPublisher,
    TableSnapshotPresenter,
    TableSnapshotAdopter,
    MatchSettlementReplay {
    /** 呈現略過、生成失敗與排程狀態的診斷記錄。 */
    private val logger = mahjongCraftLogger(ServerThreadGamePresentationPublisher::class)

    /**
     * 桌子最後一次呈現的結果，只在屬於 [matchId] 時採用。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 查詢者所屬場次。
     * @return 同一場的呈現結果。沒有或屬於別場時為 null。
     */
    private fun presentedTable(gameId: Uuid, matchId: Uuid): PresentedTable? = presentedTables[gameId]?.takeIf { it.matchId == matchId }

    /** 清除新伺服器 session 不應沿用的桌面物件 reservation。 */
    fun startTablePropSession() {
        tablePropPresenter.resetSession()
    }

    /**
     * 加入佇列時擷取的表演識別碼是否仍有效。加入時場地已不是這一場、或等待期間場地換場或這一場的識別碼被作廢時無效，
     * 工作不生成一次性的表演。
     *
     * @param gameId 桌子識別碼。
     * @param presentationKey 加入佇列時擷取的表演識別碼。加入時場地已不是這一場時為 null。
     * @param operation 診斷記錄使用的名稱。
     * @return 仍有效時為 true。
     */
    private fun presentationStillActive(gameId: Uuid, presentationKey: Uuid?, operation: String): Boolean {
        val active = presentationKey != null && activeTablePresentations.isActive(gameId, presentationKey)
        if (!active) logger.debug("Skipped a table presentation cleared after it was queued: gameId={} operation={}", gameId, operation)
        return active
    }

    /**
     * 在動作者座位旁排定一次規則登記的動作音效。沒有登記音效的動作不播放。
     *
     * @param gameId 對局識別碼。
     * @param resolved 已解析的桌子位置與世界。
     * @param state 目前的權威桌況。
     * @param actorId 執行動作的玩家。
     * @param action 已成立的動作。
     * @param playAtGameTime 播放的遊戲時間。
     * @param presentationKey 加入佇列時擷取的表演識別碼。已無效或沒有取得時不生成。
     */
    private fun spawnActionSound(
        gameId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        actorId: Uuid,
        action: GameAction,
        playAtGameTime: Long,
        presentationKey: Uuid?,
    ) {
        if (presentationKey == null || !presentationStillActive(gameId, presentationKey, "game-action-sound")) return
        val actorSeatIndex = state.players.indexOfFirst { player -> player.id == actorId }
        if (actorSeatIndex < 0) return
        val ruleModuleId = moduleRegistry.getModule(state.config).id
        val sound = gameActionSoundPresentationRegistry.find(ruleModuleId, action) ?: return
        // 宣告聲從該座位的椅子上、坐著的人頭部的高度發出，與手牌怎麼排無關。
        val seat = MahjongSeatingTableLayout.seatPlacements(
            layout = MahjongTableSeatLayout.forPlayerCount(state.players.size),
            controllerX = resolved.location.x,
            controllerY = resolved.location.y,
            controllerZ = resolved.location.z,
            tableFacing = resolved.facing,
        )[actorSeatIndex]
        val entity = MahjongSoundTimelineEntity(world = resolved.world).apply {
            moveTo(seat.x, seat.y + SEATED_HEAD_HEIGHT, seat.z, seat.yaw, 0.0f)
            configure(gameId, sound.soundId, sound.volume, sound.pitch, playAtGameTime)
            bindPresentation(presentationKey)
        }
        if (!spawnGateway.spawn(resolved.world, entity, "game-action-sound", gameId)) {
            logger.warn("Action sound gameId={} actorId={} failed to spawn sound timeline", gameId, actorId)
        }
    }

    /**
     * 在玩家資訊上排定一次收付的分數增減提示。
     *
     * @param gameId 對局識別碼。
     * @param matchId 請求所屬的場次。
     * @param resolved 已解析的桌子位置與世界。
     * @param state 目前的權威桌況，用來把玩家換成座位。
     * @param scoring 已套用的收付。
     * @param startGameTime 開始顯示的遊戲時間。
     */
    private fun showScoreChanges(
        gameId: Uuid,
        matchId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        scoring: AppliedActionScoring,
        startGameTime: Long,
    ) {
        val changes = scoring.scoreDeltas.mapNotNull { (playerId, delta) ->
            val seatIndex = state.players.indexOfFirst { it.id == playerId }.takeIf { it >= 0 } ?: return@mapNotNull null
            MahjongPlayerScoreChange(
                seatIndex = seatIndex,
                delta = delta,
                startGameTime = startGameTime,
                endGameTime = startGameTime + MahjongPlayerScoreChange.DISPLAY_DURATION_TICKS,
            )
        }
        playerInfoPresenter.showScoreChanges(gameId, matchId, resolved.location, changes)
    }

    /** 流局結算的演出，見 [ExhaustiveDrawPresentation]。 */
    private val exhaustiveDraws = ExhaustiveDrawPresentation(
        probes = winPresentationProbes,
        captureIdentity = resultPublication::capture,
        captureTicket = tableStateDelivery::capture,
        reveal = resultPublication::revealDraw,
        launch = ExhaustiveDrawLaunch.of(ownership, activeTablePresentations::admit),
    )

    /** 流局結算的演出，見 [ExhaustiveDrawPresentation]。舞台照表演識別碼與桌子解析確認，見 [showExhaustiveDrawSettlement]。 */
    override fun publishExhaustiveDrawSettlement(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        preparation: ExhaustiveDrawSettlementPreparation,
    ) = exhaustiveDraws.publish(
        venueId = gameId,
        matchId = matchId,
        openingGeneration = openingGeneration,
        roundSerial = roundSerial,
        preparation = preparation,
        display = ::showExhaustiveDrawSettlement,
    )

    /**
     * 擺出流局結算的舞台。表演已失效或桌子無法解析時不擺；擺不下時記錄警告。擺好之後先呼叫 [staged]，再延長演出時間。
     *
     * @param world 伺服器。
     * @param presentationKey 表演識別碼。場地已不是這一場時為 null。
     * @param game 確認過的對局。
     * @param request 準備好的請求。
     * @param staged 舞台擺好時呼叫。
     */
    private fun showExhaustiveDrawSettlement(
        world: MinecraftPresentationServerThread,
        presentationKey: Uuid?,
        game: Game,
        request: ExhaustiveDrawSettlementPresentationRequest,
        staged: () -> Unit,
    ) {
        val gameId = game.id
        val matchId = game.matchId
        val operation = ExhaustiveDrawPresentation.OPERATION
        logExhaustiveDrawSettlement(gameId, request)
        if (presentationKey == null || !presentationStillActive(gameId, presentationKey, operation)) return
        val resolved = tableContexts.resolve(world.server, gameId, operation) ?: return
        val tableState = game.tableState
        val stageInputs = exhaustiveDrawSettlementStageInputs(
            request = request,
            tableState = tableState,
            cornerWidthsBySeat = cornerWidthsBySeat(gameId, matchId, tableState),
            tileLayout = arranger.tileLayoutFor(tableState),
            wallClearance = roundWallClearance(tableState),
            revealedTileFaces = visibilityPolicy.publicTileFaces(tableState, request.players.flatMap { it.revealedHandTileIds }),
            tileAssetRegistry = tileAssetRegistry,
        )
        val endGameTime = exhaustiveDrawSettlementScheduler.schedule(
            world = resolved.world,
            tableId = gameId,
            matchId = matchId,
            tiles = TileEntityLookup.ofMatch(resolved.world, matchId),
            presentationKey = presentationKey,
            controllerPos = BlockPos(resolved.location.x, resolved.location.y, resolved.location.z),
            tableFacing = resolved.facing,
            placement = MahjongTileTableLayout.showcaseStagePlacement(
                controllerX = resolved.location.x,
                controllerY = resolved.location.y,
                controllerZ = resolved.location.z,
            ),
            request = request,
            waitingTileAssetsBySeat = stageInputs.waitingTileAssetsBySeat,
            revealedTileAssetsById = stageInputs.revealedTileAssetsById,
            handShiftsBySeat = stageInputs.handShiftsBySeat,
        )
        if (endGameTime == null) {
            logger.warn("Skipped the exhaustive draw settlement display for game {} because the display could not be placed", gameId)
        } else {
            staged()
            resolved.tableState.extendPresentationUntil(endGameTime)
            logger.debug("Exhaustive draw settlement presentation created gameId={} endGameTime={}", gameId, endGameTime)
        }
    }

    /**
     * 記錄一次流局結算的內容，供除錯。
     *
     * @param gameId 對局識別碼。
     * @param request 準備好的流局結算呈現資料。
     */
    private fun logExhaustiveDrawSettlement(gameId: Uuid, request: ExhaustiveDrawSettlementPresentationRequest) {
        logger.debug(
            "Exhaustive draw settlement gameId={} reason={} players={}",
            gameId,
            request.reasonId,
            request.players.map { player ->
                val ranking = player.ranking
                mapOf(
                    "playerId" to ranking.playerId,
                    "seatIndex" to ranking.seatIndex,
                    "previousScore" to ranking.previousScore,
                    "currentScore" to ranking.currentScore,
                    "previousRank" to ranking.previousRank,
                    "currentRank" to ranking.currentRank,
                    "handDisclosure" to player.handDisclosure,
                    "waitingTiles" to player.waitingTiles.map(Any::toString),
                )
            },
        )
    }

    override fun publishMatchSettlement(gameId: Uuid, matchId: Uuid, request: MatchSettlementPresentationRequest) {
        logger.debug(
            "Match settlement gameId={} rule={} players={}",
            gameId,
            request.ruleModuleId,
            request.players.map { player ->
                mapOf(
                    "playerId" to player.playerId,
                    "seatIndex" to player.seatIndex,
                    "initialSeatIndex" to player.initialSeatIndex,
                    "finalScore" to player.finalScore,
                    "finalRank" to player.finalRank,
                )
            },
        )
        if (serverHolder.current() == null) return
        // 對局結束：通知只屬於這桌的暫存設定清掉，不跨到下一場；gameId 就是該桌的 tableId（整個呈現層都以它查桌）。
        // 在發布時通知，不放在呈現工作內：呈現因換場、桌子不見或重建而略過時，通知仍要送出。
        tableEndListeners.notifyTableEnded(gameId)
        launchMatchSettlement(gameId, matchId, request, operation = "publishMatchSettlement")
    }

    override fun replay(game: Game) {
        if (serverHolder.current() == null) return
        val request = MatchSettlementPresentationRequest.of(game, moduleRegistry.getModule(game.tableState.config).id)
        launchMatchSettlement(game.id, game.matchId, request, operation = "replayMatchSettlement")
    }

    /**
     * 加入排出整場結算面板的呈現工作，加入當下讓整桌忙碌，面板生成後把整桌呈現期限延長到面板結束。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 已結束的場次。
     * @param request 面板顯示的資料。
     * @param operation 診斷記錄與忙碌標記使用的名稱。
     */
    private fun launchMatchSettlement(gameId: Uuid, matchId: Uuid, request: MatchSettlementPresentationRequest, operation: String) {
        ownership.launch(
            venueId = gameId,
            matchId = matchId,
            operation = operation,
            blocksTable = true,
            capture = { activeTablePresentations.admit(gameId, matchId) },
        ) { world, presentationKey, _ ->
            if (presentationKey == null || !presentationStillActive(gameId, presentationKey, operation)) return@launch
            try {
                val resolved = tableContexts.resolve(world.server, gameId, operation) ?: return@launch
                val end = matchSettlementScheduler.schedule(
                    world = resolved.world,
                    tableId = gameId,
                    matchId = matchId,
                    presentationKey = presentationKey,
                    controllerPos = BlockPos(resolved.location.x, resolved.location.y, resolved.location.z),
                    placement = MahjongTileTableLayout.showcaseStagePlacement(resolved.location.x, resolved.location.y, resolved.location.z),
                    earliestStartGameTime = resolved.tableState.presentationBusyUntilGameTime,
                    request = request,
                )
                if (end != null) resolved.tableState.extendPresentationUntil(end)
            } catch (cause: Exception) {
                logger.warn("Failed to present the match settlement for gameId={} ({})", gameId, operation, cause)
            }
        }
    }

    /**
     * 加入開局的擲骰項目，並把牌牆落地的等待時間加入骰子動畫。沒有擲骰時不加入。
     *
     * - 加入時同一個開局必須已有牌牆項目，且還沒有擲骰項目；否則不加入。
     * - 等 holds 與牌牆結果，再確認仍是這個開局：
     *   - 實體牌牆：以牌牆開始時間為錨點，先等落地。
     *   - 沒有實體牌牆：以清牆完成的時間為錨點，不等落地。
     *   - 牌牆失敗：不擲骰。
     * - 每次等待之後確認仍是這個開局，不符就停止。
     * - 每次投擲擺出之前產生投擲識別碼與實體識別碼，記到控制上並登記為有效，見 [runOpeningRolls]。
     * - 結算時擲骰結果尚未設定就記為失敗；關閉桌中央預約槽並履行其中的預約（先清除這個開局的骰子再釋放）；再履行清除骰子的資源。
     *   兩者都只作用於這個開局記下的投擲，已轉移或已履行時不重複。
     */
    override fun publishOpeningRolls(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        rolls: List<OpeningDiceRoll>,
    ) {
        if (serverHolder.current() == null) {
            logger.debug("Skipped a table presentation for game {} because the server is not running (step: publishOpeningRolls)", gameId)
            return
        }
        if (rolls.isEmpty()) return
        val diceResource = AtomicReference<RetirementObligation?>()
        ownership.submitOpening(gameId, matchId, "publishOpeningRolls", blocksTable = true) {
            val control = openingControls.find(gameId, matchId, openingGeneration, roundSerial)?.takeIf { it.wallAdmitted && !it.diceAdmitted }
            if (control == null) {
                logger.warn("Skipped opening dice without a wall of the same opening: gameId={} generation={}", gameId, openingGeneration)
                return@submitOpening null
            }
            OpeningAdmission(
                body = { context, awaitHolds ->
                    try {
                        runOpeningRolls(context, control, rolls, diceResource, awaitHolds)
                    } finally {
                        control.dice.compareAndSet(null, DiceOutcome.Failed)
                    }
                },
                settlement = listOf(
                    PresentationSettlementAction("fail the dice outcome", worldAffine = false) { control.dice.compareAndSet(null, DiceOutcome.Failed) },
                    PresentationSettlementAction("close the center reservation", worldAffine = true) {
                        openingControls.closeReservation(control)?.let { reservation -> openingControls.fulfil(control, reservation) }
                    },
                    PresentationSettlementAction("clear the opening dice", worldAffine = true) {
                        diceResource.get()?.let { resource -> openingControls.fulfil(control, resource) }
                    },
                ),
                publish = { openingControls.admit(control) { diceAdmitted = true } },
            )
        }
    }

    /**
     * 擲骰項目的本體。
     *
     * - 每次投擲擺出之前產生投擲識別碼與骰子、結果舞台的實體識別碼，記到控制上（第一次一併發布清除骰子的資源），再登記為有效。
     *   控制已不是目前的開局時不記也不擺，結束項目。
     * - 下一次投擲擺出之前，前一次投擲改為無效；骰子呈現器也會替換前一次的骰子與結果舞台。
     * - 每次投擲的記錄與擺出、最後記為成功各在一個效果區段內，條件是仍是這個開局；等待之間只讀確認。
     *
     * @param context 項目的佇列環境。
     * @param control 開局控制。
     * @param rolls 依順序的擲骰。
     * @param diceResource 第一次記錄投擲時建立的清除骰子資源，結算時履行。
     * @param awaitHolds 等待 holds。
     */
    private suspend fun runOpeningRolls(
        context: PresentationEntryContext<MinecraftPresentationServerThread>,
        control: OpeningControl,
        rolls: List<OpeningDiceRoll>,
        diceResource: AtomicReference<RetirementObligation?>,
        awaitHolds: suspend () -> Unit,
    ) {
        val gameId = control.venueId
        awaitHolds()
        val wall = control.wall.await()
        val game = ownedOpening(control) ?: return
        val (timelineAnchor, landingTicks) = when (wall) {
            is WallOutcome.Started -> wall.time to control.wallDropTicks
            is WallOutcome.NoWall -> wall.time to 0
            is WallOutcome.Failed -> return
        }
        val resolved = tableContexts.resolve(context.world.server, gameId, "publishOpeningRolls") ?: return
        val timeline = MahjongDiceRollTimeline.segments(rolls.map { it.dice.values.size }, landingTicks)
        val state = game.tableState
        val seatLayout = MahjongTableSeatLayout.forPlayerCount(state.players.size)
        var previousRollKey: Uuid? = null
        rolls.zip(timeline).forEach { (roll, segment) ->
            worldTickWaiter.await(resolved.world, timelineAnchor + segment.startOffsetTicks)
            var recorded = false
            ownedOpeningEffect(context, control) {
                recorded = presentRoll(control, resolved, state, seatLayout, roll, diceResource, previousRollKey)?.also { previousRollKey = it } != null
            }
            if (!recorded) return
            worldTickWaiter.await(resolved.world, timelineAnchor + segment.endOffsetTicks)
            if (!mayContinue(control)) return
        }
        ownedOpeningEffect(context, control) { control.dice.compareAndSet(null, DiceOutcome.Succeeded) }
    }

    /**
     * 記錄並擺出一次投擲，見 [runOpeningRolls]。在效果區段內呼叫。
     *
     * @param control 開局控制。
     * @param resolved 已解析的桌子與世界。
     * @param state 開局的桌況。
     * @param seatLayout 座位配置。
     * @param roll 這一次投擲。
     * @param diceResource 第一次記錄投擲時建立的清除骰子資源。
     * @param previousRollKey 前一次投擲的識別碼。第一次投擲時為 null。
     * @return 這一次投擲的識別碼。控制已不是目前的開局而沒有記錄時為 null。
     */
    private fun presentRoll(
        control: OpeningControl,
        resolved: ResolvedTableContext,
        state: TableState,
        seatLayout: MahjongTableSeatLayout,
        roll: OpeningDiceRoll,
        diceResource: AtomicReference<RetirementObligation?>,
        previousRollKey: Uuid?,
    ): Uuid? {
        val gameId = control.venueId
        val actorSeatIndex = state.players.indexOfFirst { it.id == roll.playerId }
        check(actorSeatIndex >= 0) { "Opening dice roll actor is not seated: ${roll.playerId}" }
        val rollKey = Uuid.random()
        val stageEntityId = Uuid.random()
        val dice = roll.dice.values.map { point ->
            MahjongDicePresentation(
                point = point,
                animationSeed = Random.nextLong(),
                entityId = Uuid.random(),
            )
        }
        val rolled = RolledDice(rollKey = rollKey, location = resolved.location, entityIds = dice.map(MahjongDicePresentation::entityId) + stageEntityId)
        val recorded = openingControls.recordRoll(control, rolled) {
            openingDiceResource(control).also(diceResource::set)
        }
        if (!recorded) return null
        previousRollKey?.let(activeDiceRolls::invalidate)
        activeDiceRolls.registerFormal(rollKey = rollKey, tableId = gameId, matchId = control.matchId)
        val presentation = MahjongDiceRollPresentation(
            tableId = gameId,
            matchId = control.matchId,
            tableLocation = resolved.location,
            tableFacing = resolved.facing,
            throwSide = seatLayout.sideOf(actorSeatIndex),
            rollSequence = openingControls.rollSequence(control, roll.rollIndex),
            dice = dice,
            rollKey = rollKey,
            stageEntityId = stageEntityId,
            extraLeadDelayTicks = 0,
        )
        val result = diceRollPresenter.present(presentation)
        if (result == MahjongDiceRollPresentationResult.SPAWN_FAILED) {
            error("Dice roll presentation failed to spawn")
        }
        return rollKey
    }

    /**
     * 開局第一個項目（座位或牌牆）取得開局控制。開局已不是場地權威狀態中的開局、又沒有同一個開局的控制時不加入，
     * 所以較晚才送達的舊開局不會取代較新的開局。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 開局所屬場次。
     * @param openingGeneration 開局世代。
     * @param roundSerial 開局的局。
     * @return 開局控制。不加入時為 null。
     */
    private fun installOpening(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int): OpeningControl? {
        val control = openingControls.joinOrInstall(gameId, matchId, openingGeneration, roundSerial) {
            ownership.ownedGame(gameId, matchId, openingGeneration)?.tableState?.roundSerial == roundSerial
        }
        if (control == null) {
            logger.debug("Skipped a late opening item of a replaced opening: gameId={} generation={} roundSerial={}", gameId, openingGeneration, roundSerial)
        }
        return control
    }

    /**
     * 開局項目在掛起後恢復時是否可以繼續：場地仍是這一場這個開局世代的這一局，且控制仍是場地目前的開局。
     *
     * @param control 開局控制。
     * @return 可以繼續時為 true。
     */
    private fun mayContinue(control: OpeningControl): Boolean = ownedOpening(control) != null

    /**
     * 場地目前的對局，只在仍是 [control] 這個開局（場次、開局世代與局都相同）、且控制沒有被取代或失效時採用。
     *
     * @param control 開局控制。
     * @return 確認過的對局。不符時為 null。
     */
    private fun ownedOpening(control: OpeningControl): Game? = ownership.ownedGame(control.venueId, control.matchId, control.openingGeneration)
        ?.takeIf { it.tableState.roundSerial == control.roundSerial && openingControls.isCurrent(control) }

    /**
     * 在效果區段內確認仍是 [control] 這個開局（見 [ownedOpening]），再以確認時取得的對局執行 [block]。
     *
     * @param context 開局項目的佇列環境。
     * @param control 開局控制。
     * @param block 不掛起的寫入，收到確認過的對局。
     * @return 已執行時為 true。佇列已不允許寫入或已不是這個開局時為 false。
     */
    private fun ownedOpeningEffect(
        context: PresentationEntryContext<MinecraftPresentationServerThread>,
        control: OpeningControl,
        block: (Game) -> Unit,
    ): Boolean {
        var game: Game? = null
        return context.effect(condition = { ownedOpening(control)?.also { game = it } != null }) { block(checkNotNull(game)) }
    }

    /**
     * 釋放 [control] 這個開局的桌中央預約的義務，依序兩個步驟、各自隔離失敗：
     *
     * - 清除這個開局的骰子，見 [clearOpeningDice]。排在釋放之前，所以重擺出的桌中央物件不會與這個開局的骰子同時出現。
     * - 釋放預約；確實釋放時依場地目前的對局重擺桌上物件，見 [CenterReservationRelease]。
     *
     * @param control 開局控制。
     * @param server 建立義務的項目擷取的伺服器，重擺使用。
     * @return 義務。
     */
    private fun centerReservation(control: OpeningControl, server: MinecraftServer): RetirementObligation {
        val gameId = control.venueId
        val controlId = control.controlId
        val center = centerReservationOf(control)
        val step = CenterReservationRelease(
            // 釋放的是這一場最後一份生效中的預約時先標成待重擺，下面的重擺被中斷時由之後的 tick 補畫。
            release = { tablePropPresenter.releaseCenter(center).also { last -> if (last) restoreDebts.markRepaintDue(gameId, control.matchId) } },
            repaint = { tableProps.repaintOwned(server, gameId, control.matchId, "centerReservation", scheduleRetry = true) },
        )
        return RetirementObligation(
            name = "center reservation $controlId",
            matchId = control.matchId,
            steps = listOf(
                "clear the opening dice" to { clearOpeningDice(control) },
                "release the center reservation" to step::run,
            ),
        )
    }

    /**
     * 只清除 [control] 這個開局骰子的資源，讓沒有桌中央預約的開局也會清除骰子。擲骰項目第一次記錄投擲時發布。
     *
     * @param control 開局控制。
     * @return 資源。
     */
    private fun openingDiceResource(control: OpeningControl): RetirementObligation = RetirementObligation(
        name = "opening dice ${control.controlId}",
        matchId = control.matchId,
        steps = listOf(element = "clear the opening dice" to { clearOpeningDice(control) }),
    )

    /**
     * 清除 [control] 記下的每一次投擲：先把投擲改為無效，再以識別碼移除已載入的骰子與結果舞台，與位置索引無關。
     *
     * - 沒有載入的實體之後載入時因投擲已無效而在顯示之前移除。
     * - 可重試：只作用於同一批識別碼，不會碰到之後開局的骰子。
     *
     * @param control 開局控制。
     */
    private fun clearOpeningDice(control: OpeningControl) {
        val rolled = openingControls.rolledDice(control)
        rolled.forEach { roll -> activeDiceRolls.invalidate(roll.rollKey) }
        rolled.forEach { roll -> diceRollPresenter.discard(roll.location, roll.entityIds) }
    }

    /**
     * [control] 這個開局的桌中央預約。一個開局控制最多一份預約，所以沿用在 session 內唯一的控制識別碼。
     *
     * @param control 開局控制。
     * @return 預約。
     */
    private fun centerReservationOf(control: OpeningControl): CenterReservation = CenterReservation(control.venueId, control.matchId, control.controlId)

    /** 以一張待執行 lease 預備開局呈現；開局呈現排入時各自取得 lease，之後才釋放這一張。 */
    override fun reserveOpening(gameId: Uuid, matchId: Uuid): PresentationReservation = PendingLeaseReservation(busyTracker.beginPending(gameId, matchId, "opening reservation"))

    /**
     * 以一張待執行 lease 預備本局結算呈現；結算呈現排入時各自取得 lease，這一張持有到局末接續返回或工作退出。
     * 場地已不是這一場時仍回傳 lease，它只是不讓任何一場忙碌。
     */
    override fun reserveRoundConclusion(gameId: Uuid, matchId: Uuid): PresentationReservation = PendingLeaseReservation(busyTracker.beginPending(gameId, matchId, "round conclusion reservation"))

    /**
     * 呈現牌牆。
     *
     * - 新開局（[isNewOpening]）是開局的牌牆項目，見 [publishOpeningWall]；[wall] 為 null 或沒有牌時是沒有實體牌牆的開局。
     * - 其他是靜態呼叫：非空內容在桌上直接重建牌牆，空內容清除桌上的牌牆。之後加入的工作開始時牌牆已經擺好。
     * - 清除牌牆時在加入準備內擷取這個開局的控制，執行時先退休它（清除這個開局的骰子、釋放桌中央預約並重擺），再清牌牆。
     */
    override fun publishWallStructure(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        wall: OpeningWallStructure?,
        dealerSeatIndex: Int,
        reservedWallTileIds: Set<Uuid>,
        openingDiceCounts: List<Int>,
        isNewOpening: Boolean,
        revealedTileIds: Set<Uuid>,
    ) {
        if (serverHolder.current() == null) {
            logger.debug("Skipped a table presentation for game {} because the server is not running (step: publishWallStructure)", gameId)
            return
        }
        val physicalWall = wall?.takeIf { it.assemblyStructure.isNotEmpty() }
        val content = physicalWall?.let { structure ->
            WallContent(
                structure = structure,
                dealerSeatIndex = dealerSeatIndex,
                reservedWallTileIds = reservedWallTileIds,
                openingDiceCounts = openingDiceCounts,
                revealedTileIds = revealedTileIds,
            )
        }
        when {
            isNewOpening -> publishOpeningWall(gameId, matchId, openingGeneration, roundSerial, content)
            content == null -> ownership.launch(
                venueId = gameId,
                matchId = matchId,
                openingGeneration = openingGeneration,
                operation = "clearWallStructure",
                blocksTable = true,
                capture = { openingControls.find(gameId, matchId, openingGeneration, roundSerial) },
            ) { world, captured, _ ->
                captured?.let(openingControls::retire)
                tableContexts.resolve(world.server, gameId, "clearWallStructure")?.let { resolved -> tileWallPresenter.clear(gameId, matchId, resolved.location) }
            }
            else -> ownership.launch(gameId, matchId, openingGeneration, "publishWallStructure", blocksTable = true) { world, game ->
                val resolved = tableContexts.resolve(world.server, gameId, "publishWallStructure") ?: return@launch
                if (resolved.tableState.presentedMatchId != matchId) resolved.tableState.beginMatch(matchId)
                val result = tileWallPresenter.present(wallPresentation(gameId, matchId, resolved, game.tableState, content, animateOpening = false))
                if (result != MahjongTileWallPresentationResult.PRESENTED) {
                    logger.warn("Static tile wall presentation gameId={} failed: result={}", gameId, result)
                }
            }
        }
    }

    /**
     * 加入開局的牌牆項目，它在這個開局沒有座位項目時建立開局控制。
     *
     * - 加入時同一個開局已有牌牆項目就不加入。
     * - 開始時（第一個掛起點前）：這個開局沒有座位項目時把座位記為沒有；記錄落地時長；實體牌牆有擲骰時登記這個開局待生效的桌中央預約，
     *   待生效的預約不影響桌上物件。
     * - 等座位結果、holds，前後各確認一次仍是這個開局；不論座位結果，仍是這個開局就繼續。
     * - 一次性重設：換場時推進桌子的場次，再履行繼承的清理，見 [resetOpening]。
     * - 實體牌牆：呈現前讓預約生效（移除桌中央的物件）；呈現成功時記錄開門資料並把預約交給擲骰。
     * - 沒有實體牌牆：清除桌上的牌牆。
     * - 結算時牌牆結果尚未設定就記為失敗，釋放沒有交出的預約。
     * - 結算時還沒有做重設（例如在重設之前被取消，或解析不到桌子）就當場履行繼承的清理：只有牌牆項目會做重設，
     *   不等之後的開局。
     * - 在一批呈現（[PresentationBatch]）中被接受時，這一批結束還沒有擲骰或發牌項目被接受（例如之後的一步被拒或丟出例外），
     *   就排入一份工作關閉預約槽並釋放槽中的預約，不讓桌中央一直空著等下一次開局。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 開局所屬場次。
     * @param openingGeneration 開局世代。
     * @param roundSerial 開局的局。
     * @param content 實體牌牆的內容。沒有實體牌牆時為 null。
     */
    private fun publishOpeningWall(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, content: WallContent?) {
        val reservation = AtomicReference<RetirementObligation?>()
        var admitted: OpeningControl? = null
        val accepted = ownership.submitOpening(gameId, matchId, "publishWallStructure", blocksTable = true) {
            val control = installOpening(gameId, matchId, openingGeneration, roundSerial) ?: return@submitOpening null
            if (control.wallAdmitted) {
                logger.warn("Skipped a second opening wall of the same opening: gameId={} generation={}", gameId, openingGeneration)
                return@submitOpening null
            }
            admitted = control
            OpeningAdmission(
                body = { context, awaitHolds -> runOpeningWall(context, control, content, reservation, awaitHolds) },
                settlement = listOf(
                    PresentationSettlementAction("fail the wall outcome", worldAffine = false) {
                        control.wall.complete(WallOutcome.Failed(time = null))
                    },
                    PresentationSettlementAction("release the center reservation kept by the wall", worldAffine = true) {
                        reservation.getAndSet(null)?.let { kept -> openingControls.fulfil(control, kept) }
                    },
                    PresentationSettlementAction("settle the inherited cleanup the wall did not reset", worldAffine = true) {
                        openingControls.settleWithoutReset(control)
                    },
                ),
                publish = { openingControls.admit(control) { wallAdmitted = true } },
            )
        }
        val control = admitted
        if (accepted && control != null && content?.openingDiceCounts?.isNotEmpty() == true) {
            PresentationBatch.current()?.onSealed { releaseUnclaimedReservation(control) }
        }
    }

    /**
     * 一批開局項目結束時，牌牆之後沒有擲骰或發牌項目被接受，就排入一份工作關閉預約槽並釋放槽中的預約，見 [publishOpeningWall]。
     *
     * - 工作排在牌牆項目之後；牌牆還沒放入預約時關閉的槽讓牌牆在結算時自己釋放。
     * - 佇列不接受時由退休清理預約。
     *
     * @param control 牌牆項目的開局控制。
     */
    private fun releaseUnclaimedReservation(control: OpeningControl) {
        if (control.diceAdmitted || control.dealAdmitted) return
        ownership.launchForVenue(control.venueId, "releaseUnclaimedCenterReservation") { _ ->
            openingControls.closeUnclaimedReservation(control)?.let { kept -> openingControls.fulfil(control, kept) }
        }
    }

    /**
     * 開局牌牆項目的本體。等座位之前與 holds 之後各一個效果區段，條件是仍是這個開局；兩次等待之間只讀確認。
     *
     * @param context 項目的佇列環境。
     * @param control 開局控制。
     * @param content 實體牌牆的內容。沒有實體牌牆時為 null。
     * @param reservation 牌牆持有、尚未交給擲骰的桌中央預約。
     * @param awaitHolds 等待 holds。
     */
    private suspend fun runOpeningWall(
        context: PresentationEntryContext<MinecraftPresentationServerThread>,
        control: OpeningControl,
        content: WallContent?,
        reservation: AtomicReference<RetirementObligation?>,
        awaitHolds: suspend () -> Unit,
    ) {
        val server = context.world.server
        val started = ownedOpeningEffect(context, control) {
            if (!control.seatAdmitted) control.seat.complete(SeatOutcome.None)
            if (content != null) {
                control.wallDropTicks = MahjongTileTableLayout.wallDropAnimationTicks(content.stacksPerSide)
                if (content.openingDiceCounts.isNotEmpty()) {
                    val release = centerReservation(control, server)
                    if (openingControls.publishResource(control, release)) {
                        reservation.set(release)
                        tablePropPresenter.reserveCenterPending(centerReservationOf(control))
                    }
                }
            }
        }
        if (!started) return
        control.seat.await()
        if (ownedOpening(control) == null) return
        awaitHolds()
        ownedOpeningEffect(context, control) { game -> presentOpeningWall(server, control, game, content, reservation) }
    }

    /**
     * 開局牌牆在 holds 之後的寫入，見 [runOpeningWall]。在效果區段內呼叫。
     *
     * @param server 項目擷取的伺服器。
     * @param control 開局控制。
     * @param game 確認過的對局。
     * @param content 實體牌牆的內容。沒有實體牌牆時為 null。
     * @param reservation 牌牆持有、尚未交給擲骰的桌中央預約。
     */
    private fun presentOpeningWall(
        server: MinecraftServer,
        control: OpeningControl,
        game: Game,
        content: WallContent?,
        reservation: AtomicReference<RetirementObligation?>,
    ) {
        val gameId = control.venueId
        val resolved = tableContexts.resolve(server, gameId, "publishWallStructure") ?: return
        if (!resetOpening(control, resolved)) return
        if (content == null) {
            tileWallPresenter.clear(gameId, control.matchId, resolved.location)
            control.wall.complete(WallOutcome.NoWall(resolved.world.gameTime))
            return
        }
        if (reservation.get() != null) {
            // 生效會移除桌中央的物件，先記下這張桌子欠一次重擺。
            restoreDebts.owe(gameId, control.matchId)
            tablePropPresenter.activateCenter(centerReservationOf(control))
        }
        val wallStartGameTime = resolved.world.gameTime
        val presentation = wallPresentation(gameId, control.matchId, resolved, game.tableState, content, animateOpening = true)
        val result = tileWallPresenter.present(presentation)
        if (result != MahjongTileWallPresentationResult.PRESENTED) {
            control.wall.complete(WallOutcome.Failed(resolved.world.gameTime))
            error("Tile wall presentation failed: $result")
        }
        control.wallOpening = presentation
        control.wall.complete(WallOutcome.Started(wallStartGameTime))
        reservation.get()?.let { kept -> if (openingControls.fillReservation(control, kept)) reservation.set(null) }
    }

    /**
     * 開局的一次性重設，在牌牆呈現之前執行。
     *
     * - 桌子呈現的場次與開局不同時推進桌子的場次並重設時間軸；控制已不是目前的開局就不推進，牌牆放棄。
     * - 履行 [control] 全部的義務：從前一個控制繼承的骰子清除與預約釋放，各自只作用於所屬的場次。每項完成才移除，
     *   失敗的留給之後的控制重試。
     *
     * @param control 開局控制。
     * @param resolved 已解析的桌子與世界。
     * @return 可以繼續呈現時為 true。
     */
    private fun resetOpening(control: OpeningControl, resolved: ResolvedTableContext): Boolean {
        if (control.resetDone) return true
        if (resolved.tableState.presentedMatchId != control.matchId) {
            if (!openingControls.isCurrent(control)) return false
            resolved.tableState.beginMatch(control.matchId)
            logger.debug("Table presentation reset for a new match: gameId={} matchId={}", control.venueId, control.matchId)
        }
        openingControls.obligations(control).forEach { obligation -> openingControls.fulfil(control, obligation) }
        openingControls.markResetDone(control)
        return true
    }

    /**
     * 建立牌牆呈現。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 請求所屬的場次。
     * @param resolved 已解析的桌子與世界。
     * @param state 提供桌邊對應與牌位配置的桌況。
     * @param content 實體牌牆的內容。
     * @param animateOpening 是否播放開局的牌牆動畫。
     * @return 牌牆呈現。
     */
    private fun wallPresentation(
        gameId: Uuid,
        matchId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        content: WallContent,
        animateOpening: Boolean,
    ): MahjongTileWallPresentation = MahjongTileWallPresentation(
        tableId = gameId,
        matchId = matchId,
        tableLocation = resolved.location,
        tableFacing = resolved.facing,
        sideLayout = arranger.wallSideLayout(state, content.dealerSeatIndex),
        tileLayout = arranger.tileLayoutFor(state),
        assemblyStructure = content.structure.assemblyStructure,
        finalLayout = content.structure.layout,
        reservedWallTileIds = content.reservedWallTileIds,
        openingDiceCounts = content.openingDiceCounts,
        animateOpening = animateOpening,
        revealedTileIds = content.revealedTileIds,
    )

    /**
     * 實體牌牆的發布內容。
     *
     * @property structure 組裝與最終布局。
     * @property dealerSeatIndex 莊家座位。
     * @property reservedWallTileIds 規則保留區的牌。
     * @property openingDiceCounts 開局各次擲骰的骰子數。
     * @property revealedTileIds 保留區中公開的牌。
     */
    private class WallContent(
        val structure: OpeningWallStructure,
        val dealerSeatIndex: Int,
        val reservedWallTileIds: Set<Uuid>,
        val openingDiceCounts: List<Int>,
        val revealedTileIds: Set<Uuid>,
    ) {
        /** 每一邊的疊數。 */
        val stacksPerSide: Int = structure.assemblyStructure.values
            .filter { position -> position.side == 0 }
            .maxOfOrNull { position -> position.stack + 1 } ?: 0
    }

    /**
     * 依規則決定的階段，從 [startGameTime] 開始重排實體牌牆中的牌。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 請求所屬的場次。
     * @param resolved 已解析的桌子與世界。
     * @param state 重排後的桌況，提供牌牆的桌邊對應。
     * @param phases 依序完成的移動階段。
     * @param startGameTime 開始重排的遊戲時間。
     * @return 重排完成的遊戲時間。牌牆尺寸未知或排程失敗時為 null。
     */
    private fun presentWallTransition(
        gameId: Uuid,
        matchId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        phases: List<PhysicalWallLayoutTransitionPhase>,
        startGameTime: Long,
    ): Long? {
        val stacksPerSide = arranger.wallStacksPerSide(state)
        if (stacksPerSide == null) {
            logger.warn("Wall rearrangement gameId={} skipped: the rule has no wall layout", gameId)
            return null
        }
        val sideLayout = arranger.wallSideLayout(state, state.dealerIndex)
        val result = tileWallPresenter.presentTransition(
            presentation = MahjongTileWallTransitionPresentation(
                tableId = gameId,
                matchId = matchId,
                tableLocation = resolved.location,
                tableFacing = resolved.facing,
                sideLayout = sideLayout,
                tileLayout = arranger.tileLayoutFor(state),
                stacksPerSide = stacksPerSide,
                phases = phases,
                startGameTime = startGameTime,
            ),
        )
        if (result != MahjongTileWallTransitionResult.PRESENTED) {
            logger.warn("Wall rearrangement gameId={} failed: result={}", gameId, result)
            return null
        }
        val context = MahjongTileWallProjectionContext(
            controllerX = resolved.location.x,
            controllerY = resolved.location.y,
            controllerZ = resolved.location.z,
            tableFacing = resolved.facing,
            sideLayout = sideLayout,
            tileLayout = arranger.tileLayoutFor(state),
            stacksPerSide = stacksPerSide,
        )
        val plan = (TileWallTransitionMotionPlanner.plan(context, phases) as? TileWallTransitionMotionDecision.Completed)?.plan ?: return null
        return startGameTime + plan.durationTicks
    }

    /**
     * 依序呈現一次交易的步驟，排在這張桌子的呈現時間軸之後。開局發牌還在排定時，等它排完再開始。
     *
     * - 每一步與上一次呈現的擺放比較，規劃每張牌的動作並同時開始。
     * - 桌上物件在這一步開始時依這一步的桌況擺放。宣告音效與點數提示在這一步開始時播放。
     * - 局況與玩家資訊在這一步結束時更新。
     * - 下一步等這一步的動作都完成才開始。
     * - 一批步驟屬於同一局。開始時擷取第一步所在這一局的開局目前的發牌屏障（比它先加入的發牌），等發牌結算後才開始。
     *   等待後場地已換場或換成另一個開局世代時停止。
     * - 等待之後整批步驟在一個效果區段內呈現。
     */
    override fun publishTableSteps(gameId: Uuid, matchId: Uuid, openingGeneration: Long, steps: List<TableStep>) {
        if (steps.isEmpty()) return
        if (serverHolder.current() == null) {
            logger.debug("Skipped a table presentation for game {} because the server is not running (step: publishTableSteps)", gameId)
            return
        }
        val handOrderSource = handOrders.capture(tableStateDelivery.capture(gameId), matchId, openingGeneration)
        var dealBarrier: CompletableDeferred<Unit>? = null
        ownership.launchSuspending(
            venueId = gameId,
            matchId = matchId,
            openingGeneration = openingGeneration,
            operation = "publishTableSteps",
            blocksTable = true,
            onStart = { dealBarrier = openingControls.dealBarrier(gameId, matchId, openingGeneration, steps.first().tableState.roundSerial) },
            capture = { activeTablePresentations.admit(gameId, matchId) },
        ) { work, presentationKey ->
            dealBarrier?.join()
            val server = work.world.server
            work.effect {
                val resolved = tableContexts.resolve(server, gameId, "publishTableSteps") ?: return@effect
                var cursor = maxOf(
                    a = resolved.world.gameTime,
                    b = resolved.tableState.presentationBusyUntilGameTime,
                    c = resolved.tableState.continuingWinPresentationBusyUntilGameTime,
                )
                steps.forEach { step -> cursor = presentStep(server, gameId, matchId, openingGeneration, handOrderSource, resolved, step, cursor, presentationKey) }
                resolved.tableState.extendPresentationUntil(cursor)
            }
        }
    }

    /**
     * 呈現一步，從 [startGameTime] 開始。以下情況整步略過，不排牌也不更新呈現結果：
     *
     * - 場地目前的對局已不是這一場的這個開局世代。權威狀態可能在同一批步驟之間由其他執行緒提交，因此每一步各自確認。
     * - 這一步的（開局世代、局序）早於桌子上次呈現的紀錄，例如上一局的步驟在下一局發牌之後才執行。
     *
     * @param server 項目擷取的伺服器。
     * @param gameId 桌子識別碼。
     * @param matchId 步驟所屬場次。
     * @param openingGeneration 步驟所屬的開局世代。
     * @param handOrderSource 排定這些步驟時捕捉的身分，手牌排列以它寫入。沒有桌子來源時為 null，不寫入。
     * @param resolved 已解析的桌子與世界。
     * @param step 要呈現的步驟。
     * @param startGameTime 這一步開始的遊戲時間。
     * @param presentationKey 加入佇列時擷取的表演識別碼，動作音效以它生成。加入時場地已不是這一場時為 null。
     * @return 這一步結束的遊戲時間。略過時為 [startGameTime]。
     */
    private fun presentStep(
        server: MinecraftServer,
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        handOrderSource: HandOrderSource?,
        resolved: ResolvedTableContext,
        step: TableStep,
        startGameTime: Long,
        presentationKey: Uuid?,
    ): Long {
        val state = step.tableState
        if (!ownership.hosts(gameId, matchId, openingGeneration)) {
            logger.debug("Skipped a table step of a replaced match or opening: gameId={} roundSerial={}", gameId, state.roundSerial)
            return startGameTime
        }
        val presented = presentedTable(gameId, matchId)
        if (presented != null && presented.isLaterThan(openingGeneration, state.roundSerial)) {
            logger.debug("Skipped a table step older than the presented one: gameId={} roundSerial={}", gameId, state.roundSerial)
            return startGameTime
        }
        val previous = presented?.let { it.arrangement ?: arranger.arrange(resolved.location, resolved.facing, it.tableState, emptyList(), arranger.roundWallReach(it.tableState)) }
        val sortedPlayerIds = step.events.filterIsInstance<TableStepEvent.HandsSorted>().flatMapTo(mutableSetOf()) { it.playerIds }
        val arrangement = arranger.arrange(resolved.location, resolved.facing, state, UnsortedHandTiles.after(previous, state, sortedPlayerIds), arranger.roundWallReach(state))
        val rearrangements = step.events.filterIsInstance<TableStepEvent.WallRearranged>()
        val rearrangedTileIds = rearrangements.flatMapTo(mutableSetOf()) { event -> event.phases.flatMap { phase -> phase.moves.map { it.tileId } } }
        // 沒有實體牌牆時，只有桌上還沒有實體的牌落下出現；例如伺服器重開後已在桌上的牌直接擺回位置。
        val motions = TableStepMotionPlanner.plan(
            previous = previous,
            next = arrangement,
            excludedTileIds = rearrangedTileIds,
            dropsOnArrival = { tileId -> state.physicalWallLayout == null && resolved.findTile(tileId, matchId) == null },
        )
        val phaseStarts = TableStepMotionPlanner.phaseStartTicks(motions)
        val tileSteps = PlannedTileMotionSteps.forStep(motions, startGameTime)
        motions.forEach { motion ->
            val tile = resolved.findTile(motion.tileId, matchId) ?: (
                if (motion.kind == TileMotionKind.DROP) spawnTableTile(spawnGateway, resolved.world, gameId, matchId, motion.tileId, motion.to) else null
                ) ?: return@forEach
            tile.assignToTable(gameId, matchId, motion.tileId)
            TileAnimationSteps.schedule(tile, tileSteps.getValue(motion.tileId))
        }
        if (handOrderSource != null) {
            handOrders.write(
                source = handOrderSource,
                roundSerial = state.roundSerial,
                entriesByPlayer = state.players.associate { player ->
                    player.id to PrivateHandOrderSteps.of(
                        before = presented?.tableState?.players?.firstOrNull { it.id == player.id }
                            ?.let { PrivateHandOrderSteps.orderOf(it.id, it.hand, previous) },
                        after = PrivateHandOrderSteps.orderOf(player.id, player.hand, arrangement),
                        departAt = startGameTime + phaseStarts.getValue(TileMotionPhase.DEPART),
                        makeRoomAt = startGameTime + phaseStarts.getValue(TileMotionPhase.MAKE_ROOM),
                    )
                },
            )
        }
        var endGameTime = startGameTime + TableStepMotionPlanner.stepDurationTicks(motions)
        // 牌牆依規則重排與摸牌同一段開始，例如補牌後把牌補回王牌區。
        val arrivalStart = startGameTime + phaseStarts.getValue(TileMotionPhase.ARRIVE)
        rearrangements.forEach { event ->
            presentWallTransition(gameId, matchId, resolved, state, event.phases, arrivalStart)?.let { end -> endGameTime = maxOf(endGameTime, end) }
        }
        presentLandings(server, gameId, matchId, state, motions, startGameTime)
        step.events.forEach { event ->
            when (event) {
                is TableStepEvent.ActionDeclared -> spawnActionSound(gameId, resolved, state, event.actorId, event.action, startGameTime, presentationKey)
                is TableStepEvent.ActionScored -> showScoreChanges(gameId, matchId, resolved, state, event.scoring, startGameTime)
                is TableStepEvent.WallRearranged, is TableStepEvent.HandsSorted -> Unit
            }
        }
        presentedTables[gameId] = PresentedTable(matchId, openingGeneration, state, arrangement)
        presentAt(resolved.world, startGameTime, gameId, matchId, openingGeneration, "presentTableProps") { childServer, _ -> tableProps.present(childServer, gameId, matchId, state) }
        // 胡牌那一步的分數由胡牌演出與結算呈現；局況與玩家資訊等下一局開局時更新。
        if ((state.turnPhase as? TurnPhase.RoundOver)?.conclusion !is RoundConclusion.Win) {
            presentAt(resolved.world, endGameTime, gameId, matchId, openingGeneration, "presentRoundAndPlayerInfo") { childServer, game ->
                tableContexts.resolve(childServer, gameId, "publishTableSteps")?.let { current -> presentRoundAndPlayerInfo(gameId, game, current, state) }
            }
        }
        return endGameTime
    }

    /**
     * 落地時的牌面提示與角色反應：捨出的牌顯示捨牌提示並讓座位上的角色看向它，移入副露或移出區的牌比照決策卡片顯示整組。
     *
     * @param server 項目擷取的伺服器。
     * @param gameId 桌子識別碼。
     * @param matchId 這一步所屬的場次。
     * @param state 這一步的桌況。
     * @param motions 這一步的動作。
     * @param startGameTime 這一步開始的遊戲時間。
     */
    private fun presentLandings(
        server: MinecraftServer,
        gameId: Uuid,
        matchId: Uuid,
        state: TableState,
        motions: List<PlannedTileMotion>,
        startGameTime: Long,
    ) {
        val world = serverWorldOf(server, gameId) ?: return
        val landingTime = startGameTime + MahjongTileTableLayout.DISCARD_FLIGHT_DURATION_TICKS
        val flights = motions.filter { it.kind == TileMotionKind.FLIGHT }
        flights.filter { it.toRow.region == TileRegion.DISCARD }.forEach { motion ->
            val tile = ManagedTileEntityIds.find(world, matchId, motion.tileId) ?: return@forEach
            tile.showActionPopup(TileActionPopupKind.DISCARD, landingTime, landingTime + TileAnimationSteps.ACTION_POPUP_DURATION_TICKS)
            val seatIndex = state.players.indexOfFirst { it.id == motion.toRow.ownerId }
            if (seatIndex >= 0) {
                characters.onDiscard(tableId = gameId, matchId = matchId, seatIndex = seatIndex, tileId = motion.tileId, target = Vec3(motion.to.x, motion.to.y, motion.to.z))
            }
        }
        flights.filter { it.toRow.region == TileRegion.MELD || it.toRow.region == TileRegion.SET_ASIDE }
            .groupBy { it.toRow }
            .forEach { (row, landed) ->
                val owner = state.players.firstOrNull { it.id == row.ownerId } ?: return@forEach
                val landedIds = landed.mapTo(mutableSetOf()) { it.tileId }
                val popupTiles = when (row.region) {
                    TileRegion.MELD -> {
                        val meld = owner.hand.melds.firstOrNull { meld -> meld.tiles.any { it.id in landedIds } } ?: return@forEach
                        // 比照決策卡片：依牌序排成一列，只有吃標出鳴取的那張。
                        val markedTileId = meld.sourceTile?.id?.takeIf { meld.type == MeldType.Chi }
                        meld.tiles.map { MeldActionPopupTile(tileId = it.id, claimed = it.id == markedTileId) }
                    }
                    else -> landed.map { MeldActionPopupTile(tileId = it.tileId, claimed = false) }
                }
                val anchor = ManagedTileEntityIds.find(world, matchId, landed.first().tileId) ?: return@forEach
                anchor.showMeldActionPopup(popupTiles, landingTime, landingTime + TileAnimationSteps.ACTION_POPUP_DURATION_TICKS)
            }
    }

    /**
     * 在效果區段內執行重擺佇列取出的請求，取樣當下才決定是哪一場，見 [TablePropRestoration.repaintRequested]。
     *
     * @param request 合併後的請求。
     */
    fun refreshTableProps(request: TablePropRefreshRequest) {
        if (serverHolder.current() == null) return
        ownership.launchForVenue(request.tableId, "refreshTableProps") { context ->
            context.effect { tableProps.repaintRequested(context.world.server, request) }
        }
    }

    /**
     * 加入一個在 [gameTime] 執行 [block] 的工作。時間已到時不等待。開始時確認場地仍是 [matchId] 這一場的 [openingGeneration] 這個開局，
     * 不符就略過；[block] 在效果區段內執行，區段的條件再確認一次。
     *
     * @param world 計時使用的世界。
     * @param gameTime 執行的遊戲時間。
     * @param gameId 桌子識別碼。
     * @param matchId 工作所屬場次。
     * @param openingGeneration 工作所屬的開局世代。
     * @param operation 診斷記錄使用的名稱。
     * @param block 不掛起的工作，收到這個工作擷取的伺服器與確認過的對局。
     */
    private fun presentAt(
        world: ServerLevel,
        gameTime: Long,
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        operation: String,
        block: (MinecraftServer, Game) -> Unit,
    ) {
        ownership.launchSuspending(gameId, matchId, openingGeneration, operation, blocksTable = false) { work ->
            if (gameTime > world.gameTime) worldTickWaiter.await(world, gameTime)
            work.effect { game -> block(work.world.server, game) }
        }
    }

    /**
     * 桌子目前所在的世界。桌子位置未知時為 null。
     *
     * @param server 擷取的伺服器。
     * @param gameId 桌子識別碼。
     * @return 桌子所在的伺服器世界。
     */
    private fun serverWorldOf(server: MinecraftServer, gameId: Uuid): ServerLevel? = tableLocationRegistry.get(gameId)?.location?.let { tableContexts.resolveWorld(server, it) }

    /**
     * 委派給 [tileSelectionConfirmPresenter]，採「建 Presentation、丟給專屬 presenter」的分工——桌子被移除時的清除走 [TableLifecycleService.onBlockReplaced] 直接呼叫
     * 同一個 presenter 的 `clear()`，不經過這裡。
     */
    override fun publishTileSelectionStarted(gameId: Uuid, playerId: Uuid, decision: PlayerDecisionIdentity, decisionKey: String) {
        if (serverHolder.current() == null) {
            logger.debug("Skipped a table presentation for game {} because the server is not running (step: publishTileSelectionStarted)", gameId)
            return
        }
        val matchId = decision.matchId
        ownership.launch(gameId, matchId, "publishTileSelectionStarted", blocksTable = false) { world, game ->
            // 收到開始之後決策已改變（例如逾時代打），不替舊決策裝上面板。
            if (game.playerDecisionIdentity(playerId, actionContextResolver) != decision) return@launch
            val resolved = tableContexts.resolve(world.server, gameId, "publishTileSelectionStarted") ?: return@launch
            val tableState = game.tableState
            val seatIndex = tableState.players.indexOfFirst { it.id == playerId }
            if (seatIndex < 0) return@launch

            tileSelectionConfirmPresenter.present(
                presentation = MahjongTileSelectionConfirmPresentation(
                    tableId = gameId,
                    matchId = matchId,
                    tableLocation = resolved.location,
                    tableFacing = resolved.facing,
                    seatLayout = MahjongTableSeatLayout.forPlayerCount(tableState.players.size),
                    seatIndex = seatIndex,
                    holderId = playerId,
                    decisionKey = decisionKey,
                ),
            )
        }
    }

    /**
     * 只清 [decisionKey] 這個決策的面板，不看對局現在在等哪個決策：提交被採用後決策已前進，仍要清掉自己的面板。
     * 找不到面板時視為 no-op，不記警告——面板沒有裝上（例如決策在開始生效前已改變）是正常情境。
     */
    override fun publishTileSelectionEnded(gameId: Uuid, playerId: Uuid, decision: PlayerDecisionIdentity, decisionKey: String) {
        if (serverHolder.current() == null) return
        val matchId = decision.matchId
        ownership.launch(gameId, matchId, "publishTileSelectionEnded", blocksTable = false) { world, _ ->
            val resolved = tableContexts.resolve(world.server, gameId, "publishTileSelectionEnded") ?: return@launch
            tileSelectionConfirmPresenter.clearForPlayer(gameId, matchId, resolved.location, playerId, decisionKey)
        }
    }

    /**
     * 交付局況與玩家資訊。開局擲骰揭示完成後也會使用這個共用路徑。
     *
     * @param gameId 桌子識別碼。
     * @param game 確認過屬於這一場的對局，提供 AI 名單與玩家名稱。
     * @param resolved 已解析的桌子與世界。
     * @param tableState 要顯示的局況。
     */
    private fun presentRoundAndPlayerInfo(gameId: Uuid, game: Game, resolved: ResolvedTableContext, tableState: TableState) {
        val ruleModuleId = moduleRegistry.getModule(tableState.config).id
        val lines = roundInfoLineDisplayRegistry.buildLines(ruleModuleId, tableState)
        roundInfoPresenter.present(
            presentation = MahjongRoundInfoPresentation(
                tableId = gameId,
                matchId = game.matchId,
                tableLocation = resolved.location,
                tableFacing = resolved.facing,
                lines = lines,
            ),
        )
        val module = moduleRegistry.getModule(game.tableState.config)
        val playerInfo = MahjongPlayerInfoPresentationFactory.create(game.tableState, game.matchId, module, game.aiPlayerIds) { player ->
            if (game.isAi(player.id)) aiDisplayNames.resolve(game, player.id) else playerIdentities.resolveKnownName(player.id)
        }
        playerInfoPresenter.present(playerInfo, resolved.location, resolved.facing)
    }

    /**
     * 加入開局的發牌項目：排定初次發牌，將牌牆落地與擲骰的等待時間寫入每張牌的動畫佇列，並把桌子的呈現時間軸延到翻牌結束。
     * 依發牌完成時間銜接牌牆開門。桌上物件依 [tableState] 擺放，局況與玩家資訊在擲骰結束時更新。
     * 之後同一場的步驟從 [tableState] 接續比較。
     *
     * - 加入時同一個開局必須已有牌牆項目；否則不加入。
     * - 項目被認領時成為這個開局的發牌屏障：之後開始的桌況步驟等它結算。
     * - 手牌排列使用的桌子來源在加入時捕捉。
     * - 等 holds 與牌牆結果，再確認仍是這個開局。發牌方式依實際的牌牆結果，見 [runInitialDeal]。
     * - 結算時完成發牌屏障；這個開局沒有擲骰項目時關閉桌中央預約槽並釋放其中的預約。
     */
    override fun publishInitialDeal(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        tableState: TableState,
        handTileIdsBySeatIndex: Map<Int, List<Uuid>>,
        dealBatchSizes: List<Int>,
        openingDiceCounts: List<Int>,
    ) {
        if (serverHolder.current() == null) {
            logger.debug("Skipped a table presentation for game {} because the server is not running (step: publishInitialDeal)", gameId)
            return
        }
        val handOrderSource = handOrders.capture(tableStateDelivery.capture(gameId), matchId, openingGeneration)
        val deal = InitialDeal(
            tableState = tableState,
            handTileIdsBySeatIndex = handTileIdsBySeatIndex,
            dealBatchSizes = dealBatchSizes,
            openingDiceCounts = openingDiceCounts,
            handOrderSource = handOrderSource,
        )
        val completion = CompletableDeferred<Unit>()
        ownership.submitOpening(gameId, matchId, "publishInitialDeal", blocksTable = true) {
            val control = openingControls.find(gameId, matchId, openingGeneration, tableState.roundSerial)?.takeIf { it.wallAdmitted }
            if (control == null) {
                logger.warn("Skipped an initial deal without a wall of the same opening: gameId={} generation={}", gameId, openingGeneration)
                return@submitOpening null
            }
            OpeningAdmission(
                body = { context, awaitHolds ->
                    try {
                        runInitialDeal(context, control, deal, awaitHolds)
                    } finally {
                        completion.complete(Unit)
                    }
                },
                settlement = listOf(
                    PresentationSettlementAction("complete the deal barrier", worldAffine = false) { completion.complete(Unit) },
                    PresentationSettlementAction("release the center reservation without dice", worldAffine = true) {
                        if (!control.diceAdmitted) openingControls.closeReservation(control)?.let { reservation -> openingControls.fulfil(control, reservation) }
                    },
                ),
                publish = { openingControls.admit(control) { dealAdmitted = true } },
                onClaim = { openingControls.publishDealBarrier(control, completion) },
            )
        }
    }

    /**
     * 發牌項目的本體。這次發牌的（開局世代、局序）早於桌子上次呈現的紀錄時不發牌，例如上一局的發牌在下一局的步驟之後才執行。
     *
     * - 實體牌牆：從牌牆發牌，翻牌後銜接開門。
     * - 沒有實體牌牆或牌牆失敗：牌直接進手牌，牌牆的認領、讓位、排位都以沒有實體牌牆計算。桌上不屬於這次發牌的舊牌由發牌呈現移除，
     *   這次發牌的牌已存在就沿用，缺的在手牌位置生成。
     * - 發牌開始時間是錨點 + 落地時長 + 擲骰時長：
     *   - 錨點：牌牆開始、清牆完成或失敗的時間；失敗沒有時間時取現在。
     *   - 落地時長只在實體牌牆時計入。
     *   - 擲骰時長在沒有擲骰、沒有擲骰項目、擲骰此刻已失敗或牌牆失敗時為 0，其他計入完整時長；之後擲骰才失敗時不改變時間軸。
     * - 等 holds 與牌牆結果之後的寫入在一個效果區段內，條件是仍是這個開局。
     *
     * @param context 項目的佇列環境。
     * @param control 開局控制。
     * @param deal 發牌內容。
     * @param awaitHolds 等待 holds。
     */
    private suspend fun runInitialDeal(
        context: PresentationEntryContext<MinecraftPresentationServerThread>,
        control: OpeningControl,
        deal: InitialDeal,
        awaitHolds: suspend () -> Unit,
    ) {
        awaitHolds()
        val wall = control.wall.await()
        val server = context.world.server
        ownedOpeningEffect(context, control) { presentInitialDeal(server, control, deal, wall) }
    }

    /**
     * 初次發牌在 holds 與牌牆結果之後的寫入，見 [runInitialDeal]。在效果區段內呼叫。
     *
     * @param server 項目擷取的伺服器。
     * @param control 開局控制。
     * @param deal 發牌內容。
     * @param wall 牌牆結果。
     */
    private fun presentInitialDeal(server: MinecraftServer, control: OpeningControl, deal: InitialDeal, wall: WallOutcome) {
        val gameId = control.venueId
        val matchId = control.matchId
        val openingGeneration = control.openingGeneration
        val tableState = deal.tableState
        if (presentedTable(gameId, matchId)?.isLaterThan(openingGeneration, tableState.roundSerial) == true) {
            logger.debug("Skipped an initial deal older than the presented table: gameId={} roundSerial={}", gameId, tableState.roundSerial)
            return
        }
        presentedTables[gameId] = PresentedTable(matchId, openingGeneration, tableState, arrangement = null)
        val resolved = tableContexts.resolve(server, gameId, "publishInitialDeal") ?: return
        val physical = wall is WallOutcome.Started
        val anchor = when (wall) {
            is WallOutcome.Started -> wall.time
            is WallOutcome.NoWall -> wall.time
            is WallOutcome.Failed -> wall.time ?: resolved.world.gameTime
        }
        val landingTicks = if (physical) control.wallDropTicks else 0
        val diceCounted = deal.openingDiceCounts.isNotEmpty() && control.diceAdmitted && control.dice.get() != DiceOutcome.Failed && wall !is WallOutcome.Failed
        val openingEndGameTime = anchor + MahjongDiceRollTimeline.totalTicks(if (diceCounted) deal.openingDiceCounts else emptyList(), landingTicks)
        val opening = if (physical) control.wallOpening else null
        // 沒有實體牌牆時，牌位都以沒有牌牆計算，不用權威布局。
        val geometryState = if (physical) tableState else tableState.copy(physicalWallLayout = null)
        // 發牌途中牌牆還是發牌前的樣子，手牌讓開發牌前的完整牌牆；發完牌後空出的位置等之後的排位再讓回來。
        val dealWallReach = if (!physical) {
            emptySet()
        } else {
            buildSet {
                addAll(arranger.roundWallReach(tableState))
                opening?.assemblyStructure?.values?.mapTo(this) { position -> TileWallPlacement(position) }
                addAll(opening?.finalLayout?.placements?.values.orEmpty())
            }
        }
        val dealWallClearance = arranger.wallClearance(geometryState, dealWallReach)
        val seatLayout = MahjongTableSeatLayout.forPlayerCount(tableState.players.size)
        val presentation = MahjongInitialDealPresentation(
            tableId = gameId,
            matchId = control.matchId,
            tableLocation = resolved.location,
            tableFacing = resolved.facing,
            seatLayout = seatLayout,
            handTileIdsBySeatIndex = deal.handTileIdsBySeatIndex,
            postFlipHandTileIdsBySeatIndex = tableState.players.withIndex().associate { (seatIndex, player) ->
                seatIndex to player.hand.tiles.map { it.id }
            },
            dealerSeatIndex = tableState.dealerIndex,
            handShiftBySeatIndex = arranger.describerFor(tableState).cornerWidthsBySeat(tableState).let { cornerWidths ->
                deal.handTileIdsBySeatIndex.mapValues { (seatIndex, tileIds) ->
                    MahjongPlayerAreaLayout.handShift(
                        tileLayout = arranger.tileLayoutFor(tableState),
                        wallClearance = dealWallClearance?.forSeat(seatLayout, seatIndex),
                        cornerWidth = cornerWidths[seatIndex] ?: 0.0,
                        melds = emptyList(),
                        setAsideTileCount = 0,
                        standingTileCount = tileIds.size,
                        playerCount = tableState.players.size,
                    )
                }
            },
            tilePoseStates = arranger.tilePoseStates(tableState, moduleRegistry.getModule(tableState.config)),
            dealBatchSizes = deal.dealBatchSizes,
            hasPhysicalWall = physical,
            extraLeadDelayTicks = (openingEndGameTime - resolved.world.gameTime).coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        )
        val result = playerAreaPresenter.presentInitialDeal(presentation)
        // 之後的步驟從手牌實際擺放的位置接續比較，整排手牌才會一起滑到依這一局牌牆範圍排出的位置。
        val dealArrangement = arranger.arrange(resolved.location, resolved.facing, geometryState, emptyList(), dealWallReach)
        presentedTables.update(gameId) { presented ->
            if (presented.matchId == matchId && presented.openingGeneration == openingGeneration && presented.tableState === tableState && presented.arrangement == null) {
                presented.copy(arrangement = dealArrangement)
            } else {
                presented
            }
        }
        val totalTurnCount = deal.dealBatchSizes.size * tableState.players.size
        deal.handOrderSource?.let { source ->
            val flipAt = resolved.world.gameTime + presentation.extraLeadDelayTicks + MahjongTileTableLayout.dealFlipStartDelayTicks(totalTurnCount)
            // 發牌開始時沒有本人排列，由共享呈現發牌；翻牌開始時換成發完的排列。
            handOrders.write(
                source = source,
                roundSerial = tableState.roundSerial,
                entriesByPlayer = tableState.players.associate { player ->
                    player.id to listOf(
                        PrivateHandOrderEntry(effectiveAt = resolved.world.gameTime, order = PrivateHandOrder(standing = emptyList(), drawnId = null, unsortedIds = emptyList())),
                        PrivateHandOrderEntry(effectiveAt = flipAt, order = PrivateHandOrderSteps.orderOf(player.id, player.hand, arrangement = null)),
                    )
                },
            )
        }
        val handFlipEndGameTime = resolved.world.gameTime + presentation.extraLeadDelayTicks +
            MahjongTileTableLayout.dealAnimationTicks(totalTurnCount)
        if (opening != null && result != MahjongPlayerAreaPresentationResult.TABLE_NOT_FOUND) {
            val openingResult = tileWallPresenter.presentOpening(
                presentation = MahjongTileWallOpeningPresentation(opening, handFlipEndGameTime),
            )
            if (openingResult != MahjongTileWallPresentationResult.PRESENTED) {
                logger.warn("Initial wall opening gameId={} failed: result={}", gameId, openingResult)
            }
        }
        if (result != MahjongPlayerAreaPresentationResult.TABLE_NOT_FOUND) {
            presentCenterRowArrival(gameId, control.matchId, resolved, dealArrangement, handFlipEndGameTime)
        }
        resolved.tableState.extendPresentationUntil(handFlipEndGameTime)
        tableProps.present(server, gameId, control.matchId, tableState)
        tableOverlayCoordinator.showNow(
            world = resolved.world,
            tableId = gameId,
            matchId = control.matchId,
            controllerPos = BlockPos(resolved.location.x, resolved.location.y, resolved.location.z),
        )
        // 發牌清掉重擺整桌：從這裡到局況擺完都沒有新的中斷時，先前中斷的呈現已不影響桌面。
        val incompleteMark = ownership.outstanding.incompleteMark(gameId)
        presentAt(resolved.world, openingEndGameTime, gameId, matchId, openingGeneration, "publishInitialDeal") { childServer, game ->
            if (!openingControls.isCurrent(control)) return@presentAt
            val current = tableContexts.resolve(childServer, gameId, "publishInitialDeal") ?: return@presentAt
            presentRoundAndPlayerInfo(gameId, game, current, tableState)
            ownership.outstanding.repairedSince(gameId, incompleteMark)
        }
    }

    /**
     * 一次初次發牌的發布內容。
     *
     * @property tableState 發牌完成後的桌況。
     * @property handTileIdsBySeatIndex 各座位依發牌順序的手牌。
     * @property dealBatchSizes 每輪發牌的張數。
     * @property openingDiceCounts 開局各次擲骰的骰子數。
     * @property handOrderSource 加入時捕捉的身分，手牌排列以它寫入。加入時沒有有效桌子來源為 null。
     */
    private class InitialDeal(
        val tableState: TableState,
        val handTileIdsBySeatIndex: Map<Int, List<Uuid>>,
        val dealBatchSizes: List<Int>,
        val openingDiceCounts: List<Int>,
        val handOrderSource: HandOrderSource?,
    )

    /**
     * 清除整桌所有玩家的手牌、摸牌位、副露、規則桌面物件、局況與玩家資訊呈現，場地已不是 [matchId] 這一場的 [openingGeneration]
     * 這個開局時略過。以 `managedTableId` 範圍搜尋清除，不需要逐座位資料。
     */
    override fun clearPlayerTiles(gameId: Uuid, matchId: Uuid, openingGeneration: Long) {
        if (serverHolder.current() == null) {
            logger.debug("Skipped a table presentation for game {} because the server is not running (step: clearPlayerTiles)", gameId)
            return
        }
        ownership.launch(gameId, matchId, openingGeneration, "clearPlayerTiles", blocksTable = false) { _, _ ->
            val location = tableLocationRegistry.get(gameId)?.location
            if (location == null) {
                logger.warn("Skipped clearing player tiles for game {} because the table location is not recorded", gameId)
                return@launch
            }
            playerAreaPresenter.clear(gameId, matchId, location)
            presentedTables.remove(gameId)
            tablePropPresenter.clear(gameId, matchId, location)
            roundInfoPresenter.clear(gameId, matchId, location)
            playerInfoPresenter.clear(gameId, matchId, location)
        }
    }

    /**
     * 見 [TableSnapshotPresenter.present]。
     *
     * - 牌的擺放與 [publishTableSteps] 使用同一份計算，寫入桌子最後一次呈現的結果與手牌排列，之後的步驟以它為基準。
     * - 每張牌在目前位置生成後直接顯示，不落下、不翻動。
     * - 桌子的呈現時間軸不延長。
     */
    override fun present(server: MinecraftServer, game: Game): Boolean {
        val gameId = game.id
        val matchId = game.matchId
        val state = game.tableState
        val resolved = tableContexts.resolve(server, gameId, "presentSnapshot") ?: return false
        if (resolved.tableState.presentedMatchId != matchId) resolved.tableState.beginMatch(matchId)
        tileWallPresenter.clear(gameId, matchId, resolved.location)
        playerAreaPresenter.clear(gameId, matchId, resolved.location)
        presentedTables.remove(gameId)
        val arrangement = arranger.arrange(resolved.location, resolved.facing, state, emptyList(), arranger.roundWallReach(state))
        val spawned = mutableListOf<MahjongTileEntity>()
        arrangement.values.forEach { arranged ->
            val tile = spawnTableTile(spawnGateway, resolved.world, gameId, matchId, arranged.tileId, arranged.placement)
            if (tile == null) {
                logger.warn("Snapshot presentation gameId={} failed to spawn tile {}", gameId, arranged.tileId)
                spawned.forEach(MahjongTileEntity::discard)
                return false
            }
            spawned += tile
            tile.assignToTable(gameId, matchId, arranged.tileId)
            val placement = arranged.placement
            TileAnimationSteps.schedule(
                tile = tile,
                steps = listOf(
                    AnimationStep.Teleport(placement.x, placement.y, placement.z, placement.yaw),
                    AnimationStep.Custom(arranged.pose),
                    AnimationStep.SetInvisible(false),
                ),
            )
        }
        presentedTables[gameId] = PresentedTable(matchId, game.openingGeneration, state, arrangement)
        writeHandOrderBaseline(game, resolved, arrangement)
        tableProps.present(server, gameId, matchId, state)
        presentRoundAndPlayerInfo(gameId, game, resolved, state)
        return true
    }

    /**
     * 見 [TableSnapshotAdopter.adopt]。
     *
     * - 呈現紀錄與手牌排列的基準同 [present]，擺放用存檔時記下的那一份。
     * - 局況、玩家資訊與桌上物件的實體保留原狀，包括它們的隱藏期限；桌上物件由重建完成後的重新整理接手。
     * - 呈現時間軸保留控制方塊存檔中的期限，讓接著播的演出照原本的時間讓桌子忙碌。
     */
    override fun adopt(server: MinecraftServer, game: Game, arrangement: Map<Uuid, ArrangedTile>): Boolean {
        val resolved = tableContexts.resolve(server, game.id, "adoptSnapshot") ?: return false
        presentedTables[game.id] = PresentedTable(game.matchId, game.openingGeneration, game.tableState, arrangement)
        writeHandOrderBaseline(game, resolved, arrangement)
        return true
    }

    /**
     * 以 [arrangement] 寫入每位玩家立即生效的私人手牌排列，之後的步驟以它為基準。
     *
     * @param game 桌上呈現的對局。
     * @param resolved 桌子目前的位置與世界。
     * @param arrangement 桌上的擺放。
     */
    private fun writeHandOrderBaseline(game: Game, resolved: ResolvedTableContext, arrangement: Map<Uuid, ArrangedTile>) {
        val state = game.tableState
        val source = handOrders.capture(tableStateDelivery.capture(game.id), game.matchId, game.openingGeneration) ?: return
        val now = resolved.world.gameTime
        handOrders.write(
            source = source,
            roundSerial = state.roundSerial,
            entriesByPlayer = state.players.associate { player ->
                player.id to PrivateHandOrderSteps.of(
                    before = null,
                    after = PrivateHandOrderSteps.orderOf(player.id, player.hand, arrangement),
                    departAt = now,
                    makeRoomAt = now,
                )
            },
        )
    }

    /**
     * 對局移除後清除 [matchId] 這一場留下的資源，見 [GamePresentationPublisher.clearRemovedMatch]。
     *
     * - 一個不限定場次的佇列項目，在效果區段內執行 [RemovedMatchCleanup.clear]。
     * - 佇列拒收（例如停機）時不執行；記憶體狀態由 session 清理或之後的開局處理，實體依擁有者自行退休。
     */
    override fun clearRemovedMatch(venueId: Uuid, matchId: Uuid) {
        if (serverHolder.current() == null) {
            logger.debug("Skipped clearing removed match {} of venue {} because the server is not running", matchId, venueId)
            return
        }
        ownership.launchForVenue(venueId = venueId, operation = "clearRemovedMatch") { context ->
            context.effect { removedMatchCleanup.clear(venueId, matchId) }
        }
    }

    /** 開局座位傳送：開局的第一個項目，見 [publishSeats]。 */
    override fun publishGameStarted(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, seatedPlayerIds: List<Uuid>) {
        publishSeats(gameId, matchId, openingGeneration, roundSerial, seatedPlayerIds, "publishGameStarted")
    }

    /** 局間換位：同樣是開局的第一個項目，見 [publishSeats]。 */
    override fun publishSeatOrderChanged(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, seatedPlayerIds: List<Uuid>) {
        publishSeats(gameId, matchId, openingGeneration, roundSerial, seatedPlayerIds, "publishSeatOrderChanged")
    }

    /**
     * 加入開局的座位項目，並建立這個開局的控制。座位項目必須在同一個開局的牌牆之前加入，且只能一次；否則不加入。
     *
     * - 等 holds 後在效果區段內確認仍是這個開局，再傳送玩家並收斂世界角色。
     * - 座位結果：完成為成功，區段沒有執行（已不是這個開局或佇列已不允許寫入）為略過，例外為失敗，沒有執行完為取消。
     *   牌牆不論結果照常繼續。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 開局所屬場次。
     * @param openingGeneration 開局世代。
     * @param roundSerial 開局的局。
     * @param seatedPlayerIds 依座位順序的玩家。
     * @param operation 診斷記錄使用的名稱。
     */
    private fun publishSeats(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, seatedPlayerIds: List<Uuid>, operation: String) {
        if (serverHolder.current() == null) return
        ownership.submitOpening(gameId, matchId, operation, blocksTable = false) {
            val control = installOpening(gameId, matchId, openingGeneration, roundSerial) ?: return@submitOpening null
            if (control.seatAdmitted || control.wallAdmitted) {
                logger.warn("Skipped seats published after the wall or twice: gameId={} generation={}", gameId, openingGeneration)
                return@submitOpening null
            }
            OpeningAdmission(
                body = { context, awaitHolds ->
                    var outcome = SeatOutcome.Cancelled
                    try {
                        awaitHolds()
                        val presented = ownedOpeningEffect(context, control) {
                            seatingPresenter.present(gameId, seatedPlayerIds)
                            characters.reconcile(gameId)
                        }
                        outcome = if (presented) SeatOutcome.Succeeded else SeatOutcome.Skipped
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (cause: Exception) {
                        outcome = SeatOutcome.Failed
                        logger.warn("Seat presentation failed: gameId={} operation={}", gameId, operation, cause)
                    } finally {
                        control.seat.complete(outcome)
                    }
                },
                settlement = listOf(PresentationSettlementAction("cancel the seat outcome", worldAffine = false) { control.seat.complete(SeatOutcome.Cancelled) }),
                publish = { openingControls.admit(control) { seatAdmitted = true } },
            )
        }
    }

    /**
     * 1. 讀取贏家目前的權威手牌（唯讀，不寫回 `TableState`），以 `Hand.organize` 算出理牌後的目標順序。
     *    不論贏家是否啟用自動整理手牌都會理牌。
     * 2. 委託 [MahjongPlayerAreaPresenter.presentWinCelebration] 排定重排、（自摸牌單獨倒下、）等待、立牌一起倒下。
     * 3. 把立牌全部倒下完成的絕對 game time 交給 [effectScheduler]，接續排定降臨特效。
     *
     * - 特效打在 [WinCelebrationRequest.winningTileId] 目前所在座標。自摸時它放在手牌右邊的摸牌位，不併入整理後的手牌。
     *   榮和／搶槓時它仍在放銃者的牌河或副露區。不攤牌時它留在原處。
     * - 同一請求包含所有贏家，逐位排定理牌與倒牌，再以最晚的倒牌完成時間排定一次共用特效。
     * - 一炮多響的贏家共用 [WinCelebrationRequest.winningTileId] 指定的和牌張。
     * - 演出結束或中途丟錯時，整桌時間軸延展到已經安裝的部分中最晚的結束時間。
     */
    override fun publishWinCelebration(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, request: WinCelebrationRequest) {
        publish(gameId, matchId, openingGeneration, roundSerial, "publishWinCelebration") { resolved, state, startAt, presentationKey ->
            val progress = WinPresentationProgress()
            try {
                runCelebration(gameId, matchId, resolved, state, request, startAt, presentationKey, progress)
            } finally {
                progress.latestEndGameTime?.let { resolved.tableState.extendPresentationUntil(progress.cleanupStartGameTime(startAt)) }
            }
        }
    }

    /** 通知平台顯示逐位贏家詳情與共用分數排行。面板生成後丟錯時，整桌時間軸仍延展到面板結束。 */
    override fun publishWinSettlement(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, request: WinSettlementPresentationRequest) {
        val identity = resultPublication.capture(gameId, matchId, openingGeneration, roundSerial)
        publish(
            gameId = gameId,
            matchId = matchId,
            openingGeneration = openingGeneration,
            roundSerial = roundSerial,
            operation = "publishWinSettlement",
            onOwned = { ticket, game -> resultPublication.revealWin(identity, ticket, game, request, roundContinues = false) },
        ) { resolved, state, startAt, presentationKey ->
            val progress = WinPresentationProgress()
            try {
                runSettlement(gameId, matchId, resolved, state, request, startAt, presentationKey, progress)
            } finally {
                progress.latestEndGameTime?.let { resolved.tableState.extendPresentationUntil(progress.cleanupStartGameTime(startAt)) }
            }
        }
    }

    /**
     * 一次排定慶祝演出與結算面板，第一段的結束時間直接當成第二段的起點。
     *
     * - 局結算揭曉用原始請求的結算部分。展示調整（[winCelebrationAdjusters]）在消費時、確認表演仍有效且找到桌子之後才套用，
     *   丟錯時改用原始請求；之後的阻擋判定、兩條時間軸的切分與收尾都依據調整後的同一份請求。
     * - 排入時一律讓整桌忙碌，到項目結算為止；結算時下列時間軸都已延展完成（見 [WinPresentationRequest] KDoc）：
     *   - `roundContinues == false`：整桌時間軸延展到演出結束。
     *   - `roundContinues == true`：只有選出的展示定義要求等待（[WinCelebrationShowcaseDefinition.pausesContinuingRound]）
     *     且展示已生成時，整桌時間軸延展到展示結束。其餘（含結算面板與手牌收尾）只延展中途胡牌時間軸，不阻塞其他人。
     * - 演出結束或中途丟錯時都依已安裝的部分收尾，見 [finishWinPresentation]。
     */
    override fun publishWinPresentation(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, request: WinPresentationRequest) {
        val identity = resultPublication.capture(gameId, matchId, openingGeneration, roundSerial)
        publish(
            gameId = gameId,
            matchId = matchId,
            openingGeneration = openingGeneration,
            roundSerial = roundSerial,
            operation = "publishWinPresentation",
            onOwned = { ticket, game -> resultPublication.revealWin(identity, ticket, game, request.settlement, request.roundContinues) },
        ) { resolved, state, startAt, presentationKey ->
            val progress = WinPresentationProgress()
            // 調整器在收尾範圍內呼叫：它同步丟出取消例外時，仍以原始請求收尾再往外丟。
            var effectiveRequest = request
            var pausesContinuingRound = false
            var completedNormally = false
            try {
                effectiveRequest = adjustedWinPresentation(gameId, request)
                pausesContinuingRound = showcaseScheduler.pausesContinuingRound(effectiveRequest.celebration)
                val celebration = runCelebration(gameId, matchId, resolved, state, effectiveRequest.celebration, startAt, presentationKey, progress)
                runSettlement(gameId, matchId, resolved, state, effectiveRequest.settlement, celebration?.endGameTime ?: startAt, presentationKey, progress)
                completedNormally = true
            } finally {
                try {
                    finishWinPresentation(gameId, matchId, resolved, state, effectiveRequest, pausesContinuingRound, progress, startAt)
                } finally {
                    if (winPresentationProbes.isActive) {
                        winPresentationProbes.winPresentationSettled(gameId, progress.settlement(effectiveRequest.roundContinues, completedNormally, startAt))
                    }
                }
            }
        }
    }

    /**
     * 揭曉局結算，一般例外只記錄，不擋之後的演出；取消例外照常往外丟。
     *
     * @param gameId 桌子識別碼。
     * @param operation 診斷記錄使用的名稱。
     * @param reveal 揭曉工作。
     */
    private inline fun revealIsolated(gameId: Uuid, operation: String, reveal: () -> Unit) {
        try {
            reveal()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (cause: Exception) {
            logger.warn("Revealing the round result for game {} failed; the presentation continues (step: {})", gameId, operation, cause)
        }
    }

    /**
     * 套用展示調整。調整器丟出一般例外時記錄警告並改用原始請求；取消例外照常往外丟。
     *
     * @param gameId 桌子識別碼。
     * @param request 原始請求。
     * @return 調整後的請求。
     */
    private fun adjustedWinPresentation(gameId: Uuid, request: WinPresentationRequest): WinPresentationRequest = try {
        request.copy(celebration = winCelebrationAdjusters.adjust(gameId, request.celebration))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (cause: Exception) {
        logger.warn("Adjusting the win presentation for game {} failed; showing the original request", gameId, cause)
        request
    }

    /**
     * 依已安裝的部分延展時間軸，續打時再收尾贏家手牌。成功與丟錯都在釋放忙碌標記之前執行。
     *
     * - 本局結束：有安裝任何部分時，整桌時間軸延展到收尾開始的時間。不收尾手牌，下一局的重設會處理牌。
     * - 續打：展示要求等待且已生成時，整桌時間軸延展到展示結束；中途胡牌時間軸延展到蓋牌結束；之後收尾贏家手牌。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 請求所屬的場次。
     * @param resolved 已解析的桌子與世界。
     * @param state 用來取得贏家手牌的桌況。
     * @param request 調整後的請求。
     * @param pausesContinuingRound 展示是否要求續打的玩家等它播完。
     * @param progress 已安裝的部分。
     * @param startGameTime 演出最早開始的絕對世界遊戲時間。
     */
    private fun finishWinPresentation(
        gameId: Uuid,
        matchId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        request: WinPresentationRequest,
        pausesContinuingRound: Boolean,
        progress: WinPresentationProgress,
        startGameTime: Long,
    ) {
        val cleanupStart = progress.cleanupStartGameTime(startGameTime)
        if (!request.roundContinues) {
            if (progress.latestEndGameTime != null) resolved.tableState.extendPresentationUntil(cleanupStart)
            return
        }
        if (pausesContinuingRound) progress.showcaseEndGameTime?.let { resolved.tableState.extendPresentationUntil(it) }
        val cleanupEnd = cleanupStart + MahjongTileTableLayout.WIN_LAYDOWN_DURATION_TICKS
        resolved.tableState.extendContinuingWinPresentationUntil(cleanupEnd)
        restoreAndConcealWinnerHands(gameId, matchId, resolved, state, request, progress, cleanupStart, cleanupEnd)
    }

    /**
     * 在主執行緒確認場地仍是這一局後，以同一份對局的桌況與桌子，從兩條呈現時間軸中較晚的時間銜接演出。
     * 排入時一律讓整桌忙碌，到項目結算為止。找不到桌子時略過，執行區塊失敗時記錄警告。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 演出所屬場次。
     * @param openingGeneration 產生結果的提交的開局世代。
     * @param roundSerial 產生結果的提交的局。
     * @param operation 診斷記錄與忙碌標記使用的操作名稱。
     * @param onOwned 確認是這一局之後、解析桌子之前執行，例如揭曉局結算。收到排定時捕捉的桌子來源；排定時沒有有效來源就不執行。
     *   丟出一般例外時只記錄，演出照常進行。
     * @param block 接收桌子情境、確認過的桌況、最早開始時間與加入佇列時擷取的表演識別碼的呈現工作。識別碼已無效時不執行。
     */
    private fun publish(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        operation: String,
        onOwned: (TableStateTicket, Game) -> Unit = { _, _ -> },
        block: (ResolvedTableContext, TableState, Long, Uuid) -> Unit,
    ) {
        if (serverHolder.current() == null) {
            logger.debug("Skipped a table presentation for game {} because the server is not running (step: {})", gameId, operation)
            return
        }
        val ticket = tableStateDelivery.capture(gameId)
        ownership.launchForRound(
            venueId = gameId,
            matchId = matchId,
            openingGeneration = openingGeneration,
            roundSerial = roundSerial,
            operation = operation,
            blocksTable = true,
            capture = { activeTablePresentations.admit(gameId, matchId) },
        ) { world, presentationKey, game ->
            try {
                ticket?.let { revealIsolated(gameId, operation) { onOwned(it, game) } }
                if (presentationKey == null || !presentationStillActive(gameId, presentationKey, operation)) return@launchForRound
                val resolved = tableContexts.resolve(world.server, gameId, operation) ?: return@launchForRound
                val startAt = maxOf(
                    a = resolved.world.gameTime,
                    b = resolved.tableState.presentationBusyUntilGameTime,
                    c = resolved.tableState.continuingWinPresentationBusyUntilGameTime,
                )
                block(resolved, game.tableState, startAt, presentationKey)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (cause: Exception) {
                logger.warn("A table presentation for game {} failed (step: {})", gameId, operation, cause)
            }
        }
    }

    /**
     * [runCelebration] 的結果。
     *
     * @property endGameTime 整段慶祝演出預定的結束時間，結算面板從這裡接續。
     */
    private data class CelebrationSegment(val endGameTime: Long)

    /**
     * 依序排定理牌、倒牌、慶祝特效及符合條件的展示。呼叫端負責延展時間軸；各段在安裝點記入 [progress]。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 演出所屬場次。
     * @param resolved 已解析的桌子與世界。
     * @param state 用來取得贏家手牌、牌面與規則的桌況。
     * @param request 贏家、和牌張及展示提示。
     * @param earliestStartGameTime 演出最早可開始的絕對世界遊戲時間。
     * @param presentationKey 加入佇列時擷取的表演識別碼，特效與展示以它生成。
     * @param progress 記錄已安裝的部分。
     * @return 演出預定的結束時間。贏家座位無效或未取得倒牌結束時間時為 null。
     */
    private fun runCelebration(
        gameId: Uuid,
        matchId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        request: WinCelebrationRequest,
        earliestStartGameTime: Long,
        presentationKey: Uuid,
        progress: WinPresentationProgress,
    ): CelebrationSegment? {
        if (request.winners.any { state.players.getOrNull(it.seatIndex) == null }) {
            logger.warn("Skipped the win celebration for game {} because a winner's seat was not found", gameId)
            return null
        }
        val module = moduleRegistry.getModule(state.config)
        val cornerWidthsBySeat = cornerWidthsBySeat(gameId, matchId, state)
        var handLaydownEndGameTime: Long? = null
        val organizedBySeat = request.winners.associate { requestedWinner ->
            val winner = state.players[requestedWinner.seatIndex]
            val organizedHand = winner.hand.organize(module.tileOrder)
            val melds = winner.hand.melds.map { it.toPresentation(state.config.revealsClosedKanTiles) }.map { p ->
                MahjongMeldTileGroup(
                    type = p.type,
                    tileIds = p.tileIds,
                    calledTileId = p.calledTileId,
                    sourceDirection = p.sourceDirection,
                    allTilesFaceDown = p.allTilesFaceDown,
                    faceDownTileIds = p.faceDownTileIds,
                )
            }
            val presentation = MahjongWinCelebrationPresentation(
                tableId = gameId,
                matchId = matchId,
                tableLocation = resolved.location,
                tableFacing = resolved.facing,
                seatLayout = MahjongTableSeatLayout.forPlayerCount(state.players.size),
                seatIndex = requestedWinner.seatIndex,
                organizedStandingTileIds = organizedHand.tiles.map { it.id },
                handShift = MahjongPlayerAreaLayout.handShift(
                    tileLayout = arranger.tileLayoutFor(state),
                    wallClearance = roundWallClearance(state)?.forSeat(MahjongTableSeatLayout.forPlayerCount(state.players.size), requestedWinner.seatIndex),
                    cornerWidth = cornerWidthsBySeat[requestedWinner.seatIndex] ?: 0.0,
                    melds = melds,
                    setAsideTileCount = winner.setAsideTiles.size,
                    standingTileCount = organizedHand.tiles.size - if (request.isTsumo) 1 else 0,
                    playerCount = state.players.size,
                ),
                winningTileId = request.winningTileId,
                isTsumo = request.isTsumo,
                revealsHand = request.revealsWinnerHands,
                earliestStartGameTime = earliestStartGameTime,
            )
            val result = playerAreaPresenter.presentWinCelebration(presentation, progress)
            result.handLaydownEndGameTime?.let { endTime ->
                handLaydownEndGameTime = maxOf(handLaydownEndGameTime ?: endTime, endTime)
            }
            requestedWinner.seatIndex to (organizedHand.tiles to melds)
        }
        if (handLaydownEndGameTime != null) {
            val effectStartGameTime = handLaydownEndGameTime + WinCelebrationEffectSteps.START_DELAY_TICKS
            val effectEndGameTime = effectStartGameTime + WinCelebrationEffectSteps.DURATION_TICKS
            effectScheduler.schedule(
                world = resolved.world,
                tableId = gameId,
                matchId = matchId,
                tiles = TileEntityLookup.ofMatch(resolved.world, matchId),
                presentationKey = presentationKey,
                targetTileId = request.winningTileId,
                startGameTime = effectStartGameTime,
                endGameTime = effectEndGameTime,
                onSpawned = { progress.recordEnd(effectEndGameTime) },
            )
            val publicFaces = visibilityPolicy.publicTileFaces(state, state.players.flatMap { player -> player.hand.allTiles.map { it.id } } + request.winningTileId)
            val ruleAppearance = tileAssetRegistry.findAppearanceForRule(moduleRegistry.getModule(state.config).id) ?: BuiltInMinecraftTileAppearances.DEFAULT
            val eligibleWings = request.winners.filter { showcaseScheduler.hasShowcase(it.cueIds) }.map { requestedWinner ->
                val (standingTiles, melds) = organizedBySeat.getValue(requestedWinner.seatIndex)
                WinCelebrationShowcaseScheduler.Wing(
                    seatIndex = requestedWinner.seatIndex,
                    cueIds = requestedWinner.cueIds,
                    cards = showcaseWingCards(
                        standingTileIds = standingTiles.map { it.id }.filterNot { it == request.winningTileId },
                        melds = melds,
                        assetKeyOf = { id -> publicFaces[id]?.toAssetKey(tileAssetRegistry) },
                        backAppearanceOf = { asset -> tileAssetRegistry.backAppearance(asset, ruleAppearance).id },
                    ),
                    standYaw = MahjongTileTableLayout.seatYaw(resolved.facing, MahjongTableSeatLayout.forPlayerCount(state.players.size), requestedWinner.seatIndex),
                )
            }
            val winningTile = state.findTile(request.winningTileId)
            val showcaseEnd = if (eligibleWings.isNotEmpty() && winningTile != null) {
                showcaseScheduler.schedule(
                    world = resolved.world,
                    tableId = gameId,
                    matchId = matchId,
                    tiles = TileEntityLookup.ofMatch(resolved.world, matchId),
                    presentationKey = presentationKey,
                    controllerPos = BlockPos(resolved.location.x, resolved.location.y, resolved.location.z),
                    stagePlacement = MahjongTileTableLayout.showcaseStagePlacement(
                        controllerX = resolved.location.x,
                        controllerY = resolved.location.y,
                        controllerZ = resolved.location.z,
                    ),
                    startGameTime = effectEndGameTime,
                    winningTileId = request.winningTileId,
                    winningTileAssetKey = publicFaces[request.winningTileId]?.toAssetKey(tileAssetRegistry) ?: UNKNOWN_TILE_ASSET_KEY,
                    wings = eligibleWings,
                    onStageSpawned = progress::recordShowcaseStage,
                    onTileHidden = { tileId, hideStep ->
                        progress.recordHidden(tileId, hideStep)
                        winPresentationProbes.afterShowcaseTileHidden(gameId, tileId, hideStep)
                    },
                )
            } else {
                null
            }
            tableOverlayCoordinator.hideUntil(
                world = resolved.world,
                tableId = gameId,
                matchId = matchId,
                controllerPos = BlockPos(resolved.location.x, resolved.location.y, resolved.location.z),
                gameTime = showcaseEnd ?: effectEndGameTime,
            )
            return CelebrationSegment(endGameTime = showcaseEnd ?: effectEndGameTime)
        }
        return null
    }

    /**
     * 將和牌結算面板排在指定時間之後，牌面資產由傳入桌況查詢。面板生成後立即記入 [progress]。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 請求所屬的場次。
     * @param resolved 已解析的桌子與世界。
     * @param state 用來查詢牌面資產的桌況。
     * @param request 贏家詳情與分數排行。
     * @param earliestStartGameTime 面板最早可開始的絕對世界遊戲時間。
     * @param presentationKey 加入佇列時擷取的表演識別碼，面板以它生成。
     * @param progress 記錄已安裝的部分。
     */
    private fun runSettlement(
        gameId: Uuid,
        matchId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        request: WinSettlementPresentationRequest,
        earliestStartGameTime: Long,
        presentationKey: Uuid,
        progress: WinPresentationProgress,
    ) {
        val tileIds = buildSet {
            request.winners.forEach { winner ->
                addAll(winner.standingTileIds)
                winner.melds.forEach { addAll(it.tileIds) }
                winner.winningTileId?.let(::add)
            }
        }
        val assets = tileAssetKeysById(visibilityPolicy.publicTileFaces(state, tileIds), tileAssetRegistry)
        winSettlementScheduler.schedule(
            world = resolved.world,
            tableId = gameId,
            matchId = matchId,
            presentationKey = presentationKey,
            controllerPos = BlockPos(resolved.location.x, resolved.location.y, resolved.location.z),
            placement = MahjongTileTableLayout.showcaseStagePlacement(resolved.location.x, resolved.location.y, resolved.location.z),
            earliestStartGameTime = earliestStartGameTime,
            request = request,
            tileAssetsById = assets,
            onSpawned = progress::recordEnd,
        )
    }

    /**
     * 中途和牌演出結束後，還原展示隱藏的真實牌，再將贏家立牌蓋成牌背。副露與榮和張不隨立牌蓋牌。
     *
     * - 蓋牌：所有贏家的立牌，依桌況決定。
     * - 恢復可見：只恢復 [progress] 記錄的隱形牌。排入恢復失敗時，當場移除這次演出排入的隱形步驟並設為可見，
     *   不動牌上其他待執行的動畫。
     * - 「動畫不阻塞全桌」租約涵蓋慶祝動到的牌、隱形的牌與蓋牌對象，到 [cleanupEndGameTime] 為止。
     * - 每張牌各自隔離一般例外，一張失敗不影響其他牌。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 請求所屬的場次。
     * @param resolved 已解析的桌子與世界。
     * @param state 用來取得贏家手牌的桌況。
     * @param request 決定哪些贏家需要收尾的呈現請求。
     * @param progress 已安裝的部分。
     * @param cleanupStartGameTime 開始收尾的絕對世界遊戲時間。
     * @param cleanupEndGameTime 蓋牌結束的絕對世界遊戲時間。
     */
    private fun restoreAndConcealWinnerHands(
        gameId: Uuid,
        matchId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        request: WinPresentationRequest,
        progress: WinPresentationProgress,
        cleanupStartGameTime: Long,
        cleanupEndGameTime: Long,
    ) {
        val plan = WinPresentationCleanupPlan.of(
            winnerHands = request.winnerPlayerIds.mapNotNull { winnerId ->
                state.players.firstOrNull { it.id == winnerId }?.hand
            },
            showcaseHiddenTileIds = progress.hiddenTiles.keys,
        )
        (progress.celebratedTileIds + plan.animatedTileIds).forEach { tileId ->
            isolateTileCleanup(tileId, "exempt") { resolved.findTile(tileId, matchId)?.exemptFromTableBusyUntil(cleanupEndGameTime) }
        }
        // 先還原可見度再蓋牌：兩者排進同一條佇列，順序不能顛倒。
        plan.restoreVisibleTileIds.forEach { tileId ->
            isolateTileCleanup(tileId, "restore") {
                val tile = resolved.findTile(tileId, matchId) ?: return@isolateTileCleanup
                try {
                    winPresentationProbes.beforeVisibilityRestore(gameId, tileId, progress.hiddenTiles[tileId])
                    tile.enqueueAll(steps = listOf(AnimationStep.WaitUntil(cleanupStartGameTime), AnimationStep.SetInvisible(false)))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (cause: Exception) {
                    logger.warn("Queueing the visibility restore of tile {} failed; showing it now", tileId, cause)
                    progress.hiddenTiles[tileId]?.let(tile::removeQueuedStep)
                    tile.isInvisible = false
                }
            }
        }
        plan.concealTileIds.forEach { tileId ->
            isolateTileCleanup(tileId, "conceal") {
                resolved.findTile(tileId, matchId)?.let { tile -> TileAnimationSteps.scheduleConceal(tile, cleanupStartGameTime) }
            }
        }
    }

    /**
     * 執行一張牌的收尾，一般例外只記錄，不影響其他牌；取消例外照常往外丟。
     *
     * @param tileId 收尾的牌。
     * @param step 診斷記錄使用的收尾步驟名稱。
     * @param block 收尾工作。
     */
    private inline fun isolateTileCleanup(tileId: Uuid, step: String, block: () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (cause: Exception) {
            logger.warn("Cleaning up tile {} after a win presentation failed (step: {})", tileId, step, cause)
        }
    }

    /**
     * 以邏輯牌識別碼查詢桌子所在世界中屬於 [matchId] 這一場的牌實體，見 [ManagedTileEntityIds.find]。別場的牌視為不存在。
     *
     * @param tileId 邏輯牌識別碼。
     * @param matchId 請求所屬的場次。
     * @return 對應的麻將牌實體。不存在、實體類型不符或屬於別場時為 null。
     */
    private fun ResolvedTableContext.findTile(tileId: Uuid, matchId: Uuid): MahjongTileEntity? = ManagedTileEntityIds.find(world, matchId, tileId)

    /**
     * 牌牆在這一局剩下時間裡可能佔到的範圍，依規則回報的位置建立。
     *
     * @param tableState 本局權威桌況。
     * @return 讓位範圍。規則沒有牌牆布局時為 null。
     */
    private fun roundWallClearance(tableState: TableState): MahjongTableWallClearance? = arranger.wallClearance(tableState, arranger.roundWallReach(tableState))

    /**
     * 沒有實體牌牆時，開局就公開的牌（例如寶牌指示牌）在翻完手牌後落到桌子中央。砌牌牆時這些牌由牌牆翻開，不經過這裡。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 開局所屬的場次。
     * @param resolved 已解析的桌子與世界。
     * @param arrangement 開局的整桌擺放。
     * @param startGameTime 落下開始的遊戲時間。
     */
    private fun presentCenterRowArrival(
        gameId: Uuid,
        matchId: Uuid,
        resolved: ResolvedTableContext,
        arrangement: Map<Uuid, ArrangedTile>,
        startGameTime: Long,
    ) {
        arrangement.values.filter { it.row.group == TableTileArrangement.CENTER_ROW_GROUP }.forEachIndexed { index, arranged ->
            val existing = resolved.findTile(arranged.tileId, matchId)
            val tile = existing ?: spawnTableTile(spawnGateway, resolved.world, gameId, matchId, arranged.tileId, arranged.placement) ?: return@forEachIndexed
            tile.assignToTable(gameId, matchId, arranged.tileId)
            val motion = PlannedTileMotion(
                tileId = arranged.tileId,
                kind = if (existing == null) TileMotionKind.DROP else TileMotionKind.PLACE,
                fromRow = null,
                toRow = arranged.row,
                from = null,
                to = arranged.placement,
                fromPose = null,
                toPose = arranged.pose,
            )
            TileAnimationSteps.schedulePlannedMotion(tile, motion, startGameTime, playLandingSound = index == 0)
        }
    }

    /**
     * 取得目前桌面物件占用的座位角落寬度，優先使用同一場最後呈現的桌況。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 查詢者所屬場次。
     * @param tableState 同一場沒有呈現紀錄時，用來查詢規則描述的桌況。
     * @return 以座位為鍵的寬度。
     */
    private fun cornerWidthsBySeat(gameId: Uuid, matchId: Uuid, tableState: TableState): Map<Int, Double> = (presentedTable(gameId, matchId)?.tableState ?: tableState).let { state -> arranger.describerFor(state).cornerWidthsBySeat(state) }
}

/** 坐在標準座位上的人頭部相對於座位腳底的高度。 */
private const val SEATED_HEAD_HEIGHT: Double = 1.5
