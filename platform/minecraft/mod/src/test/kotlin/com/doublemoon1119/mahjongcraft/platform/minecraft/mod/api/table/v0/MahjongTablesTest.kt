package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap.RuntimeMahjongTableWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldAdmission
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionResult
import net.minecraft.world.level.block.Blocks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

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

    /**
     * 移除控制方塊時，存檔不是就緒的階段只有「停止中而且權威資料已載入」會去找控制點。這裡只辨識有沒有讀取世界
     * （世界是空的物件，讀取就會失敗），停止分支的實際清除由遊戲內自動測試確認：
     *
     * - 還沒就緒、停止中但這次的權威資料沒有載入成功、已經清理：略過，不讀世界。
     * - 停止中而且權威資料已載入：讀取世界找控制點。
     */
    @Test
    fun `controller removal outside ready reads the world only while stopping after the authority loaded`() {
        val level = WorldRuntimeTestSupport.allocate(ServerLevel::class.java)
        val skipped = listOf(
            "early" to WorldRuntimeTestSupport.runtime(admission = WorldAdmission.EARLY),
            "stopping before the authority loaded" to WorldRuntimeTestSupport.runtime(admission = WorldAdmission.STOPPING),
            "cleaned" to WorldRuntimeTestSupport.runtime(admission = WorldAdmission.CLEANED).also { it.markAuthorityLoaded() },
        )
        skipped.forEach { (name, runtime) ->
            MahjongTables.install { RuntimeMahjongTableWorld(runtime) }
            val failure = runCatching { MahjongTables.onControllerRemoved(world = level, controllerPos = BlockPos.ZERO) }.exceptionOrNull()
            assertNull(failure, "$name: the removal read the world")
        }

        val stopping = WorldRuntimeTestSupport.runtime(admission = WorldAdmission.STOPPING).also { it.markAuthorityLoaded() }
        MahjongTables.install { RuntimeMahjongTableWorld(stopping) }
        assertFails("stopping after the authority loaded must look up the controller") {
            MahjongTables.onControllerRemoved(world = level, controllerPos = BlockPos.ZERO)
        }
    }
}
