@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.api.extension.TableStep
import com.doublemoon1119.mahjongcraft.flow.api.extension.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.api.extension.WinPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.model.AppliedActionScoring
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.game.service.PresentationReservation
import com.doublemoon1119.mahjongcraft.flow.common.game.service.toPresentation
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.component.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.layout.PhysicalWallLayoutTransitionPhase
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPhysicalLayout
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import com.doublemoon1119.mahjongcraft.logic.table.opening.OpeningDiceRoll
import com.doublemoon1119.mahjongcraft.logic.tile.component.TilePoseState
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileReadContext
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.logic.tile.component.internal.publicFaceUpWallTileIds
import com.doublemoon1119.mahjongcraft.logic.tile.component.internal.resolveTileComponents
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.WinPresentationCleanupPlan
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.WinCelebrationShowcaseDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.MahjongTableControllerState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.TablePropDescriber
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.TablePropTileFaces
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDicePresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollTimeline
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TableEndListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinCelebrationRequestAdjusters
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongSoundTimelineEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MeldActionPopupTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.TileActionPopupKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.AiCharacterManager
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.SessionBackgroundScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.ExhaustiveDrawSettlementPresentationScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.MatchSettlementPresentationScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.WinCelebrationEffectScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.WinCelebrationShowcaseScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.WinSettlementPresentationScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.showcaseWingCards
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerAiPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerPlayerIdentityStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.PersistentTableOverlayCoordinator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableLifecycleService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TablePresentationCleaner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile.TileAnimationSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile.spawnTableTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.WorldTickWaiter
import com.doublemoon1119.mahjongcraft.platform.minecraft.seating.MahjongSeatingPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.seating.MahjongSeatingTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.sound.GameActionSoundPresentationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.MahjongPlayerInfoPresentationFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.MahjongPlayerInfoPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.MahjongPlayerScoreChange
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.MahjongRoundInfoPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.MahjongRoundInfoPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.MahjongTileSelectionConfirmPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.MahjongTileSelectionConfirmPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.RoundInfoLineDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TablePropDescriberRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TablePropPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.cornerWidthsBySeat
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.exhaustiveDrawSettlementStageInputs
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.findTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.tileAssetKeysById
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.ArrangedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.BuiltInMinecraftTileAppearances
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongInitialDealPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongMeldTileGroup
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongPlayerAreaLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongPlayerAreaPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongPlayerAreaPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongTableWallClearance
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongTileTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongTileWallOpeningPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongTileWallPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongTileWallPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongTileWallPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongTileWallProjectionContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongTileWallSideLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongTileWallTransitionPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongTileWallTransitionResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongWinCelebrationPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.PlannedTileMotion
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.PlannedTileMotionSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.PrivateHandOrder
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.PrivateHandOrderEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.PrivateHandOrderSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.TableStepMotionPlanner
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.TableTileArrangement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.TableTileArrangementInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.TableTileLayoutProfileRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.TileMotionKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.TileMotionPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.TileWallTransitionMotionDecision
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.TileWallTransitionMotionPlanner
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.UNKNOWN_TILE_ASSET_KEY
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.UnsortedHandTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.WinCelebrationEffectSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.backAppearance
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.toArrangementState
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.toAssetKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.phys.Vec3
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 將對局呈現請求交給 Minecraft 呈現元件。世界與實體操作在伺服器主執行緒執行。
 *
 * - 每個請求屬於「場地 + 場次」。改動世界、平台暫存或送出封包的工作都在主執行緒開始時確認場地仍是這一場，不符就略過，
 *   掛起後恢復時再確認一次，見 [TablePresentationOwnership]。
 * - 開局的牌牆、擲骰與發牌依發布順序在主執行緒註冊，共用同一張開局批次與牌牆狀態。
 * - 新的一場第一次開局註冊時重設桌子：清除兩條呈現時間軸、舊場的擲骰、桌中央預約與呈現暫存，見 [beginMatchIfNew]。
 *   同一場換局不重設。
 * - 回房清桌以 [clearForRoom] 確認提交的房間仍是場地目前的狀態後才清。
 *
 * @property characters 世界角色的名冊收斂入口。
 * @property aiDisplayNames 以當場角色描述及房間順序解析 AI 名稱。
 * @property seatingPresenter 開局座位傳送的實際呈現邏輯。
 * @property diceRollPresenter 正式擲骰的實際呈現邏輯。
 * @property tileWallPresenter 正式牌牆的實際呈現邏輯。
 * @property playerAreaPresenter 手牌、摸牌位、副露與另置牌的呈現元件。
 * @property tablePropPresenter 規則桌面物件（例如點棒）的差量同步邏輯。
 * @property tablePropDescriberRegistry 依規則模組查詢桌上應擺哪些物件的描述。
 * @property tableTileLayoutProfileRegistry 依規則模組查詢桌面牌位配置。
 * @property roundInfoPresenter 桌面中央局況顯示的實際呈現邏輯。
 * @property roundInfoLineDisplayRegistry 依規則模組建立局況行並查詢其翻譯資訊。
 * @property playerInfoPresenter 座位玩家資訊的呈現邏輯。
 * @property tileSelectionConfirmPresenter 實體選牌確認提示的呈現邏輯。
 * @property tableLocationRegistry 麻將桌最後已知位置索引。
 * @property serverHolder 目前運行中的 server，供世界／方塊狀態查詢使用。
 * @property playerIdentities 真人最後已知普通名稱來源。
 * @property busyTracker 查詢／標記該桌是否呈現動畫播放中，供輸入分派入口與自動操作心跳擋下操作，見
 *   [TablePresentationBusyTracker] KDoc。
 * @property openingOperations 開局呈現操作的生命週期追蹤器。
 * @property spawnGateway 主執行緒實體生成閘道。
 * @property winCelebrationAdjusters 和牌演出開始前調整展示請求。
 * @property tableEndListeners 對局結束時通知，清掉只屬於這桌的暫存設定。
 * @property ownership 呈現工作的場次歸屬、開局註冊順序與初次發牌紀錄。
 * @property presentationCleaner 新的一場開局時清除桌上舊場留下的暫時舞台與慶祝特效。
 * @property moduleRegistry 解析對局採用的規則模組，取得 [publishWinCelebration] 算牌序需要的 `tileOrder`。
 * @property componentRegistry 解析所有來源的牌張組件。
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
 * @property scope 承接世界／方塊狀態查詢需要切回伺服器主執行緒的呈現工作。呈現可以捨棄，關服時直接取消。
 * @property dispatchers 切回伺服器主執行緒用的 dispatcher。
 * @property worldTickWaiter 等待指定世界時間的工具。
 * @property visibilityPolicy 以公共讀取者裁切全桌共用演出的牌面與外觀。
 */
