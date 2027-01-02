package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.ShowcaseCardSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.ShowcaseSoundSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.ShowcaseWingSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.ShowcaseWinningTileSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationShowcaseEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action.TileEntityLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay.PersistentTableOverlayCoordinator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.showcase.WinCelebrationShowcaseRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.UNKNOWN_TILE_ASSET_KEY
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.winningHandFaceDownIndices
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongMeldTileGroup
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import kotlin.random.Random
import kotlin.uuid.Uuid

/**
 * 胡牌加碼 showcase 舞台的生成與真實牌／局況顯示交接服務。
 *
 * @property showcaseRegistry 依贏家提供的 cue 選取展示定義。
 * @property overlays 管理桌面局況顯示的暫時隱藏。
 * @property spawnGateway 生成並追蹤 showcase 舞台 entity。
 */
class WinCelebrationShowcaseScheduler(
    private val showcaseRegistry: WinCelebrationShowcaseRegistry,
    private val overlays: PersistentTableOverlayCoordinator,
    private val spawnGateway: EntitySpawnGateway,
) {
    /** 記錄未知 showcase cue 的 logger。 */
    private val logger = mahjongCraftLogger(WinCelebrationShowcaseScheduler::class)

    /** 已記錄過警告的未知 cue 組合，避免重複警告。 */
    private val warnedUnknownCues = mutableSetOf<String>()

    /**
     * 排程用的單一贏家翼。
     *
     * @property seatIndex 贏家座位。
     * @property cueIds 規則給的展示理由。由 [WinCelebrationShowcaseRegistry.select] 挑出要播放的定義。
     * @property cards 展示用的牌，依編隊順序排列：手牌在前，之後依序為各組副露。不含和牌張。
     * @property standYaw 起飛前站起來後的朝向，即贏家座位的正面朝向。
     */
    data class Wing(
        val seatIndex: Int,
        val cueIds: List<String>,
        val cards: List<Card>,
        val standYaw: Float,
    )

    /**
     * 翼中的一張牌。
     *
     * @property tileId 桌上的真實牌。
     * @property assetKey 牌面素材。蓋著的牌為未知牌，不帶牌面。
     * @property group 所屬的組：`0` 為手牌，之後依序為各組副露。
     * @property backAppearanceId 蓋著的牌要畫的牌背外觀，例如暗槓兩端。露出牌面時為 null。
     */
    data class Card(
        val tileId: Uuid,
        val assetKey: String,
        val group: Int = 0,
        val backAppearanceId: String? = null,
    )

    /**
     * [cueIds] 是否選得出已登記的展示定義。選不出時這位贏家不播放展示，並對同一組理由記錄一次警告。
     *
     * @param cueIds 規則給這位贏家的展示理由。
     * @return 可以播放展示時為 `true`。
     */
    fun hasShowcase(cueIds: List<String>): Boolean {
        if (cueIds.isEmpty()) return false
        val found = showcaseRegistry.select(cueIds) != null
        if (!found && warnedUnknownCues.add(cueIds.toString())) {
            logger.warn("Unknown win celebration showcase cues {}; skipping the showcase", cueIds)
        }
        return found
    }

    /**
     * 本局在胡牌後繼續時，[celebration] 的 showcase 是否要讓仍在本局中的玩家等它播完。
     *
     * @param celebration 這次胡牌的展示請求。
     * @return 見 [WinCelebrationShowcaseRegistry.pausesContinuingRound]。
     */
    fun pausesContinuingRound(celebration: WinCelebrationRequest): Boolean = showcaseRegistry.pausesContinuingRound(celebration.winners.map { it.cueIds })

    /**
     * 生成共享舞台。生成成功後立刻隱藏局況顯示到舞台結束，再讓真實牌在 stage 起點交接為隱形；
     * 之後的回呼或交接丟錯時，舞台與局況顯示的隱藏都已生效，畫面不會同時出現兩者。
     *
     * [wings] 只能包含 [hasShowcase] 為 `true` 的贏家。找不到和牌張、或有贏家一張牌都找不到時不播放。
     * 有牌找不到時記錄一筆警告，列出各座位缺少的牌。
     *
     * @param world 生成舞台與查找真實牌 entity 的世界。
     * @param tableId 對局所在牌桌識別碼。
     * @param matchId 演出所屬的場次。只隱藏這一場的桌上資訊。
     * @param tiles 依牌識別碼找桌上的牌實體。
     * @param presentationKey 舞台所屬的表演識別碼，見 [ActiveTablePresentations]。
     * @param controllerPos 牌桌 controller 方塊位置。
     * @param stagePlacement showcase 舞台位置與朝向。
     * @param startGameTime 展示時間軸的絕對起始 game time。
     * @param winningTileId 真實胡牌張識別碼。
     * @param winningTileAssetKey 胡牌張在舞台中的牌面素材 key。
     * @param wings 需播放展示的贏家翼。
     * @param onStageSpawned 舞台生成並隱藏局況顯示之後、交接任何真實牌之前立即呼叫，收到舞台結束時間。
     * @param onTileHidden 每張真實牌排入隱形之後立即呼叫，收到牌的識別碼與排入的隱形步驟。這個步驟物件可交給
     *   [MahjongTileEntity.removeQueuedStep] 精準移除。
     * @return 舞台固定結束的絕對 game time。無法播放或生成時為 null。
     */
    fun schedule(
        world: ServerLevel,
        tableId: Uuid,
        matchId: Uuid,
        tiles: TileEntityLookup,
        presentationKey: Uuid,
        controllerPos: BlockPos,
        stagePlacement: MahjongTileWallPlacement,
        startGameTime: Long,
        winningTileId: Uuid,
        winningTileAssetKey: String,
        wings: List<Wing>,
        onStageSpawned: (endGameTime: Long) -> Unit = {},
        onTileHidden: (tileId: Uuid, hideStep: AnimationStep.SetInvisible) -> Unit = { _, _ -> },
    ): Long? {
        if (wings.isEmpty()) return null
        val definitions = wings.map { wing ->
            requireNotNull(showcaseRegistry.select(wing.cueIds)) { "Showcase wing has no registered definition: ${wing.cueIds}" }
        }
        val showcaseDurationTicks = definitions.maxOf { it.showcaseDurationTicks }
        val endGameTime = startGameTime + WinCelebrationShowcaseEntity.totalDurationTicks(showcaseDurationTicks)
        val winningTile = tiles.find(winningTileId)
        if (winningTile == null) {
            logger.warn("Win celebration showcase cancelled on table {}: winning tile entity {} is missing", tableId, winningTileId)
            return null
        }
        // 理牌的定位可能在同一刻才排入佇列，起點採用排定後的位置，展示接手時牌的順序才不會變。
        val winningTilePlacement = winningTile.queuedPlacement
        val winningTileSnapshot = ShowcaseWinningTileSnapshot(
            assetKey = winningTileAssetKey,
            startOffsetX = winningTilePlacement.x - stagePlacement.x,
            startOffsetY = winningTilePlacement.y - stagePlacement.y,
            startOffsetZ = winningTilePlacement.z - stagePlacement.z,
            startYaw = winningTilePlacement.yaw,
        )
        val missingBySeat = mutableMapOf<Int, MutableList<Uuid>>()
        val snapshots = wings.mapIndexed { wingIndex, wing ->
            ShowcaseWingSnapshot(
                seatIndex = wing.seatIndex,
                cueKey = definitions[wingIndex].cueKey,
                cards = wing.cards.mapIndexedNotNull { order, card ->
                    val tile = tiles.find(card.tileId)
                    if (tile == null) {
                        missingBySeat.getOrPut(wing.seatIndex, ::mutableListOf) += card.tileId
                        return@mapIndexedNotNull null
                    }
                    val placement = tile.queuedPlacement
                    ShowcaseCardSnapshot(
                        wingIndex = wingIndex,
                        order = order,
                        assetKey = card.assetKey,
                        startOffsetX = placement.x - stagePlacement.x,
                        startOffsetY = placement.y - stagePlacement.y,
                        startOffsetZ = placement.z - stagePlacement.z,
                        startYaw = placement.yaw,
                        group = card.group,
                        standYaw = wing.standYaw,
                        backAppearanceId = card.backAppearanceId,
                    )
                },
            )
        }
        val cancelled = snapshots.any { it.cards.isEmpty() }
        missingPresentationTilesText(missingBySeat)?.let { missing ->
            if (cancelled) {
                logger.warn("Win celebration showcase cancelled on table {}: a winner has no tile entities left ({})", tableId, missing)
            } else {
                logger.warn("Win celebration showcase on table {} skips tiles whose entities are missing ({})", tableId, missing)
            }
        }
        if (cancelled) return null
        val extraSounds = definitions
            .flatMap { it.extraSounds }
            .distinct()
            .map { ShowcaseSoundSnapshot(it.soundId, it.tickOffset, it.volume, it.pitch) }
        val stage = WinCelebrationShowcaseEntity(type = ModEntities.winCelebrationShowcase, world = world).apply {
            bindPresentation(presentationKey)
            configure(tableId, startGameTime, endGameTime, Random.nextLong(), winningTile.tileScale, winningTileSnapshot, snapshots, extraSounds)
            placeAt(stagePlacement.x, stagePlacement.y, stagePlacement.z, stagePlacement.yaw, 0.0f)
        }
        if (!spawnGateway.spawn(world, stage, "win-celebration-showcase", tableId)) return null
        overlays.hideUntil(world, tableId, matchId, controllerPos, endGameTime)
        onStageSpawned(endGameTime)

        wings.flatMap { it.cards }.map { it.tileId }.plus(winningTileId).distinct().forEach { tileId ->
            val tile = tiles.find(tileId) ?: return@forEach
            // 每張牌各自一個步驟物件，收尾失敗時才能只移除這次排入的隱形。
            val hideStep = AnimationStep.SetInvisible(true)
            tile.enqueueAll(steps = listOf(AnimationStep.WaitUntil(startGameTime), hideStep))
            onTileHidden(tileId, hideStep)
        }
        return endGameTime
    }
}

