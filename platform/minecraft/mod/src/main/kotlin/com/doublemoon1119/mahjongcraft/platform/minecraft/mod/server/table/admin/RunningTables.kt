package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.admin

import com.doublemoon1119.mahjongcraft.flow.server.session.ServerSessionAuthority
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry

/**
 * 查詢這個存檔所有正在進行對局的麻將桌，不需要載入桌子所在的區塊。
 *
 * @param authority 這個世界 session 的權威狀態、對局、房間與玩家佔用關係，全部屬於同一個 session。
 * @property locations 牌桌最後已知的位置。
 */
class RunningTables(
    authority: ServerSessionAuthority,
    private val locations: TableLocationRegistry,
) {
    /** [authority] 的對局倉庫。 */
    private val gameRepository = authority.games

    /**
     * 列出還沒結束的對局。
     *
     * @return 依指令使用的文字排序的牌桌。
     */
    suspend fun list(): List<RunningTable> = gameRepository.getAllGameIds()
        .mapNotNull { tableId -> gameRepository.getGame(tableId) }
        .filterNot { it.isMatchOver }
        .map { game ->
            val location = locations.get(game.id)?.location
            RunningTable(token = runningTableToken(game.id, location), location = location, game = game)
        }
        .sortedBy(RunningTable::token)
}
