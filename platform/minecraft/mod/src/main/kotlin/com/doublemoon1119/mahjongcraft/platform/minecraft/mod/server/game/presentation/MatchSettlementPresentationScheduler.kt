package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.MatchSettlementPlayerSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.MatchSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay.PersistentTableOverlayCoordinator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.MatchSettlementPresentationTemplateRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import kotlin.uuid.Uuid

/**
 * 終局排行舞台的生成與 round-info visibility lease 交接。
 *
 * @property templateRegistry 依規則模組尋找排行舞台版型。
 * @property overlays 管理桌面 overlay 的暫時隱藏。
 * @property spawnGateway 生成並追蹤舞台 entity。
 */
class MatchSettlementPresentationScheduler(
    private val templateRegistry: MatchSettlementPresentationTemplateRegistry,
    private val overlays: PersistentTableOverlayCoordinator,
    private val spawnGateway: EntitySpawnGateway,
) {
    /** 記錄缺少規則專屬排行版型的 logger。 */
    private val logger = mahjongCraftLogger(MatchSettlementPresentationScheduler::class)

    /** 已記錄過缺少版型警告的規則模組識別碼，避免每次結算重複警告。 */
    private val warnedRuleModuleIds = mutableSetOf<String>()

    /**
     * 成功生成時回傳固定結束時間。失敗則不隱藏 round info。
     *
     * @param world 生成舞台的世界。
     * @param tableId 對局所在牌桌識別碼。
     * @param matchId 演出所屬的場次。只隱藏這一場的桌上資訊。
     * @param presentationKey 舞台所屬的表演識別碼，見 [ActiveTablePresentations]。
     * @param controllerPos 牌桌 controller 方塊位置。
     * @param placement 舞台的世界位置與朝向。
     * @param earliestStartGameTime 舞台可開始的最早絕對 game time。
     * @param request 終局排行舞台顯示資料。
     * @return 舞台固定結束的絕對 game time。找不到版型或未能生成時為 null。
     */
    fun schedule(
        world: ServerLevel,
        tableId: Uuid,
        matchId: Uuid,
        presentationKey: Uuid,
        controllerPos: BlockPos,
        placement: MahjongTileWallPlacement,
        earliestStartGameTime: Long,
        request: MatchSettlementPresentationRequest,
    ): Long? {
        val template = templateRegistry.findForRule(request.ruleModuleId) ?: run {
            if (warnedRuleModuleIds.add(request.ruleModuleId)) {
                logger.warn("No match settlement template for rule module: {}", request.ruleModuleId)
            }
            return null
        }
        val startGameTime = maxOf(world.gameTime, earliestStartGameTime)
        val snapshots = request.players.map { player ->
            MatchSettlementPlayerSnapshot(
                playerId = player.playerId.toString(),
                seatIndex = player.seatIndex,
                isAi = player.isAi,
                initialSeatIndex = player.initialSeatIndex,
                finalScore = player.finalScore,
                finalRank = player.finalRank,
            )
        }
        val stage = MatchSettlementPresentationEntity(type = ModEntities.matchSettlementPresentation, world = world).apply {
            bindPresentation(presentationKey)
            configure(tableId, startGameTime, snapshots, template)
            placeAt(placement.x, placement.y + STAGE_HEIGHT_OFFSET, placement.z, placement.yaw, 0f)
        }
        if (!spawnGateway.spawn(world, stage, "match-settlement", tableId)) return null
        val endGameTime = stage.endGameTime
        overlays.hideUntilRemoved(world, tableId, matchId, controllerPos)
        return endGameTime
    }

    private companion object {
        const val STAGE_HEIGHT_OFFSET = 1.6
    }
}
