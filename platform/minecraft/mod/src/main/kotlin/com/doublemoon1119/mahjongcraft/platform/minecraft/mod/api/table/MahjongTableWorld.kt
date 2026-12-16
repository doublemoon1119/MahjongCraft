package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.LocatedMahjongTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location.TableControllerRef
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid

/** [MahjongTables] 需要的、一個開啟中存檔的麻將桌服務。 */
internal interface MahjongTableWorld {
    /** 存檔是否已開始停止、而且已載入權威狀態。 */
    val stoppingWithAuthority: Boolean

    /**
     * 判斷存檔目前是否收某一種入口。
     *
     * @param kind 入口種類。
     * @return 收這種入口時為 true。
     */
    fun admits(kind: WorldEntryKind): Boolean

    /**
     * 確認麻將桌已登記位置，並為玩家開啟房間畫面。
     *
     * @param level 麻將桌所在的世界。
     * @param table 麻將桌的控制點。
     * @param player 互動的玩家。
     */
    fun openRoomScreen(level: ServerLevel, table: LocatedMahjongTable, player: ServerPlayer)

    /**
     * 清除存檔停止期間被取代的麻將桌留在世界中的實體。
     *
     * @param level 麻將桌所在的世界。
     * @param tableId 麻將桌。
     * @param pos 控制點位置。
     */
    fun clearReplacedTable(level: ServerLevel, tableId: Uuid, pos: BlockPos)

    /**
     * 通知麻將桌的控制點方塊被取代。
     *
     * @param level 麻將桌所在的世界。
     * @param table 麻將桌的控制點。
     */
    fun onTableReplaced(level: ServerLevel, table: TableControllerRef)
}
