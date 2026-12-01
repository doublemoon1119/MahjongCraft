@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionResult
import net.minecraft.world.level.block.Blocks
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證伺服器沒有開啟中的存檔時，桌子的回呼不做事。 */
class MahjongTablesTest {
    /**
     * 已初始化但沒有開啟中的存檔時，右鍵回傳 [InteractionResult.PASS]，也不檢查方塊。
     *
     * 被右鍵的是一般石頭：若先檢查方塊，會因為不是桌子而回傳失敗。
     */
    @Test
    fun `interaction passes when no world is open`() {
        val asked = mutableListOf<ServerLevel>()
        MahjongTables.install { level -> null.also { asked += level } }
        val level = WorldRuntimeTestSupport.allocate(ServerLevel::class.java)
        val player = WorldRuntimeTestSupport.allocate(ServerPlayer::class.java)

        val result = MahjongTables.interact(world = level, pos = BlockPos.ZERO, state = Blocks.STONE.defaultBlockState(), player = player)

        assertEquals(InteractionResult.PASS, result)
        assertEquals(listOf(level), asked)
    }

    /**
     * 已初始化但沒有開啟中的存檔時，移除控制方塊不做事。
     *
     * 世界是空的物件：若先找控制點的方塊實體，讀取世界時會失敗。
     */
    @Test
    fun `controller removal does nothing when no world is open`() {
        val asked = mutableListOf<ServerLevel>()
        MahjongTables.install { level -> null.also { asked += level } }
        val level = WorldRuntimeTestSupport.allocate(ServerLevel::class.java)

        MahjongTables.onControllerRemoved(world = level, controllerPos = BlockPos.ZERO)

        assertEquals(listOf(level), asked)
    }
}
