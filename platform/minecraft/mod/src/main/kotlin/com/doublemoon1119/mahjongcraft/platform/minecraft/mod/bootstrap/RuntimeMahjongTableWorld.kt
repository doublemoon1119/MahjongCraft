package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.v0.MahjongTableWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.v0.MahjongTables
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.LocatedMahjongTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.TableControllerRef
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid

/**
 * 以存檔執行環境提供 [MahjongTables] 需要的麻將桌服務。
 *
 * @property runtime 存檔的執行環境。
 */
internal class RuntimeMahjongTableWorld(private val runtime: WorldRuntime) : MahjongTableWorld {
    override val stoppingWithAuthority: Boolean
        get() = runtime.admission == WorldAdmission.STOPPING && runtime.authorityLoaded

    override fun admits(kind: WorldEntryKind): Boolean = runtime.admits(kind)

    override fun openRoomScreen(level: ServerLevel, table: LocatedMahjongTable, player: ServerPlayer) {
        runtime.services.tableLocationValidation.ensureRegistered(level, table)
        runtime.services.roomService.openRoomScreen(table, player)
    }

    override fun clearReplacedTable(level: ServerLevel, tableId: Uuid, pos: BlockPos) {
        runtime.services.replacedTableWorldCleanup.clear(level, tableId, pos)
    }

    override fun onTableReplaced(level: ServerLevel, table: TableControllerRef) {
        runtime.services.tableLifecycle.onBlockReplaced(level, table)
    }
}
