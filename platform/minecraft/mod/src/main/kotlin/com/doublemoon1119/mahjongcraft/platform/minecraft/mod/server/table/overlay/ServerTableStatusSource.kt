package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay

import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.TableStatusSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.PresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentedTables
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.EntityTablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileArrangement
import kotlin.uuid.Uuid

/**
 * 以已提交的桌況與桌上實際的呈現提供面板的即時資料。
 *
 * @property matches 查詢場地目前的對局。
 * @property offlinePause 對局是否因為全員離線而暫停。
 * @property presentedTables 各桌最後一次呈現的擺放，從中找出排在桌子中央的牌。
 * @property props 桌上的規則物件，從中找出放在桌子中央的物件。
 */
class ServerTableStatusSource(
    private val matches: PresentationMatchLookup,
    private val offlinePause: OfflineMatchPause,
    private val presentedTables: PresentedTables,
    private val props: EntityTablePropPresenter,
) : TableStatusSource {
    override fun isTurnOf(tableId: Uuid, matchId: Uuid, seat: Int): Boolean {
        val game = matches.currentGame(tableId)?.takeIf { it.matchId == matchId } ?: return false
        return TableStatusContent.activeSeatOf(game.tableState) == seat && !offlinePause.isPaused(tableId)
    }

    override fun centerEntities(tableId: Uuid, matchId: Uuid): Map<String, Uuid> {
        val tiles = presentedTables.ofMatch(tableId, matchId)?.arrangement.orEmpty().values
            .filter { it.row.group == TableTileArrangement.CENTER_ROW_GROUP }
            .associate { "tile:${it.tileId}" to ManagedTileEntityIds.entityId(matchId, it.tileId) }
        return tiles + props.centerEntities(tableId, matchId).mapKeys { (placementId, _) -> "prop:$placementId" }
    }
}
