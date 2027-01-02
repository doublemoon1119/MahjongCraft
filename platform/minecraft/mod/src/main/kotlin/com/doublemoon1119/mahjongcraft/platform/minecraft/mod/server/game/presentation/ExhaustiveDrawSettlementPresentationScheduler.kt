package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawHandDisclosure
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.ExhaustiveDrawSettlementPlayerSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.ExhaustiveDrawSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementPaymentReasonSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action.TileEntityLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay.PersistentTableOverlayCoordinator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile.TileAnimationSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.HandRevealSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import kotlin.uuid.Uuid

/**
 * 統一流局結算舞台的生成與 round-info visibility lease 交接。
 *
 * @property overlays 管理桌面 overlay 的暫時隱藏。
 * @property spawnGateway 生成並追蹤舞台 entity。
 */
class ExhaustiveDrawSettlementPresentationScheduler(
    private val overlays: PersistentTableOverlayCoordinator,
    private val spawnGateway: EntitySpawnGateway,
) {
    /** 記錄手牌 entity 找不到的 logger。 */
    private val logger = mahjongCraftLogger(ExhaustiveDrawSettlementPresentationScheduler::class)

    /**
     * 成功生成時回傳固定結束時間。失敗則不隱藏 round info。手牌 entity 找不到的牌不播放動畫，並記錄一筆警告列出各座位缺少的牌。
     *
     * @param world 生成舞台與查找牌 entity 的世界。
     * @param tableId 對局所在牌桌識別碼。
     * @param matchId 演出所屬的場次。只隱藏這一場的桌上資訊。
     * @param tiles 依牌識別碼找桌上的牌實體。
     * @param presentationKey 舞台所屬的表演識別碼，見 [ActiveTablePresentations]。
     * @param controllerPos 牌桌 controller 方塊位置。
     * @param tableFacing 牌桌朝向。
     * @param tileLayout 該規則的桌面牌位配置。
     * @param placement 舞台的世界位置與朝向。
     * @param request 流局結算顯示資料。
     * @param waitingTileAssetsBySeat 各座位聽牌等待牌的素材 key。
     * @param revealedTileAssetsById 可公開牌張識別碼到素材 key 的對應。
     * @param handShiftsBySeat 各座位立牌整排往玩家左手邊平移的距離（負值往右手邊）。
     * @param earliestStartGameTime 舞台最早可開始的絕對 game time，例如等前面的胡牌結算面板結束。
     * @return 舞台固定結束的絕對 game time。未能生成時為 null。
     */
    fun schedule(
        world: ServerLevel,
        tableId: Uuid,
        matchId: Uuid,
        tiles: TileEntityLookup,
        presentationKey: Uuid,
        controllerPos: BlockPos,
        tableFacing: MahjongTableFacing,
        tileLayout: TableTileLayoutProfile,
        placement: MahjongTileWallPlacement,
        request: ExhaustiveDrawSettlementPresentationRequest,
        waitingTileAssetsBySeat: Map<Int, List<String>>,
        revealedTileAssetsById: Map<Uuid, String>,
        handShiftsBySeat: Map<Int, Double>,
        earliestStartGameTime: Long,
    ): Long? {
        val startGameTime = maxOf(world.gameTime, earliestStartGameTime)
        val playerSnapshots = request.players.map { player ->
            val ranking = player.ranking
            ExhaustiveDrawSettlementPlayerSnapshot(
                playerId = ranking.playerId.toString(),
                seatIndex = ranking.seatIndex,
                wind = player.seatWind.name,
                isAi = ranking.isAi,
                previousScore = ranking.previousScore,
                currentScore = ranking.currentScore,
                previousRank = ranking.previousRank,
                currentRank = ranking.currentRank,
                statusId = player.statusId,
                revealedHandTileIds = player.revealedHandTileIds.map(Uuid::toString),
                revealedHandAssetKeys = player.revealedHandTileIds.mapNotNull(revealedTileAssetsById::get),
                waitingTileAssetKeys = waitingTileAssetsBySeat[ranking.seatIndex].orEmpty(),
                paymentReasons = player.paymentReasons.map { SettlementPaymentReasonSnapshot(it.reasonId, it.amount) },
            )
        }
        val stage = ExhaustiveDrawSettlementPresentationEntity(type = ModEntities.exhaustiveDrawSettlementPresentation, world = world).apply {
            bindPresentation(presentationKey)
            configure(
                tableId = tableId,
                startGameTime = startGameTime,
                reasonId = request.reasonId,
                players = playerSnapshots,
                afterWins = request.afterWins,
            )
            placeAt(placement.x, placement.y + ExhaustiveDrawSettlementPresentationEntity.STAGE_HEIGHT_ABOVE_TABLE, placement.z, placement.yaw, 0f)
        }
        if (!spawnGateway.spawn(world, stage, "exhaustive-draw-settlement", tableId)) return null
        val endGameTime = startGameTime + ExhaustiveDrawSettlementPresentationEntity.durationTicks(playerSnapshots)
        val missingBySeat = mutableMapOf<Int, MutableList<Uuid>>()
        request.players.forEach { player ->
            val handTileIds = player.handTileIds.distinct()
            val drawnTileId = player.drawnTileId
            val revealsHand = player.handDisclosure != ExhaustiveDrawHandDisclosure.CONCEALED
            val handShift = handShiftsBySeat[player.ranking.seatIndex] ?: 0.0
            val tileIds = handTileIds + listOfNotNull(drawnTileId)
            val presentedTiles = mutableListOf<MahjongTileEntity>()
            tileIds.forEachIndexed { orderIndex, tileId ->
                val tile = tiles.find(tileId)
                if (tile == null) {
                    missingBySeat.getOrPut(player.ranking.seatIndex, ::mutableListOf) += tileId
                    return@forEachIndexed
                }
                // 只有要公開的立牌依規則牌序重排；蓋起來的手牌與摸牌位上的牌都在原地倒下或蓋下。
                if (revealsHand && tileId != drawnTileId) {
                    val sortedPlacement = MahjongTileTableLayout.handPlacement(
                        controllerX = controllerPos.x,
                        controllerY = controllerPos.y,
                        controllerZ = controllerPos.z,
                        tableFacing = tableFacing,
                        seatLayout = MahjongTableSeatLayout.forPlayerCount(request.players.size),
                        tileLayout = tileLayout,
                        seatIndex = player.ranking.seatIndex,
                        handSize = handTileIds.size,
                        tileIndex = handTileIds.size - 1 - orderIndex,
                        handShift = handShift,
                    )
                    TileAnimationSteps.scheduleInstantReorder(tile, sortedPlacement, startGameTime + HandRevealSteps.DRAW_REORDER_TICK)
                }
                if (!revealsHand) {
                    TileAnimationSteps.scheduleConceal(
                        tile = tile,
                        startGameTime = startGameTime + HandRevealSteps.DRAW_REVEAL_TICK,
                        playGroupSound = orderIndex == tileIds.size / 2,
                    )
                }
                presentedTiles += tile
            }
            if (revealsHand) TileAnimationSteps.scheduleGroupLaydown(presentedTiles, startGameTime + HandRevealSteps.DRAW_REVEAL_TICK)
        }
        missingPresentationTilesText(missingBySeat)?.let { missing ->
            logger.warn("Exhaustive draw settlement on table {} skips hand tiles whose entities are missing ({})", tableId, missing)
        }
        overlays.hideUntilRemoved(world, tableId, matchId, controllerPos)
        return endGameTime
    }
}
