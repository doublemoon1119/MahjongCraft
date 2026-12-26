package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.PagedSettlementPanel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementPage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.PresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.TableContextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.SettlementPageConfirmationDto
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.AABB
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/**
 * 真人玩家都看完結算的一頁時提早換頁。
 *
 * - 只等這一場目前在線上的真人玩家，AI 與旁觀者不算。有人沒有表示看完時照原本的時間換頁；他離線後不再等他。
 * - 換頁是讓面板直接跳到這一頁開始淡出的時刻。桌上已排在後面的演出與整桌的呈現期限提早同樣的時間：之後的結算面板、
 *   牌還沒開始的動作，順序與間隔都不變。
 * - 打牌途中的面板不提早，別人還在打牌。
 *
 * @property tableContexts 查詢牌桌的位置與狀態。
 * @property matchLookup 查詢牌桌目前的對局。
 */
class SettlementPageAdvancer(
    private val tableContexts: TableContextResolver,
    private val matchLookup: PresentationMatchLookup,
) {
    /** 各張桌子目前的結算頁有誰看完了。 */
    private val confirmations = SettlementPageConfirmations()

    /**
     * 記下玩家看完結算的一頁，都看完時換頁。在伺服器主執行緒呼叫。不是這一場的玩家、面板已消失或已換頁時不處理。
     *
     * @param player 看完的玩家。
     * @param confirmation 看完的面板與頁。
     */
    fun confirm(player: ServerPlayer, confirmation: SettlementPageConfirmationDto) {
        val panelId = parseCanonicalUuidOrNull(confirmation.panelId) ?: return
        val panel = player.serverLevel().getEntity(panelId.toJavaUuid()) as? PagedSettlementPanel ?: return
        val tableId = panel.managedTableId ?: return
        val playerId = player.uuid.toKotlinUuid()
        if (playerId !in humansOf(tableId)) return
        if (ticksUntilFadeOut(player.serverLevel(), panel, confirmation.page) == null) return
        forgetFinished(player.server)
        confirmations.confirm(tableId, panelId, confirmation.page, playerId)
        turnIfComplete(player.serverLevel(), tableId, panel, confirmation.page, leaving = null)
    }

    /**
     * 玩家離線後不再等他：其他人都看完的頁馬上換頁。在伺服器主執行緒呼叫。
     *
     * @param server 伺服器。
     * @param playerId 離線的玩家，這時可能還在線上名單中。
     */
    fun playerLeft(server: MinecraftServer, playerId: Uuid) {
        forgetFinished(server)
        confirmations.pending.forEach { pending ->
            val (world, panel) = findPanel(server, pending.panelId) ?: return@forEach
            turnIfComplete(world, pending.tableId, panel, pending.page, leaving = playerId)
        }
    }

    /**
     * 清除已經換頁或面板已消失的記錄。
     *
     * @param server 伺服器。
     */
    private fun forgetFinished(server: MinecraftServer) = confirmations.pending.forEach { pending ->
        val found = findPanel(server, pending.panelId)
        if (found == null || ticksUntilFadeOut(found.first, found.second, pending.page) == null) confirmations.forget(pending.tableId)
    }

    /**
     * 在線上的真人玩家都看完這一頁時換頁。
     *
     * @param world 面板所在的世界。
     * @param tableId 牌桌。
     * @param panel 目前的面板。
     * @param page 第幾頁。
     * @param leaving 正在離線的玩家，不等他。沒有時為 null。
     */
    private fun turnIfComplete(world: ServerLevel, tableId: Uuid, panel: PagedSettlementPanel, page: Int, leaving: Uuid?) {
        val ticks = ticksUntilFadeOut(world, panel, page) ?: return
        val online = humansOf(tableId).filterTo(mutableSetOf()) { it != leaving && world.server.playerList.getPlayer(it.toJavaUuid()) != null }
        if (!confirmations.isComplete(tableId, online)) return
        confirmations.forget(tableId)
        advance(world, tableId, panel, ticks)
    }

    /**
     * 牌桌這一場的真人玩家。
     *
     * @param tableId 牌桌。
     * @return 真人玩家。沒有對局時為空。
     */
    private fun humansOf(tableId: Uuid): Set<Uuid> {
        val game = matchLookup.currentGame(tableId) ?: return emptySet()
        return game.tableState.players.map { it.id }.filterNot(game::isAi).toSet()
    }

    /**
     * 面板正顯示的這一頁還有多久開始淡出。
     *
     * @param world 面板所在的世界。
     * @param panel 面板。
     * @param page 第幾頁。
     * @return 剩下的 tick 數。已經換到別頁或已開始淡出時為 null。
     */
    private fun ticksUntilFadeOut(world: ServerLevel, panel: PagedSettlementPanel, page: Int): Long? {
        val elapsed = world.gameTime - panel.startGameTime
        val shown = SettlementPage.shownAt(panel.pages(), elapsed.toDouble())?.takeIf { it.index == page } ?: return null
        return (shown.fadeOutTick - elapsed).takeIf { it > 0L }
    }

    /**
     * 找出面板與它所在的世界。
     *
     * @param server 伺服器。
     * @param panelId 面板。
     * @return 世界與面板。面板已消失時為 null。
     */
    private fun findPanel(server: MinecraftServer, panelId: Uuid): Pair<ServerLevel, PagedSettlementPanel>? = server.allLevels.firstNotNullOfOrNull { world ->
        (world.getEntity(panelId.toJavaUuid()) as? PagedSettlementPanel)?.let { world to it }
    }

    /**
     * 讓牌桌上目前與之後的結算提早 [ticks]。
     *
     * @param world 面板所在的世界。
     * @param tableId 牌桌。
     * @param panel 目前的面板。
     * @param ticks 提早多少 tick。
     */
    private fun advance(world: ServerLevel, tableId: Uuid, panel: PagedSettlementPanel, ticks: Long) {
        val context = tableContexts.resolve(world.server, tableId, "advanceSettlementPage")?.takeIf { it.world === world } ?: return
        // 整桌沒有在等這個面板，就是打牌途中的面板。
        if (context.tableState.presentationBusyUntilGameTime < panel.endGameTime) return
        val area = AABB(BlockPos(context.location.x, context.location.y, context.location.z)).inflate(SEARCH_RADIUS)
        world.getEntitiesOfClass(Entity::class.java, area).forEach { entity ->
            when (entity) {
                is PagedSettlementPanel -> if (entity.managedTableId == tableId && entity.pages().isNotEmpty()) entity.bringForward(ticks)
                is MahjongTileEntity -> if (entity.managedTableId == tableId) entity.bringQueueForward(ticks)
            }
        }
        context.tableState.bringPresentationsForward(world.gameTime, ticks)
    }

    private companion object {
        /** 找牌桌上的面板與牌的範圍半徑。 */
        const val SEARCH_RADIUS = 8.0
    }
}