/**
 * 依結算面板的手牌排法排出一翼的牌：手牌在前，之後依鳴牌順序接上各組副露。副露依呈現資料的朝下牌張露出牌背。
 *
 * @param standingTileIds 已排好序的手牌，不含和牌張。
 * @param melds 依鳴牌順序的副露，每組的牌已依面板順序排列。
 * @param assetKeyOf 取得牌面素材。取不到的牌不列入。
 * @param backAppearanceOf 依牌面素材取得蓋著時要畫的牌背外觀 ID。
 * @return 依編隊順序排列的牌。蓋著的牌只帶牌背，不帶牌面。
 */
fun showcaseWingCards(
    standingTileIds: List<Uuid>,
    melds: List<MahjongMeldTileGroup>,
    assetKeyOf: (Uuid) -> String?,
    backAppearanceOf: (String) -> String,
): List<WinCelebrationShowcaseScheduler.Card> {
    val hand = standingTileIds.mapNotNull { id -> assetKeyOf(id)?.let { WinCelebrationShowcaseScheduler.Card(tileId = id, assetKey = it) } }
    val meldCards = melds.flatMapIndexed { meldIndex, meld ->
        val visibleTiles = meld.tileIds.filter { assetKeyOf(it) != null }
        val faceDown = winningHandFaceDownIndices(visibleTiles, meld.faceDownTileIds)
        visibleTiles.mapIndexedNotNull { index, id ->
            assetKeyOf(id)?.let { asset ->
                if (index in faceDown) {
                    WinCelebrationShowcaseScheduler.Card(
                        tileId = id,
                        assetKey = UNKNOWN_TILE_ASSET_KEY,
                        group = meldIndex + 1,
                        backAppearanceId = backAppearanceOf(asset),
                    )
                } else {
                    WinCelebrationShowcaseScheduler.Card(tileId = id, assetKey = asset, group = meldIndex + 1)
                }
            }
        }
    }
    return hand + meldCards
}