class ServerThreadGamePresentationPublisher(
    private val characters: AiCharacterManager,
    private val aiDisplayNames: ServerAiPlayerDisplayNameResolver,
    private val seatingPresenter: MahjongSeatingPresenter,
    private val diceRollPresenter: MahjongDiceRollPresenter,
    private val tileWallPresenter: MahjongTileWallPresenter,
    private val playerAreaPresenter: MahjongPlayerAreaPresenter,
    private val tablePropPresenter: TablePropPresenter,
    private val tablePropDescriberRegistry: TablePropDescriberRegistry,
    private val tableTileLayoutProfileRegistry: TableTileLayoutProfileRegistry,
    private val roundInfoPresenter: MahjongRoundInfoPresenter,
    private val roundInfoLineDisplayRegistry: RoundInfoLineDisplayRegistry,
    private val playerInfoPresenter: MahjongPlayerInfoPresenter,
    private val tileSelectionConfirmPresenter: MahjongTileSelectionConfirmPresenter,
    private val tableLocationRegistry: TableLocationRegistry,
    private val serverHolder: ServerHolder,
    private val playerIdentities: ServerPlayerIdentityStore,
    private val busyTracker: TablePresentationBusyTracker,
    private val openingOperations: TableOpeningPresentationOperationTracker,
    private val spawnGateway: EntitySpawnGateway,
    private val winCelebrationAdjusters: WinCelebrationRequestAdjusters,
    private val tableEndListeners: TableEndListeners,
    private val ownership: TablePresentationOwnership,
    private val presentationCleaner: TablePresentationCleaner,
    private val moduleRegistry: MahjongModuleRegistry,
    private val componentRegistry: ComponentRegistry,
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
    private val scope: SessionBackgroundScope,
    private val dispatchers: CoroutineDispatchers,
    private val worldTickWaiter: WorldTickWaiter,
    private val visibilityPolicy: GameVisibilityPolicy,
) : GamePresentationPublisher {
    /** 呈現略過、生成失敗與排程狀態的診斷記錄。 */
    private val logger = mahjongCraftLogger(ServerThreadGamePresentationPublisher::class)

    /** 各桌最後一次呈現的場次、桌況與擺放。之後同一場的步驟與它比較。開局發牌註冊時記錄起點，擺放在主執行緒算出。 */
    private val presentedTables = ConcurrentHashMap<Uuid, PresentedTable>()

    /**
     * 桌子最後一次呈現的結果，只在屬於 [matchId] 時採用。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 查詢者所屬場次。
     * @return 同一場的呈現結果。沒有或屬於別場時為 null。
     */
    private fun presentedTable(gameId: Uuid, matchId: Uuid): PresentedTable? = presentedTables[gameId]?.takeIf { it.matchId == matchId }

    /**
     * 桌子最後一次呈現的結果，只在屬於 [game] 這一場的這個開局時採用。
     *
     * @param gameId 桌子識別碼。
     * @param game 查詢者確認過的對局。
     * @return 同一個開局的呈現結果。沒有、屬於別場或另一個開局時為 null。
     */
    private fun presentedOpening(gameId: Uuid, game: Game): PresentedTable? = presentedTable(gameId, game.matchId)?.takeIf { it.openingGeneration == game.openingGeneration }

    /** 依共用契約驗證逐張描述，再取得不含授權名單的姿態。 */
    private fun tilePoseStates(tableState: TableState, module: MahjongRuleModule<*>): List<TilePoseState> = module.resolveTileComponents(tableState, componentRegistry).filter { it.area.region == TileRegion.HAND || it.area.region == TileRegion.DRAWN }.map { TilePoseState(it.area.tile.id, it.pose) }

    /**
     * 開局四個階段之間的暫存資料。
     *
     * 呼叫端（`StartGameUseCase`／`AdvanceRoundUseCase`）固定先呼叫 [publishWallStructure] 才呼叫
     * [publishOpeningRolls]／[publishInitialDeal]，但這裡不強制要求該順序：讀不到值時一律有安全的
     * 預設行為，見 [TableOpeningPresentationState] KDoc。
     */
    private val openingState = TableOpeningPresentationState()

    /** 伺服器 session 結束時清除尚未完成的開局呈現暫存資料。 */
    fun clearOpeningSession() {
        openingState.clearAll()
        presentedTables.clear()
        ownership.clearAll()
        tablePropPresenter.resetSession()
    }

    /** 清除新伺服器 session 不應沿用的桌面物件 reservation。 */
    fun startTablePropSession() {
        tablePropPresenter.resetSession()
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
     */
    private fun spawnActionSound(
        gameId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        actorId: Uuid,
        action: GameAction,
        playAtGameTime: Long,
    ) {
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
        }
        if (!spawnGateway.spawn(resolved.world, entity, "game-action-sound", gameId)) {
            logger.warn("Action sound gameId={} actorId={} failed to spawn sound timeline", gameId, actorId)
        }
    }

    /**
     * 在玩家資訊上排定一次收付的分數增減提示。
     *
     * @param gameId 對局識別碼。
     * @param resolved 已解析的桌子位置與世界。
     * @param state 目前的權威桌況，用來把玩家換成座位。
     * @param scoring 已套用的收付。
     * @param startGameTime 開始顯示的遊戲時間。
     */
    private fun showScoreChanges(
        gameId: Uuid,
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
        playerInfoPresenter.showScoreChanges(gameId, resolved.location, changes)
    }

    override fun publishExhaustiveDrawSettlement(gameId: Uuid, matchId: Uuid, request: ExhaustiveDrawSettlementPresentationRequest) {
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
        val ticket = tableStateDelivery.capture(gameId)
        val identity = resultPublication.capture(gameId, matchId)
        ownership.launch(gameId, matchId, "publishExhaustiveDrawSettlement", blocksTable = true) { game ->
            ticket?.let { resultPublication.revealDraw(identity, it, game, request) }
            val resolved = resolveTableContext(gameId, "publishExhaustiveDrawSettlement") ?: return@launch
            val tableState = game.tableState
            val stageInputs = exhaustiveDrawSettlementStageInputs(
                request = request,
                tableState = tableState,
                cornerWidthsBySeat = cornerWidthsBySeat(gameId, matchId, tableState),
                tileLayout = tileLayoutFor(tableState),
                wallClearance = roundWallClearance(tableState),
                revealedTileFaces = visibilityPolicy.publicTileFaces(tableState, request.players.flatMap { it.revealedHandTileIds }),
                tileAssetRegistry = tileAssetRegistry,
            )
            val endGameTime = exhaustiveDrawSettlementScheduler.schedule(
                world = resolved.world,
                tableId = gameId,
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
                resolved.tableState.extendPresentationUntil(endGameTime)
                logger.debug("Exhaustive draw settlement presentation created gameId={} endGameTime={}", gameId, endGameTime)
            }
        }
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
        ownership.launch(gameId, matchId, "publishMatchSettlement", blocksTable = true) {
            // 對局結束：通知只屬於這桌的暫存設定清掉，不跨到下一場；gameId 就是該桌的 tableId（整個呈現層都以它查桌）。
            tableEndListeners.notifyTableEnded(gameId)
            try {
                val resolved = resolveTableContext(gameId, "publishMatchSettlement") ?: return@launch
                val end = matchSettlementScheduler.schedule(
                    world = resolved.world,
                    tableId = gameId,
                    controllerPos = BlockPos(resolved.location.x, resolved.location.y, resolved.location.z),
                    placement = MahjongTileTableLayout.showcaseStagePlacement(resolved.location.x, resolved.location.y, resolved.location.z),
                    earliestStartGameTime = resolved.tableState.presentationBusyUntilGameTime,
                    request = request,
                )
                if (end != null) resolved.tableState.extendPresentationUntil(end)
            } catch (cause: Exception) {
                logger.warn("Failed to publish match settlement for gameId={}", gameId, cause)
            }
        }
    }

    /**
     * 以開局註冊排定骰子呈現，並把牌牆落地的等待時間加入骰子動畫。
     *
     * - 註冊時捕捉同批開局的 ticket、牌牆落地時長、牌牆開始時間與擲骰序號，之後不再按桌子重讀。
     * - 排程前先取得忙碌標記，工作結束時釋放。
     * - 等待牌牆或擲骰時間之後，場地已換場或同批開局失效時停止。
     * - 結束時只清除自己擺出的骰子，並釋放自己這批的桌中央預約。
     * - 找不到桌子或世界時略過並記錄警告。生成失敗交由開局工作處理。
     */
    override fun publishOpeningRolls(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        rolls: List<OpeningDiceRoll>,
    ) {
        if (serverHolder.current() == null) {
            logger.debug("Skipped a table presentation for game {} because the server is not running (step: publishOpeningRolls)", gameId)
            return
        }
        ownership.registerOpening(gameId, matchId, openingGeneration, "publishOpeningRolls") {
            beginMatchIfNew(gameId, matchId)
            val openingOperation = openingOperations.joinOrBegin(gameId, matchId)
            if (rolls.isEmpty()) {
                releaseCenter(gameId, matchId, openingGeneration, openingOperation)
                return@registerOpening
            }
            val wallDropTicks = openingState.wallDropTicks(gameId)
            val wallStart = openingState.wallStart(gameId)
            val rollSequences = rolls.mapIndexed { index, roll -> openingState.openingRollSequence(gameId, roll.rollIndex) ?: index.toLong() }
            val released = AtomicBoolean(false)
            fun releaseOnce() {
                if (released.compareAndSet(false, true)) releaseCenter(gameId, matchId, openingGeneration, openingOperation)
            }
            val job = launchOpeningStage(
                gameId = gameId,
                matchId = matchId,
                openingGeneration = openingGeneration,
                stage = "opening-dice-rolls",
                openingOperation = openingOperation,
                pendingOperation = "publishOpeningRolls",
            ) { game ->
                var presentedDice = false
                try {
                    val timeline = MahjongDiceRollTimeline.segments(rolls.map { it.dice.values.size }, wallDropTicks)
                    val resolved = resolveTableContext(gameId, "publishOpeningRolls") ?: return@launchOpeningStage
                    val state = game.tableState
                    val seatLayout = MahjongTableSeatLayout.forPlayerCount(state.players.size)
                    val timelineAnchor = wallStart?.await() ?: resolved.world.gameTime
                    if (!mayContinue(gameId, matchId, openingGeneration, openingOperation)) return@launchOpeningStage

                    rolls.zip(timeline).forEachIndexed { index, (roll, segment) ->
                        worldTickWaiter.await(resolved.world, timelineAnchor + segment.startOffsetTicks)
                        if (!mayContinue(gameId, matchId, openingGeneration, openingOperation)) return@launchOpeningStage
                        val actorSeatIndex = state.players.indexOfFirst { it.id == roll.playerId }
                        check(actorSeatIndex >= 0) { "Opening dice roll actor is not seated: ${roll.playerId}" }
                        val presentation = MahjongDiceRollPresentation(
                            tableId = gameId,
                            tableLocation = resolved.location,
                            tableFacing = resolved.facing,
                            throwSide = seatLayout.sideOf(actorSeatIndex),
                            rollSequence = rollSequences[index],
                            dice = roll.dice.values.map { point ->
                                MahjongDicePresentation(
                                    point = point,
                                    animationSeed = Random.nextLong(),
                                )
                            },
                            extraLeadDelayTicks = 0,
                        )
                        presentedDice = true
                        val result = diceRollPresenter.present(presentation)
                        if (result == MahjongDiceRollPresentationResult.SPAWN_FAILED) {
                            error("Dice roll presentation failed to spawn")
                        }
                        worldTickWaiter.await(resolved.world, timelineAnchor + segment.endOffsetTicks)
                        if (!mayContinue(gameId, matchId, openingGeneration, openingOperation)) return@launchOpeningStage
                    }
                } finally {
                    if (presentedDice && mayContinue(gameId, matchId, openingGeneration, openingOperation)) {
                        tableLocationRegistry.get(gameId)?.let { entry ->
                            diceRollPresenter.clear(gameId, entry.location)
                        }
                    }
                    releaseOnce()
                }
            }
            job.invokeOnCompletion { releaseOnce() }
        }
    }

    /**
     * 開局工作在掛起後恢復時是否可以繼續：場地仍是這一場的這個開局，且同批開局仍有效。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 工作所屬場次。
     * @param openingGeneration 工作所屬的開局世代。
     * @param openingOperation 工作捕捉到的開局批次。一般呈現為 null。
     * @return 可以繼續時為 true。
     */
    private fun mayContinue(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        openingOperation: TableOpeningPresentationOperationTracker.Ticket?,
    ): Boolean = ownership.hosts(gameId, matchId, openingGeneration) && openingOperations.mayRun(openingOperation)

    /**
     * 在主執行緒釋放 [ticket] 這批的桌中央預約，確實釋放時依同一個開局目前的桌況重擺桌上物件。
     * 場地已換場或換成另一個開局時略過，由新開局的呈現釋放。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 預約所屬場次。
     * @param openingGeneration 預約所屬的開局世代。
     * @param ticket 取得預約的開局批次。
     */
    private fun releaseCenter(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        ticket: TableOpeningPresentationOperationTracker.Ticket,
    ) {
        if (serverHolder.current() == null) return
        ownership.launch(gameId, matchId, openingGeneration, "releaseCenter", blocksTable = false) { game ->
            if (tablePropPresenter.releaseCenter(gameId, ticket.generation)) {
                presentTableProps(gameId, presentedOpening(gameId, game)?.tableState ?: game.tableState)
            }
        }
    }

    /** 以一張待執行 lease 預備開局呈現；開局呈現排入時各自取得 lease，之後才釋放這一張。 */
    override fun reserveOpening(gameId: Uuid, matchId: Uuid): PresentationReservation {
        val lease = busyTracker.beginPending(gameId, matchId, "opening reservation")
        return PresentationReservation { lease.complete() }
    }

    /**
     * 以一張待執行 lease 預備本局結算呈現；結算呈現排入時各自取得 lease，這一張持有到局末接續返回或工作退出。
     * 場地已不是這一場時仍回傳 lease，它只是不讓任何一場忙碌。
     */
    override fun reserveRoundConclusion(gameId: Uuid, matchId: Uuid): PresentationReservation {
        val lease = busyTracker.beginPending(gameId, matchId, "round conclusion reservation")
        return PresentationReservation { lease.complete() }
    }

    /**
     * 以開局註冊建立牌牆呈現，並記錄後續擲骰、發牌所需的落地等待時間。
     *
     * - 新的一場時先重設桌子，見 [beginMatchIfNew]。
     * - 新開局建立同批的 ticket、桌中央預約與牌牆狀態，之後的擲骰與發牌在各自的註冊段取得同一批。
     * - 只有新開局且牌牆呈現成功時，才保留後續開門資料。生成失敗交由開局工作處理。
     * - 沒有牌牆結構時清除桌上的牌牆，不視為開局。
     */
    override fun publishWallStructure(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        assemblyStructure: Map<Uuid, TileWallPosition>,
        layout: TileWallPhysicalLayout,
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
        if (assemblyStructure.isEmpty() && layout.placements.isEmpty()) {
            ownership.registerOpening(gameId, matchId, openingGeneration, "clearWallStructure") {
                openingState.clear(gameId)
                openingOperations.invalidate(gameId, matchId)
                resolveTableContext(gameId, "clearWallStructure")?.let { resolved -> tileWallPresenter.clear(gameId, resolved.location) }
            }
            return
        }
        val stacksPerSide = assemblyStructure.values
            .filter { position -> position.side == 0 }
            .maxOfOrNull { position -> position.stack + 1 } ?: 0
        val wallDropTicks = MahjongTileTableLayout.wallDropAnimationTicks(stacksPerSide)
        ownership.registerOpening(gameId, matchId, openingGeneration, "publishWallStructure") {
            beginMatchIfNew(gameId, matchId)
            val openingOperation = if (isNewOpening) openingOperations.begin(gameId, matchId) else null
            if (openingOperation != null && openingDiceCounts.isNotEmpty()) {
                tablePropPresenter.reserveCenter(gameId, openingOperation.generation)
            }
            openingState.beginWall(
                gameId = gameId,
                wallDropTicks = wallDropTicks,
                isNewOpening = isNewOpening,
            )
            launchOpeningStage(
                gameId = gameId,
                matchId = matchId,
                openingGeneration = openingGeneration,
                stage = "wall-structure",
                openingOperation = openingOperation,
                pendingOperation = "publishWallStructure",
            ) { game ->
                val resolved = checkNotNull(resolveTableContext(gameId, "publishWallStructure")) { "Opening table is unavailable" }
                val state = game.tableState
                val wallStartGameTime = resolved.world.gameTime

                val presentation = MahjongTileWallPresentation(
                    tableId = gameId,
                    tableLocation = resolved.location,
                    tableFacing = resolved.facing,
                    sideLayout = wallSideLayout(state, dealerSeatIndex),
                    tileLayout = tileLayoutFor(state),
                    assemblyStructure = assemblyStructure,
                    finalLayout = layout,
                    reservedWallTileIds = reservedWallTileIds,
                    openingDiceCounts = openingDiceCounts,
                    animateOpening = isNewOpening,
                    revealedTileIds = revealedTileIds,
                )
                val result = tileWallPresenter.present(presentation)
                if (isNewOpening && result == MahjongTileWallPresentationResult.PRESENTED) {
                    openingState.armOpening(gameId, presentation)
                    openingState.markWallStarted(gameId, wallStartGameTime)
                } else if (result != MahjongTileWallPresentationResult.PRESENTED) {
                    openingState.cancelOpening(gameId)
                }
                if (isNewOpening && result != MahjongTileWallPresentationResult.PRESENTED) {
                    error("Tile wall presentation failed: $result")
                }
            }
        }
    }

    /**
     * 新的一場第一次開局註冊時重設桌子。桌子已在呈現這一場時不做任何事，同一場換局保留原有的等待與接續。
     *
     * - 清除兩條呈現時間軸，舊場排定的等待不延續到新場。
     * - 釋放舊場開局批次的桌中央預約並使該批失效，移除舊場的骰子、結算舞台等暫時呈現與尚未完成的慶祝特效。
     *   舊場仍在動的牌由新場的開局重新擺放或移除。
     * - 丟棄舊場的開局暫存、呈現結果與初次發牌紀錄。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 開局的場次。
     */
    private fun beginMatchIfNew(gameId: Uuid, matchId: Uuid) {
        val resolved = resolveTableContext(gameId, "beginMatch") ?: return
        if (!resolved.tableState.beginMatch(matchId)) return
        logger.debug("Table presentation reset for a new match: gameId={} matchId={}", gameId, matchId)
        openingOperations.latestTicket(gameId)?.takeIf { it.matchId != matchId }?.let { previous ->
            tablePropPresenter.releaseCenter(gameId, previous.generation)
            openingOperations.invalidate(gameId, previous.matchId)
        }
        openingState.clear(gameId)
        presentedTables.computeIfPresent(gameId) { _, presented -> presented.takeIf { it.matchId == matchId } }
        ownership.forgetOtherMatches(gameId, matchId)
        diceRollPresenter.clear(gameId, resolved.location)
        presentationCleaner.clear(resolved.world, gameId, BlockPos(resolved.location.x, resolved.location.y, resolved.location.z))
    }

    /**
     * 依規則決定的階段，從 [startGameTime] 開始重排實體牌牆中的牌。
     *
     * @param gameId 桌子識別碼。
     * @param resolved 已解析的桌子與世界。
     * @param state 重排後的桌況，提供牌牆的桌邊對應。
     * @param phases 依序完成的移動階段。
     * @param startGameTime 開始重排的遊戲時間。
     * @return 重排完成的遊戲時間。牌牆尺寸未知或排程失敗時為 null。
     */
    private fun presentWallTransition(
        gameId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        phases: List<PhysicalWallLayoutTransitionPhase>,
        startGameTime: Long,
    ): Long? {
        val stacksPerSide = wallStacksPerSide(state)
        if (stacksPerSide == null) {
            logger.warn("Wall rearrangement gameId={} skipped: the rule has no wall layout", gameId)
            return null
        }
        val sideLayout = wallSideLayout(state, state.dealerIndex)
        val result = tileWallPresenter.presentTransition(
            presentation = MahjongTileWallTransitionPresentation(
                tableId = gameId,
                tableLocation = resolved.location,
                tableFacing = resolved.facing,
                sideLayout = sideLayout,
                tileLayout = tileLayoutFor(state),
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
            tileLayout = tileLayoutFor(state),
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
     * - 開始前先執行同桌已發布的開局註冊，再等同一個開局的初次發牌排定。等待後場地已換場或換成另一個開局時停止。
     */
    override fun publishTableSteps(gameId: Uuid, matchId: Uuid, openingGeneration: Long, steps: List<TableStep>) {
        if (steps.isEmpty()) return
        if (serverHolder.current() == null) {
            logger.debug("Skipped a table presentation for game {} because the server is not running (step: publishTableSteps)", gameId)
            return
        }
        val handOrderSource = handOrders.capture(tableStateDelivery.capture(gameId), matchId, openingGeneration)
        ownership.launch(gameId, matchId, openingGeneration, "publishTableSteps", blocksTable = true) {
            ownership.drainOpeningRegistrations(gameId)
            ownership.initialDealFor(gameId, matchId, openingGeneration)?.join()
            if (!ownership.hosts(gameId, matchId, openingGeneration)) return@launch
            val resolved = resolveTableContext(gameId, "publishTableSteps") ?: return@launch
            var cursor = maxOf(
                a = resolved.world.gameTime,
                b = resolved.tableState.presentationBusyUntilGameTime,
                c = resolved.tableState.continuingWinPresentationBusyUntilGameTime,
            )
            steps.forEach { step -> cursor = presentStep(gameId, matchId, openingGeneration, handOrderSource, resolved, step, cursor) }
            resolved.tableState.extendPresentationUntil(cursor)
        }
    }

    /**
     * 呈現一步，從 [startGameTime] 開始。以下情況整步略過，不排牌也不更新呈現結果：
     *
     * - 場地目前的對局已不是這一場的這個開局。權威狀態可能在同一批步驟之間由其他執行緒提交，因此每一步各自確認。
     * - 這一步的（開局世代、局序）早於桌子上次呈現的紀錄，例如上一局的步驟在下一局發牌之後才執行。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 步驟所屬場次。
     * @param openingGeneration 步驟所屬的開局世代。
     * @param handOrderSource 排定這些步驟時捕捉的身分，手牌排列以它寫入。沒有桌子來源時為 null，不寫入。
     * @param resolved 已解析的桌子與世界。
     * @param step 要呈現的步驟。
     * @param startGameTime 這一步開始的遊戲時間。
     * @return 這一步結束的遊戲時間。略過時為 [startGameTime]。
     */
    private fun presentStep(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        handOrderSource: HandOrderSource?,
        resolved: ResolvedTableContext,
        step: TableStep,
        startGameTime: Long,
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
        val previous = presented?.let { it.arrangement ?: arrange(resolved, it.tableState, emptyList(), roundWallReach(it.tableState)) }
        val sortedPlayerIds = step.events.filterIsInstance<TableStepEvent.HandsSorted>().flatMapTo(mutableSetOf()) { it.playerIds }
        val arrangement = arrange(resolved, state, UnsortedHandTiles.after(previous, state, sortedPlayerIds), roundWallReach(state))
        val rearrangements = step.events.filterIsInstance<TableStepEvent.WallRearranged>()
        val rearrangedTileIds = rearrangements.flatMapTo(mutableSetOf()) { event -> event.phases.flatMap { phase -> phase.moves.map { it.tileId } } }
        // 沒有實體牌牆時，只有桌上還沒有實體的牌落下出現；例如伺服器重開後已在桌上的牌直接擺回位置。
        val motions = TableStepMotionPlanner.plan(
            previous = previous,
            next = arrangement,
            excludedTileIds = rearrangedTileIds,
            dropsOnArrival = { tileId -> state.physicalWallLayout == null && resolved.findTile(tileId) == null },
        )
        val phaseStarts = TableStepMotionPlanner.phaseStartTicks(motions)
        val tileSteps = PlannedTileMotionSteps.forStep(motions, startGameTime)
        motions.forEach { motion ->
            val tile = resolved.findTile(motion.tileId) ?: (
                if (motion.kind == TileMotionKind.DROP) spawnTableTile(spawnGateway, resolved.world, gameId, motion.tileId, motion.to) else null
                ) ?: return@forEach
            tile.assignToTable(gameId)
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
            presentWallTransition(gameId, resolved, state, event.phases, arrivalStart)?.let { end -> endGameTime = maxOf(endGameTime, end) }
        }
        presentLandings(gameId, state, motions, startGameTime)
        step.events.forEach { event ->
            when (event) {
                is TableStepEvent.ActionDeclared -> spawnActionSound(gameId, resolved, state, event.actorId, event.action, startGameTime)
                is TableStepEvent.ActionScored -> showScoreChanges(gameId, resolved, state, event.scoring, startGameTime)
                is TableStepEvent.WallRearranged, is TableStepEvent.HandsSorted -> Unit
            }
        }
        presentedTables[gameId] = PresentedTable(matchId, openingGeneration, state, arrangement)
        presentAt(resolved.world, startGameTime, gameId, matchId, openingGeneration, "presentTableProps") { presentTableProps(gameId, state) }
        // 胡牌那一步的分數由胡牌演出與結算呈現；局況與玩家資訊等下一局開局時更新。
        if ((state.turnPhase as? TurnPhase.RoundOver)?.conclusion !is RoundConclusion.Win) {
            presentAt(resolved.world, endGameTime, gameId, matchId, openingGeneration, "presentRoundAndPlayerInfo") { game ->
                resolveTableContext(gameId, "publishTableSteps")?.let { current -> presentRoundAndPlayerInfo(gameId, game, current, state) }
            }
        }
        return endGameTime
    }

    /**
     * 落地時的牌面提示與角色反應：捨出的牌顯示捨牌提示並讓座位上的角色看向它，移入副露或移出區的牌比照決策卡片顯示整組。
     *
     * @param gameId 桌子識別碼。
     * @param state 這一步的桌況。
     * @param motions 這一步的動作。
     * @param startGameTime 這一步開始的遊戲時間。
     */
    private fun presentLandings(gameId: Uuid, state: TableState, motions: List<PlannedTileMotion>, startGameTime: Long) {
        val world = serverWorldOf(gameId) ?: return
        val landingTime = startGameTime + MahjongTileTableLayout.DISCARD_FLIGHT_DURATION_TICKS
        val flights = motions.filter { it.kind == TileMotionKind.FLIGHT }
        flights.filter { it.toRow.region == TileRegion.DISCARD }.forEach { motion ->
            val tile = world.getEntity(motion.tileId.toJavaUuid()) as? MahjongTileEntity ?: return@forEach
            tile.showActionPopup(TileActionPopupKind.DISCARD, landingTime, landingTime + TileAnimationSteps.ACTION_POPUP_DURATION_TICKS)
            val seatIndex = state.players.indexOfFirst { it.id == motion.toRow.ownerId }
            if (seatIndex >= 0) {
                characters.onDiscard(tableId = gameId, seatIndex = seatIndex, tileId = motion.tileId, target = Vec3(motion.to.x, motion.to.y, motion.to.z))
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
                val anchor = world.getEntity(landed.first().tileId.toJavaUuid()) as? MahjongTileEntity ?: return@forEach
                anchor.showMeldActionPopup(popupTiles, landingTime, landingTime + TileAnimationSteps.ACTION_POPUP_DURATION_TICKS)
            }
    }

    /**
     * 依桌況算出整桌每張牌的擺放。
     *
     * @param resolved 已解析的桌子與世界。
     * @param state 要擺放的桌況。
     * @param unsortedTileIds 直接補進立牌、還沒理過的牌，依補進的順序排列。
     * @param wallReach 手牌、副露與移出的牌要讓開的牌牆位置。
     * @return 依牌識別碼索引的擺放。
     */
    private fun arrange(
        resolved: ResolvedTableContext,
        state: TableState,
        unsortedTileIds: List<Uuid>,
        wallReach: Collection<TileWallPlacement>,
    ): Map<Uuid, ArrangedTile> {
        val module = moduleRegistry.getModule(state.config)
        val stacksPerSide = wallStacksPerSide(state)
        val projection = stacksPerSide?.let {
            MahjongTileWallProjectionContext(
                controllerX = resolved.location.x,
                controllerY = resolved.location.y,
                controllerZ = resolved.location.z,
                tableFacing = resolved.facing,
                sideLayout = wallSideLayout(state, state.dealerIndex),
                tileLayout = tileLayoutFor(state),
                stacksPerSide = it,
            )
        }
        return TableTileArrangement.arrange(
            input = TableTileArrangementInput(
                controllerX = resolved.location.x,
                controllerY = resolved.location.y,
                controllerZ = resolved.location.z,
                tableFacing = resolved.facing,
                seatLayout = MahjongTableSeatLayout.forPlayerCount(state.players.size),
                table = state.toArrangementState(),
                tileLayout = tileLayoutFor(state),
                cornerWidthBySeat = describerFor(state).cornerWidthsBySeat(state),
                handPoseStates = tilePoseStates(state, module),
                wallProjection = projection,
                wallClearance = projection?.clearance(wallReach),
                faceUpWallTileIds = module.publicFaceUpWallTileIds(state, componentRegistry),
                unsortedTileIds = unsortedTileIds,
            ),
        )
    }

    /**
     * 依桌況擺放規則的桌上物件，例如點棒。
     *
     * @param gameId 桌子識別碼。
     * @param state 決定擺放內容的桌況。
     */
    private fun presentTableProps(gameId: Uuid, state: TableState) {
        val resolved = resolveTableContext(gameId, "presentTableProps") ?: return
        tablePropPresenter.present(
            presentation = TablePropPresentation(
                tableId = gameId,
                ruleModuleId = moduleRegistry.getModule(state.config).id,
                tableLocation = resolved.location,
                tableFacing = resolved.facing,
                seatLayout = MahjongTableSeatLayout.forPlayerCount(state.players.size),
                placements = describerFor(state)?.describe(state, publicTileFaces(state)).orEmpty(),
                centerTilePlacements = arrange(resolved, state, emptyList(), roundWallReach(state)).values
                    .filter { it.row.group == TableTileArrangement.CENTER_ROW_GROUP }
                    .map { it.placement },
            ),
        )
    }

    /**
     * 依場地目前那一場、那個開局最後呈現的桌況重新擺放桌上物件。那個開局沒有呈現過時使用它目前的權威桌況，場地沒有對局時清除。
     * 供桌子環境改變時重新整理使用，執行時才決定是哪一場。
     *
     * @param gameId 桌子識別碼。
     */
    fun refreshTableProps(gameId: Uuid) {
        if (serverHolder.current() == null) return
        scope.launch(dispatchers.main) {
            val game = ownership.currentGame(gameId)
            val state = game?.let { presentedOpening(gameId, it)?.tableState ?: it.tableState }
            if (state == null) {
                resolveTableContext(gameId, "refreshTableProps")?.let { resolved -> tablePropPresenter.clear(gameId, resolved.location) }
                return@launch
            }
            presentTableProps(gameId, state)
        }
    }

    /**
     * 在 [gameTime] 執行 [block]。時間已到時立即執行。開始與等待之後都確認場地仍是 [matchId] 這一場的 [openingGeneration] 這個開局，
     * 不符就略過。
     *
     * @param world 計時使用的世界。
     * @param gameTime 執行的遊戲時間。
     * @param gameId 桌子識別碼。
     * @param matchId 工作所屬場次。
     * @param openingGeneration 工作所屬的開局世代。
     * @param operation 診斷記錄使用的名稱。
     * @param block 收到確認過的對局，在主執行緒執行的工作。
     */
    private fun presentAt(
        world: ServerLevel,
        gameTime: Long,
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        operation: String,
        block: suspend (Game) -> Unit,
    ) {
        ownership.launch(gameId, matchId, openingGeneration, operation, blocksTable = false) { started ->
            if (gameTime <= world.gameTime) {
                block(started)
                return@launch
            }
            worldTickWaiter.await(world, gameTime)
            ownership.ownedGame(gameId, matchId, openingGeneration)?.let { game -> block(game) }
        }
    }

    /**
     * 桌子目前所在的世界。桌子位置未知時為 null。
     *
     * @param gameId 桌子識別碼。
     * @return 桌子所在的伺服器世界。
     */
    private fun serverWorldOf(gameId: Uuid): ServerLevel? = tableLocationRegistry.get(gameId)?.location?.let(::resolveWorld)

    /**
     * 委派給 [tileSelectionConfirmPresenter]，採「建 Presentation、丟給專屬 presenter」的分工——桌子被移除時的清除走 [TableLifecycleService.onBlockReplaced] 直接呼叫
     * 同一個 presenter 的 `clear()`，不經過這裡。
     */
    override fun publishTileSelectionStarted(gameId: Uuid, matchId: Uuid, playerId: Uuid) {
        if (serverHolder.current() == null) {
            logger.debug("Skipped a table presentation for game {} because the server is not running (step: publishTileSelectionStarted)", gameId)
            return
        }
        ownership.launch(gameId, matchId, "publishTileSelectionStarted", blocksTable = false) { game ->
            val resolved = resolveTableContext(gameId, "publishTileSelectionStarted") ?: return@launch
            val tableState = game.tableState
            val seatIndex = tableState.players.indexOfFirst { it.id == playerId }
            if (seatIndex < 0) return@launch

            tileSelectionConfirmPresenter.present(
                presentation = MahjongTileSelectionConfirmPresentation(
                    tableId = gameId,
                    tableLocation = resolved.location,
                    tableFacing = resolved.facing,
                    seatLayout = MahjongTableSeatLayout.forPlayerCount(tableState.players.size),
                    seatIndex = seatIndex,
                    holderId = playerId,
                ),
            )
        }
    }

    /** 找不到既有面板時視為 no-op，不記警告——選牌提前結束、面板已被 fallback 逾時清除都是正常情境。 */
    override fun publishTileSelectionEnded(gameId: Uuid, matchId: Uuid, playerId: Uuid) {
        if (serverHolder.current() == null) return
        ownership.launch(gameId, matchId, "publishTileSelectionEnded", blocksTable = false) {
            val resolved = resolveTableContext(gameId, "publishTileSelectionEnded") ?: return@launch
            tileSelectionConfirmPresenter.clearForPlayer(gameId, resolved.location, playerId)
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
                tableLocation = resolved.location,
                tableFacing = resolved.facing,
                lines = lines,
            ),
        )
        val module = moduleRegistry.getModule(game.tableState.config)
        val playerInfo = MahjongPlayerInfoPresentationFactory.create(game.tableState, module, game.aiPlayerIds) { player ->
            if (game.isAi(player.id)) aiDisplayNames.resolve(game, player.id) else playerIdentities.resolveKnownName(player.id)
        }
        playerInfoPresenter.present(playerInfo, resolved.location, resolved.facing)
    }

    /**
     * 立刻排定初次發牌，將牌牆落地與擲骰的等待時間寫入每張牌的動畫佇列，並把桌子的呈現時間軸延到翻牌結束。
     * 依發牌完成時間銜接牌牆開門，並結束這一批開局工作的登記。桌上物件依 [tableState] 擺放，局況與玩家資訊在擲骰結束時
     * 更新。之後同一場的步驟從 [tableState] 接續比較，並等這次發牌排定後才開始。
     *
     * - 以開局註冊執行，捕捉同批開局的 ticket、牌牆落地時長與牌牆開始時間。沒有實體牌牆時這是新開局的第一段註冊。
     * - 手牌排列使用的桌子來源在排入時捕捉，不在註冊執行時重新讀取。
     * - 等待牌牆開始時間之後，場地已換場或同批開局失效時停止。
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
        ownership.registerOpening(gameId, matchId, openingGeneration, "publishInitialDeal") {
            beginMatchIfNew(gameId, matchId)
            registerInitialDeal(
                gameId = gameId,
                matchId = matchId,
                openingGeneration = openingGeneration,
                handOrderSource = handOrderSource,
                tableState = tableState,
                handTileIdsBySeatIndex = handTileIdsBySeatIndex,
                dealBatchSizes = dealBatchSizes,
                openingDiceCounts = openingDiceCounts,
            )
        }
    }

    /**
     * [publishInitialDeal] 在主執行緒的註冊段：記錄起點桌況、排定發牌，最後關閉同批開局的捕捉窗口。
     * 這次發牌的（開局世代、局序）早於桌子上次呈現的紀錄時不註冊，例如上一局的發牌在下一局的步驟之後才執行。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 發牌所屬場次。
     * @param openingGeneration 發牌所屬的開局世代。
     * @param handOrderSource 發牌排入時捕捉的身分，手牌排列以它寫入。排入時沒有有效桌子來源為 null。
     * @param tableState 發牌完成後的桌況。
     * @param handTileIdsBySeatIndex 各座位依發牌順序的手牌。
     * @param dealBatchSizes 每輪發牌的張數。
     * @param openingDiceCounts 開局各次擲骰的骰子數。
     */
    private fun registerInitialDeal(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        handOrderSource: HandOrderSource?,
        tableState: TableState,
        handTileIdsBySeatIndex: Map<Int, List<Uuid>>,
        dealBatchSizes: List<Int>,
        openingDiceCounts: List<Int>,
    ) {
        if (presentedTable(gameId, matchId)?.isLaterThan(openingGeneration, tableState.roundSerial) == true) {
            logger.debug("Skipped an initial deal older than the presented table: gameId={} roundSerial={}", gameId, tableState.roundSerial)
            return
        }
        presentedTables[gameId] = PresentedTable(matchId, openingGeneration, tableState, arrangement = null)
        val wallDropTicks = openingState.wallDropTicks(gameId)
        val wallStart = openingState.wallStart(gameId)
        val openingOperation = openingOperations.joinOrBegin(gameId, matchId)
        val job = launchOpeningStage(
            gameId = gameId,
            matchId = matchId,
            openingGeneration = openingGeneration,
            stage = "initial-deal",
            openingOperation = openingOperation,
            pendingOperation = "publishInitialDeal",
        ) {
            val resolved = resolveTableContext(gameId, "publishInitialDeal") ?: return@launchOpeningStage
            val timelineAnchor = wallStart?.await() ?: resolved.world.gameTime
            if (!mayContinue(gameId, matchId, openingGeneration, openingOperation)) return@launchOpeningStage
            val openingEndGameTime = timelineAnchor + MahjongDiceRollTimeline.totalTicks(openingDiceCounts, wallDropTicks)
            val opening = openingState.consumeOpening(gameId)
            if (tableState.physicalWallLayout == null) playerAreaPresenter.clear(gameId, resolved.location)
            // 發牌途中牌牆還是發牌前的樣子，手牌讓開發牌前的完整牌牆；發完牌後空出的位置等之後的排位再讓回來。
            val dealWallReach = buildSet {
                addAll(roundWallReach(tableState))
                opening?.assemblyStructure?.values?.mapTo(this) { position -> TileWallPlacement(position) }
                addAll(opening?.finalLayout?.placements?.values.orEmpty())
            }
            val dealWallClearance = wallClearance(tableState, dealWallReach)
            val seatLayout = MahjongTableSeatLayout.forPlayerCount(tableState.players.size)
            val presentation = MahjongInitialDealPresentation(
                tableId = gameId,
                tableLocation = resolved.location,
                tableFacing = resolved.facing,
                seatLayout = seatLayout,
                handTileIdsBySeatIndex = handTileIdsBySeatIndex,
                postFlipHandTileIdsBySeatIndex = tableState.players.withIndex().associate { (seatIndex, player) ->
                    seatIndex to player.hand.tiles.map { it.id }
                },
                dealerSeatIndex = tableState.dealerIndex,
                handShiftBySeatIndex = describerFor(tableState).cornerWidthsBySeat(tableState).let { cornerWidths ->
                    handTileIdsBySeatIndex.mapValues { (seatIndex, tileIds) ->
                        MahjongPlayerAreaLayout.handShift(
                            tileLayout = tileLayoutFor(tableState),
                            wallClearance = dealWallClearance?.forSeat(seatLayout, seatIndex),
                            cornerWidth = cornerWidths[seatIndex] ?: 0.0,
                            melds = emptyList(),
                            setAsideTileCount = 0,
                            standingTileCount = tileIds.size,
                            playerCount = tableState.players.size,
                        )
                    }
                },
                tilePoseStates = tilePoseStates(tableState, moduleRegistry.getModule(tableState.config)),
                dealBatchSizes = dealBatchSizes,
                hasPhysicalWall = tableState.physicalWallLayout != null,
                extraLeadDelayTicks = (openingEndGameTime - resolved.world.gameTime).coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            )
            val result = playerAreaPresenter.presentInitialDeal(presentation)
            // 之後的步驟從手牌實際擺放的位置接續比較，整排手牌才會一起滑到依這一局牌牆範圍排出的位置。
            val dealArrangement = arrange(resolved, tableState, emptyList(), dealWallReach)
            presentedTables.computeIfPresent(gameId) { _, presented ->
                if (presented.matchId == matchId && presented.openingGeneration == openingGeneration && presented.tableState === tableState && presented.arrangement == null) {
                    presented.copy(arrangement = dealArrangement)
                } else {
                    presented
                }
            }
            val totalTurnCount = dealBatchSizes.size * tableState.players.size
            if (handOrderSource != null) {
                val flipAt = resolved.world.gameTime + presentation.extraLeadDelayTicks + MahjongTileTableLayout.dealFlipStartDelayTicks(totalTurnCount)
                // 發牌開始時沒有本人排列，由共享呈現發牌；翻牌開始時換成發完的排列。
                handOrders.write(
                    source = handOrderSource,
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
                presentCenterRowArrival(gameId, resolved, dealArrangement, handFlipEndGameTime)
            }
            resolved.tableState.extendPresentationUntil(handFlipEndGameTime)
            presentTableProps(gameId, tableState)
            tableOverlayCoordinator.showNow(
                world = resolved.world,
                tableId = gameId,
                controllerPos = BlockPos(resolved.location.x, resolved.location.y, resolved.location.z),
            )
            presentAt(resolved.world, openingEndGameTime, gameId, matchId, openingGeneration, "publishInitialDeal") { game ->
                if (!openingOperations.mayRun(openingOperation)) return@presentAt
                val current = resolveTableContext(gameId, "publishInitialDeal") ?: return@presentAt
                presentRoundAndPlayerInfo(gameId, game, current, tableState)
            }
        }
        ownership.recordInitialDeal(gameId, matchId, openingGeneration, job)
        openingOperations.finishRegistration(openingOperation)
    }

    /**
     * 清除整桌所有玩家的手牌、摸牌位、副露、規則桌面物件、局況與玩家資訊呈現，場地已不是 [matchId] 這一場的 [openingGeneration]
     * 這個開局時略過。以 `managedTableId` 範圍搜尋清除，不需要逐座位資料。
     */
    override fun clearPlayerTiles(gameId: Uuid, matchId: Uuid, openingGeneration: Long) {
        if (serverHolder.current() == null) {
            logger.debug("Skipped a table presentation for game {} because the server is not running (step: clearPlayerTiles)", gameId)
            return
        }
        ownership.launch(gameId, matchId, openingGeneration, "clearPlayerTiles", blocksTable = false) {
            val location = tableLocationRegistry.get(gameId)?.location
            if (location == null) {
                logger.warn("Skipped clearing player tiles for game {} because the table location is not recorded", gameId)
                return@launch
            }
            playerAreaPresenter.clear(gameId, location)
            presentedTables.remove(gameId)
            tablePropPresenter.clear(gameId, location)
            roundInfoPresenter.clear(gameId, location)
            playerInfoPresenter.clear(gameId, location)
        }
    }

    /**
     * 回房清桌：清除牌牆、所有玩家的牌、規則桌面物件、局況與玩家資訊，並丟棄開局暫存。
     *
     * - 在主執行緒確認 [room] 仍是場地目前的狀態（同一個房間實例且沒有對局）才清，已開新場或房間之後又有修改時略過。
     * - 每項清除各自執行，一項失敗不影響其他項。
     */
    override fun clearForRoom(roomId: Uuid, room: Room) {
        if (serverHolder.current() == null) {
            logger.debug("Skipped a table presentation for room {} because the server is not running (step: clearForRoom)", roomId)
            return
        }
        scope.launch(dispatchers.main) {
            if (!ownership.isRoomCurrent(room)) {
                logger.debug("Skipped clearing the table of room {} because the room is no longer current", roomId)
                return@launch
            }
            val location = tableLocationRegistry.get(roomId)?.location
            if (location == null) {
                logger.warn("Skipped clearing the table of room {} because the table location is not recorded", roomId)
                return@launch
            }
            clearStep(roomId, "wall") {
                openingState.clear(roomId)
                openingOperations.invalidate(roomId, matchId = null)
                tileWallPresenter.clear(roomId, location)
            }
            clearStep(roomId, "player-tiles") {
                presentedTables.remove(roomId)
                playerAreaPresenter.clear(roomId, location)
            }
            clearStep(roomId, "table-props") { tablePropPresenter.clear(roomId, location) }
            clearStep(roomId, "round-info") { roundInfoPresenter.clear(roomId, location) }
            clearStep(roomId, "player-info") { playerInfoPresenter.clear(roomId, location) }
        }
    }

    /**
     * 執行回房清桌的一項清除。失敗時記錄警告，不影響其他項。
     *
     * @param roomId 房間所在的場地。
     * @param step 清除項目名稱。
     * @param block 清除工作。
     */
    private inline fun clearStep(roomId: Uuid, step: String, block: () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (cause: Exception) {
            logger.warn("Failed to clear the table of room {} (step: {})", roomId, step, cause)
        }
    }

    /** 座位傳送需要碰觸世界與實體，在主執行緒確認仍是這一場後執行。 */
    override fun publishGameStarted(gameId: Uuid, matchId: Uuid, seatedPlayerIds: List<Uuid>) {
        if (serverHolder.current() == null) return
        ownership.launch(gameId, matchId, "publishGameStarted", blocksTable = false) {
            seatingPresenter.present(gameId, seatedPlayerIds)
            characters.reconcile(gameId)
        }
    }

    /** 局間換位同樣要移動玩家實體，在主執行緒確認仍是這一場後執行。 */
    override fun publishSeatOrderChanged(gameId: Uuid, matchId: Uuid, seatedPlayerIds: List<Uuid>) {
        if (serverHolder.current() == null) return
        ownership.launch(gameId, matchId, "publishSeatOrderChanged", blocksTable = false) {
            seatingPresenter.present(gameId, seatedPlayerIds)
            characters.reconcile(gameId)
        }
    }

    /**
     * 1. 讀取贏家目前的權威手牌（[gameRepository]，唯讀，不寫回 `TableState`），以 `Hand.organize` 算出理牌後的目標順序。
     *    不論贏家是否啟用自動整理手牌都會理牌。
     * 2. 委託 [MahjongPlayerAreaPresenter.presentWinCelebration] 排定重排、（自摸牌單獨倒下、）等待、立牌一起倒下。
     * 3. 把立牌全部倒下完成的絕對 game time 交給 [effectScheduler]，接續排定降臨特效。
     *
     * - 特效打在 [WinCelebrationRequest.winningTileId] 目前所在座標。自摸時它放在手牌右邊的摸牌位，不併入整理後的手牌。
     *   榮和／搶槓時它仍在放銃者的牌河或副露區。不攤牌時它留在原處。
     * - 同一請求包含所有贏家，逐位排定理牌與倒牌，再以最晚的倒牌完成時間排定一次共用特效。
     * - 一炮多響的贏家共用 [WinCelebrationRequest.winningTileId] 指定的和牌張。
     */
    override fun publishWinCelebration(gameId: Uuid, matchId: Uuid, request: WinCelebrationRequest) {
        publish(gameId, matchId, "publishWinCelebration", blocksTable = true) { resolved, state, startAt ->
            runCelebration(gameId, matchId, resolved, state, request, startAt)?.endGameTime
                ?.also { resolved.tableState.extendPresentationUntil(it) }
        }
    }

    /** 通知平台顯示逐位贏家詳情與共用分數排行。 */
    override fun publishWinSettlement(gameId: Uuid, matchId: Uuid, request: WinSettlementPresentationRequest) {
        val identity = resultPublication.capture(gameId, matchId)
        publish(
            gameId = gameId,
            matchId = matchId,
            operation = "publishWinSettlement",
            blocksTable = true,
            onOwned = { ticket, game -> resultPublication.revealWin(identity, ticket, game, request, roundContinues = false) },
        ) { resolved, state, startAt ->
            runSettlement(gameId, resolved, state, request, startAt)?.also { resolved.tableState.extendPresentationUntil(it) }
        }
    }

    /**
     * 一次排定慶祝演出與結算面板，順序由本方法內部保證——兩段在**同一個** coroutine 內依序算完，
     * 第一段的結束時間直接當成第二段的起點，不依賴兩次獨立非同步呼叫的先後順序。
     *
     * 阻塞策略（見 [WinPresentationRequest] KDoc）：
     * - `roundContinues == false`：整段獨佔全桌，維持既有行為。
     * - `roundContinues == true`：只有選出的展示定義要求等待（[WinCelebrationShowcaseDefinition.pausesContinuingRound]）
     *   時，showcase 那一段才延展整桌共用時間軸（暫停玩家／AI／強制自動操作／決策計時器）。一般倒牌特效、
     *   不要求等待的 showcase 與**整個結算面板**都只延展中途胡牌時間軸，不阻塞其他人。
     *
     * `roundContinues == true` 時，整段結束後一律把贏家真實手牌收尾（恢復可見、蓋成牌背）——即使這次
     * 兩個請求都是 null（`NONE` 模式）也一樣，否則已完成玩家的手牌會一直立在桌上。
     */
    override fun publishWinPresentation(gameId: Uuid, matchId: Uuid, request: WinPresentationRequest) {
        // 展示調整必須在 blocksTable 判定之前套用，之後整段流程（阻塞判定、兩條時間軸的切分、收尾恢復可見的範圍）
        // 才會依據同一份請求。
        val effectiveRequest = request.copy(celebration = winCelebrationAdjusters.adjust(gameId, request.celebration))
        val pausesContinuingRound = showcaseScheduler.pausesContinuingRound(effectiveRequest.celebration)
        val blocksTable = !effectiveRequest.roundContinues || pausesContinuingRound
        val identity = resultPublication.capture(gameId, matchId)
        publish(
            gameId = gameId,
            matchId = matchId,
            operation = "publishWinPresentation",
            blocksTable = blocksTable,
            onOwned = { ticket, game -> resultPublication.revealWin(identity, ticket, game, request.settlement, request.roundContinues) },
        ) { resolved, state, startAt ->
            var cursor = startAt
            val celebration = runCelebration(gameId, matchId, resolved, state, effectiveRequest.celebration, cursor)
            celebration?.let { cursor = it.endGameTime }
            val settlementEnd = runSettlement(gameId, resolved, state, effectiveRequest.settlement, cursor)
            settlementEnd?.let { cursor = it }

            if (effectiveRequest.roundContinues) {
                // 只有要求等待的 showcase 才擋住全桌；其餘（含結算面板）走不阻塞的那條時間軸。
                if (pausesContinuingRound) celebration?.showcaseEndGameTime?.let { resolved.tableState.extendPresentationUntil(it) }
                resolved.tableState.extendContinuingWinPresentationUntil(cursor)
                // 這一步同時替所有牽涉到的真實牌建立「動畫不阻塞全桌」lease。lease 涵蓋整段演出（含前面
                // 已經排好的理牌／倒牌動畫），在這裡才套用是安全的：整個 block 在伺服器主執行緒上一次
                // 跑完，而 isBusy 的呼叫端（輸入分派、心跳）也都在同一條執行緒，觀察不到中間狀態。
                restoreAndConcealWinnerHands(resolved, state, effectiveRequest, celebration, cursor)
            } else if (celebration != null || settlementEnd != null) {
                resolved.tableState.extendPresentationUntil(cursor)
            }
            cursor
        }
    }

    /**
     * 在主執行緒確認場地仍是這一場後，以同一份對局的桌況與桌子，從兩條呈現時間軸中較晚的時間銜接演出。
     * 找不到桌子時略過，執行區塊失敗時記錄警告。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 演出所屬場次。
     * @param operation 診斷記錄與忙碌標記使用的操作名稱。
     * @param blocksTable 是否在工作排程至完成期間阻止整桌操作。
     * @param onOwned 確認是這一場之後、解析桌子之前執行，例如揭曉局結算。收到排定時捕捉的桌子來源；排定時沒有有效來源就不執行。
     * @param block 接收桌子情境、確認過的桌況與最早開始時間的呈現工作。回傳值不由此函式使用。
     */
    private fun publish(
        gameId: Uuid,
        matchId: Uuid,
        operation: String,
        blocksTable: Boolean,
        onOwned: (TableStateTicket, Game) -> Unit = { _, _ -> },
        block: (ResolvedTableContext, TableState, Long) -> Long?,
    ) {
        if (serverHolder.current() == null) {
            logger.debug("Skipped a table presentation for game {} because the server is not running (step: {})", gameId, operation)
            return
        }
        val ticket = tableStateDelivery.capture(gameId)
        ownership.launch(gameId, matchId, operation, blocksTable) { game ->
            try {
                ticket?.let { onOwned(it, game) }
                val resolved = resolveTableContext(gameId, operation) ?: return@launch
                val startAt = maxOf(
                    a = resolved.world.gameTime,
                    b = resolved.tableState.presentationBusyUntilGameTime,
                    c = resolved.tableState.continuingWinPresentationBusyUntilGameTime,
                )
                block(resolved, game.tableState, startAt)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (cause: Exception) {
                logger.warn("A table presentation for game {} failed (step: {})", gameId, operation, cause)
            }
        }
    }

    /**
     * 將開局呈現工作排到主執行緒，開始時確認場地仍是這一場的這個開局。
     *
     * - 同批開局已失敗時，不再執行尚未開始的工作。
     * - 取消向外傳遞。其他失敗會清除開局暫存資料，並標記該批開局失敗。
     * - 沒有開局識別碼時，例外直接交給協程處理。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 工作所屬場次。
     * @param openingGeneration 工作所屬的開局世代。
     * @param stage 開局階段名稱，用於失敗診斷。
     * @param openingOperation 所屬開局操作。一般呈現工作可為 null。
     * @param pendingOperation 需要整桌忙碌標記時使用的操作名稱。null 表示不取得標記。
     * @param block 收到確認過的對局，要執行的呈現工作。
     * @return 已建立的協程工作。
     */
    private fun launchOpeningStage(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        stage: String,
        openingOperation: TableOpeningPresentationOperationTracker.Ticket?,
        pendingOperation: String? = null,
        block: suspend (Game) -> Unit,
    ): Job = ownership.launch(gameId, matchId, openingGeneration, pendingOperation ?: stage, blocksTable = pendingOperation != null) { game ->
        try {
            if (!openingOperations.mayRun(openingOperation)) {
                logger.debug(
                    "Opening presentation stage skipped: gameId={} generation={} stage={}",
                    gameId,
                    openingOperation?.generation,
                    stage,
                )
                return@launch
            }
            block(game)
        } catch (cause: CancellationException) {
            throw cause
        } catch (cause: Throwable) {
            if (openingOperation == null) throw cause
            throw openingOperations.fail(openingOperation, stage, cause) { openingState.clear(gameId) }
        }
    }

    /**
     * [runCelebration] 的結果。
     *
     * @property endGameTime 整段慶祝演出的結束時間。
     * @property showcaseEndGameTime 役滿 showcase 的結束時間。沒播 showcase 時為 null。
     * @property showcaseHiddenTileIds 實際交接給 showcase 舞台、因而被設成隱形的真實牌（手牌、副露與和牌張）——
     * 收尾時要恢復可見的就是**這一組**，不能拿手牌全集去猜（沒有展示的贏家不會被碰過）。沒播 showcase
     * 時為空集合。
     */
    private data class CelebrationSegment(
        val endGameTime: Long,
        val showcaseEndGameTime: Long?,
        val showcaseHiddenTileIds: Set<Uuid>,
    )

    /**
     * 依序排定理牌、倒牌、慶祝特效及符合條件的展示。呼叫端負責延展時間軸。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 演出所屬場次。
     * @param resolved 已解析的桌子與世界。
     * @param state 用來取得贏家手牌、牌面與規則的桌況。
     * @param request 贏家、和牌張及展示提示。
     * @param earliestStartGameTime 演出最早可開始的絕對世界遊戲時間。
     * @return 各段結束時間與展示隱藏的牌。贏家座位無效或未取得倒牌結束時間時為 null。
     */
    private fun runCelebration(
        gameId: Uuid,
        matchId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        request: WinCelebrationRequest,
        earliestStartGameTime: Long,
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
                tableLocation = resolved.location,
                tableFacing = resolved.facing,
                seatLayout = MahjongTableSeatLayout.forPlayerCount(state.players.size),
                seatIndex = requestedWinner.seatIndex,
                organizedStandingTileIds = organizedHand.tiles.map { it.id },
                handShift = MahjongPlayerAreaLayout.handShift(
                    tileLayout = tileLayoutFor(state),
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
            val result = playerAreaPresenter.presentWinCelebration(presentation)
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
                targetTileId = request.winningTileId,
                startGameTime = effectStartGameTime,
                endGameTime = effectEndGameTime,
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
            // showcase 會把這些真實牌設成隱形交接給舞台代理（見 WinCelebrationShowcaseScheduler），
            // 收尾時要恢復可見的就是這一組。
            val showcaseHiddenTileIds = if (eligibleWings.isNotEmpty() && winningTile != null) {
                eligibleWings.flatMapTo(mutableSetOf()) { wing -> wing.cards.map { it.tileId } } +
                    request.winningTileId
            } else {
                emptySet()
            }
            val showcaseEnd = if (eligibleWings.isNotEmpty() && winningTile != null) {
                showcaseScheduler.schedule(
                    world = resolved.world,
                    tableId = gameId,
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
                )
            } else {
                null
            }
            tableOverlayCoordinator.hideUntil(
                world = resolved.world,
                tableId = gameId,
                controllerPos = BlockPos(resolved.location.x, resolved.location.y, resolved.location.z),
                gameTime = showcaseEnd ?: effectEndGameTime,
            )
            return CelebrationSegment(
                endGameTime = showcaseEnd ?: effectEndGameTime,
                showcaseEndGameTime = showcaseEnd,
                showcaseHiddenTileIds = if (showcaseEnd != null) showcaseHiddenTileIds else emptySet(),
            )
        }
        return null
    }

    /**
     * 將和牌結算面板排在指定時間之後，牌面資產由傳入桌況查詢。
     *
     * @param gameId 桌子識別碼。
     * @param resolved 已解析的桌子與世界。
     * @param state 用來查詢牌面資產的桌況。
     * @param request 贏家詳情與分數排行。
     * @param earliestStartGameTime 面板最早可開始的絕對世界遊戲時間。
     * @return 面板結束時間。排程器未建立面板時為 null。
     */
    private fun runSettlement(
        gameId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        request: WinSettlementPresentationRequest,
        earliestStartGameTime: Long,
    ): Long? {
        val tileIds = buildSet {
            request.winners.forEach { winner ->
                addAll(winner.standingTileIds)
                winner.melds.forEach { addAll(it.tileIds) }
                winner.winningTileId?.let(::add)
            }
        }
        val assets = tileAssetKeysById(visibilityPolicy.publicTileFaces(state, tileIds), tileAssetRegistry)
        val end = winSettlementScheduler.schedule(
            world = resolved.world,
            tableId = gameId,
            controllerPos = BlockPos(resolved.location.x, resolved.location.y, resolved.location.z),
            placement = MahjongTileTableLayout.showcaseStagePlacement(resolved.location.x, resolved.location.y, resolved.location.z),
            earliestStartGameTime = earliestStartGameTime,
            request = request,
            tileAssetsById = assets,
        )
        return end
    }

    /**
     * 在中途和牌演出結束後，還原展示期間隱藏的真實牌，再將贏家立牌蓋成牌背。
     * 副露與榮和張不隨立牌蓋牌。收尾動畫不阻塞其他玩家，並寫入各牌的持久化動畫佇列。
     *
     * @param resolved 已解析的桌子與世界。
     * @param state 用來取得贏家手牌的桌況。
     * @param request 決定哪些贏家需要收尾的呈現請求。
     * @param celebration 慶祝演出結果。null 表示沒有展示所隱藏的牌。
     * @param endGameTime 開始收尾的絕對世界遊戲時間。
     */
    private fun restoreAndConcealWinnerHands(
        resolved: ResolvedTableContext,
        state: TableState,
        request: WinPresentationRequest,
        celebration: CelebrationSegment?,
        endGameTime: Long,
    ) {
        val plan = WinPresentationCleanupPlan.of(
            winnerHands = request.winnerPlayerIds.mapNotNull { winnerId ->
                state.players.firstOrNull { it.id == winnerId }?.hand
            },
            showcaseHiddenTileIds = celebration?.showcaseHiddenTileIds.orEmpty(),
        )
        // 收尾動畫本身也要算進豁免範圍，否則蓋牌那幾 tick 又會讓整桌忙碌。
        val exemptUntil = endGameTime + MahjongTileTableLayout.WIN_LAYDOWN_DURATION_TICKS
        plan.animatedTileIds.forEach { tileId ->
            resolved.findTile(tileId)?.exemptFromTableBusyUntil(exemptUntil)
        }
        // 先還原可見度再蓋牌：兩者排進同一條佇列，順序不能顛倒。
        plan.restoreVisibleTileIds.forEach { tileId ->
            resolved.findTile(tileId)?.enqueueAll(
                steps = listOf(AnimationStep.WaitUntil(endGameTime), AnimationStep.SetInvisible(false)),
            )
        }
        plan.concealTileIds.forEach { tileId ->
            resolved.findTile(tileId)?.let { tile -> TileAnimationSteps.scheduleConceal(tile, endGameTime) }
        }
    }

    /**
     * 依 UUID 查詢桌子所在世界的牌實體。
     *
     * @param tileId 要查詢的實體識別碼。
     * @return 對應的麻將牌實體。不存在或實體類型不符時為 null。
     */
    private fun ResolvedTableContext.findTile(tileId: Uuid): MahjongTileEntity? = world.getEntity(tileId.toJavaUuid()) as? MahjongTileEntity

    /**
     * 由維度識別碼查詢目前伺服器的世界。
     *
     * @param location 提供維度識別碼的桌子位置。
     * @return 對應世界。識別碼無效、沒有伺服器或世界未載入時為 null。
     */
    private fun resolveWorld(location: TableLocation): ServerLevel? {
        val identifier = ResourceLocation.tryParse(location.dimensionId) ?: return null
        val worldKey = ResourceKey.create(Registries.DIMENSION, identifier)
        return serverHolder.current()?.getLevel(worldKey)
    }

    /**
     * 以不代表任何玩家的公共讀取者查詢牌張公開牌面。同一次描述只解析一次桌況，沒有用到時不解析。
     *
     * @param state 描述桌上物件時的桌況。
     * @return 牌張識別碼到公開牌面的查詢。
     */
    private fun publicTileFaces(state: TableState): TablePropTileFaces {
        val module = moduleRegistry.getModule(state.config)
        val resolved by lazy { module.resolveTileComponents(state, componentRegistry).associateBy { it.area.tile.id } }
        return TablePropTileFaces { tileId -> resolved[tileId]?.faceViewFor(TileReadContext.Public(), module.id, state, componentRegistry) }
    }

    /**
     * 查詢桌況所採用規則的桌面物件描述。
     *
     * @param tableState 決定規則模組的桌況。
     * @return 已登記的描述。規則未登記時為 null。
     */
    private fun describerFor(tableState: TableState): TablePropDescriber? = tablePropDescriberRegistry.find(moduleRegistry.getModule(tableState.config).id)

    /**
     * 查詢桌況所採用規則的桌面牌位配置。
     *
     * @param tableState 決定規則模組的桌況。
     * @return 已登記的配置。規則未登記時為標準配置。
     */
    private fun tileLayoutFor(tableState: TableState): TableTileLayoutProfile = tableTileLayoutProfileRegistry.profileFor(moduleRegistry.getModule(tableState.config).id)

    /**
     * 本局牌牆第一面的墩數，見 [MahjongTileTableLayout.wallStacksPerSide]。
     *
     * @param tableState 本局權威桌況。
     * @return 第一面牌牆的墩數。規則沒有牌牆布局時為 null。
     */
    private fun wallStacksPerSide(tableState: TableState): Int? = MahjongTileTableLayout.wallStacksPerSide(moduleRegistry.getModule(tableState.config), tableState.playerCount)

    /**
     * 牌牆在這一局剩下時間裡可能佔到的範圍，依規則回報的位置建立。
     *
     * @param tableState 本局權威桌況。
     * @return 讓位範圍。規則沒有牌牆布局時為 null。
     */
    private fun roundWallClearance(tableState: TableState): MahjongTableWallClearance? = wallClearance(tableState, roundWallReach(tableState))

    /**
     * 沒有實體牌牆時，開局就公開的牌（例如寶牌指示牌）在翻完手牌後落到桌子中央。砌牌牆時這些牌由牌牆翻開，不經過這裡。
     *
     * @param gameId 桌子識別碼。
     * @param resolved 已解析的桌子與世界。
     * @param arrangement 開局的整桌擺放。
     * @param startGameTime 落下開始的遊戲時間。
     */
    private fun presentCenterRowArrival(
        gameId: Uuid,
        resolved: ResolvedTableContext,
        arrangement: Map<Uuid, ArrangedTile>,
        startGameTime: Long,
    ) {
        arrangement.values.filter { it.row.group == TableTileArrangement.CENTER_ROW_GROUP }.forEachIndexed { index, arranged ->
            val existing = resolved.findTile(arranged.tileId)
            val tile = existing ?: spawnTableTile(spawnGateway, resolved.world, gameId, arranged.tileId, arranged.placement) ?: return@forEachIndexed
            tile.assignToTable(gameId)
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
     * 規則回報牌牆在這一局剩下時間裡可能佔到的位置。
     *
     * @param tableState 本局權威桌況。
     * @return 牌牆可能佔到的位置。規則沒有牌牆布局或不砌牌牆時為空集合。
     */
    private fun roundWallReach(tableState: TableState): Set<TileWallPlacement> = moduleRegistry.getModule(tableState.config).createPhysicalWallLayoutPolicy()?.roundReach(tableState).orEmpty()

    /**
     * 依牌牆位置建立讓位範圍。
     *
     * @param tableState 本局權威桌況，提供牌牆尺寸與桌邊對應。
     * @param placements 要讓開的牌牆位置。
     * @return 讓位範圍。規則沒有牌牆布局時為 null。
     */
    private fun wallClearance(
        tableState: TableState,
        placements: Collection<TileWallPlacement>,
    ): MahjongTableWallClearance? = wallStacksPerSide(tableState)?.let { stacksPerSide ->
        MahjongTileTableLayout.wallClearance(
            sideLayout = wallSideLayout(tableState, tableState.dealerIndex),
            tileLayout = tileLayoutFor(tableState),
            stacksPerSide = stacksPerSide,
            placements = placements,
        )
    }

    /**
     * 取得目前桌面物件占用的座位角落寬度，優先使用同一場最後呈現的桌況。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 查詢者所屬場次。
     * @param tableState 同一場沒有呈現紀錄時，用來查詢規則描述的桌況。
     * @return 以座位為鍵的寬度。
     */
    private fun cornerWidthsBySeat(gameId: Uuid, matchId: Uuid, tableState: TableState): Map<Int, Double> = (presentedTable(gameId, matchId)?.tableState ?: tableState).let { state -> describerFor(state).cornerWidthsBySeat(state) }

    /**
     * 從同一份規則配置與完整玩家名單重建牌牆的桌邊對應。
     *
     * @param state 此局完整權威桌況，只讀取規則配置與座位資料。
     * @param dealerSeatIndex 此次牌牆呈現使用的莊家座位。
     * @return 與砌牆、開門及後續更新共用的桌邊對應。
     */
    private fun wallSideLayout(state: TableState, dealerSeatIndex: Int): MahjongTileWallSideLayout = checkNotNull(
        MahjongTileWallSideLayout.forRule(moduleRegistry.getModule(state.config), state.players.size, dealerSeatIndex),
    ) { "Rule provides no wall layout" }

    /**
     * 在伺服器主執行緒解析位置、世界、水平朝向及對應的麻將桌方塊實體。
     *
     * @param gameId 用來查詢位置並驗證桌子身分的識別碼。
     * @param methodName 寫入診斷記錄的呼叫端名稱。
     * @return 完整的桌子情境。任何必要資料缺失或身分不符時記錄警告並回傳 null。
     */
    private fun resolveTableContext(gameId: Uuid, methodName: String): ResolvedTableContext? {
        val location = tableLocationRegistry.get(gameId)?.location
        if (location == null) {
            logger.warn("Skipped a table presentation for game {} because the table location is not recorded (step: {})", gameId, methodName)
            return null
        }
        val world = resolveWorld(location)
        if (world == null) {
            logger.warn("Skipped a table presentation for game {} because the world of the table at {} is unavailable (step: {})", gameId, location, methodName)
            return null
        }
        val controllerPos = BlockPos(location.x, location.y, location.z)
        val table = MahjongTableLookup.find(world, controllerPos, gameId)
        if (table == null) {
            logger.warn("Skipped a table presentation for game {} because the table at {} is missing or belongs to another game (step: {})", gameId, controllerPos, methodName)
            return null
        }
        return ResolvedTableContext(world, location, table.facing, table.state)
    }

    /**
     * 已確認身分的桌子及其世界位置。
     *
     * @property world 桌子所在世界。
     * @property location 索引中記錄的桌子位置。
     * @property facing 桌子的水平朝向。
     * @property tableState 身分與請求識別碼相符的麻將桌狀態。
     */
    private data class ResolvedTableContext(
        val world: ServerLevel,
        val location: TableLocation,
        val facing: MahjongTableFacing,
        val tableState: MahjongTableControllerState,
    )

    /**
     * 一張桌子最後一次呈現的結果。
     *
     * @property matchId 呈現所屬的場次。
     * @property openingGeneration 呈現所屬的開局世代。
     * @property tableState 呈現的桌況。
     * @property arrangement 依 [tableState] 算出的擺放。還沒有在主執行緒算出時為 null。
     */
    internal data class PresentedTable(
        val matchId: Uuid,
        val openingGeneration: Long,
        val tableState: TableState,
        val arrangement: Map<Uuid, ArrangedTile>?,
    ) {
        /**
         * 這次呈現是否晚於同一場的（[openingGeneration]、[roundSerial]），依開局世代、再依局序比較。
         *
         * @param openingGeneration 要比較的開局世代。
         * @param roundSerial 要比較的局序。
         * @return 這次呈現較晚時為 true。
         */
        fun isLaterThan(openingGeneration: Long, roundSerial: Int): Boolean = this.openingGeneration > openingGeneration ||
            (this.openingGeneration == openingGeneration && tableState.roundSerial > roundSerial)
    }
}

/** 坐在標準座位上的人頭部相對於座位腳底的高度。 */
private const val SEATED_HEAD_HEIGHT: Double = 1.5
