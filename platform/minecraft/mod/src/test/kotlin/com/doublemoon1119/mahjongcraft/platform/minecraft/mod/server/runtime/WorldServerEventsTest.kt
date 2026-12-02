@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.Marker
import net.minecraft.world.level.block.Blocks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證存檔的事件登記依登記順序觸發，並沿用載入器的回傳值聚合規則。 */
class WorldServerEventsTest {
    /** 同一種事件依登記順序呼叫全部監聽器。 */
    @Test
    fun `listeners of one event run in registration order`() {
        val events = WorldServerEvents()
        val order = mutableListOf<String>()
        events.onServerStarted { order += "first" }
        events.onServerStarted { order += "second" }
        events.onServerStopping { order += "stopping" }

        events.fireStarted(WorldRuntimeTestSupport.server())

        assertEquals(listOf("first", "second"), order)
    }

    /** 破壞方塊之前沒有監聽器時允許；遇到拒絕立即停止，之後的監聽器不再詢問。 */
    @Test
    fun `break checks allow by default and stop at the first refusal`() {
        val events = WorldServerEvents()
        val level = WorldRuntimeTestSupport.allocate(ServerLevel::class.java)
        val player = WorldRuntimeTestSupport.allocate(ServerPlayer::class.java)
        val state = Blocks.STONE.defaultBlockState()
        assertTrue(events.fireBeforePlayerBreakBlock(level, player, BlockPos.ZERO, state) { true })

        val asked = mutableListOf<String>()
        events.onBeforePlayerBreakBlock { _, _, _, _ ->
            asked += "allow"
            true
        }
        events.onBeforePlayerBreakBlock { _, _, _, _ ->
            asked += "refuse"
            false
        }
        events.onBeforePlayerBreakBlock { _, _, _, _ ->
            asked += "after"
            true
        }

        assertFalse(events.fireBeforePlayerBreakBlock(level, player, BlockPos.ZERO, state) { true })
        assertEquals(listOf("allow", "refuse"), asked)
    }

    /** 互動實體沒有處理時為 PASS；第一個不是 PASS 的結果立即採用。 */
    @Test
    fun `entity interaction takes the first result that is not pass`() {
        val events = WorldServerEvents()
        val level = WorldRuntimeTestSupport.allocate(ServerLevel::class.java)
        val player = WorldRuntimeTestSupport.allocate(ServerPlayer::class.java)
        val entity: Entity = WorldRuntimeTestSupport.allocate(Marker::class.java)
        assertEquals(InteractionResult.PASS, events.firePlayerUseEntity(player, level, InteractionHand.MAIN_HAND, entity) { true })

        val asked = mutableListOf<String>()
        events.onPlayerUseEntity { _, _, _, _ ->
            asked += "pass"
            InteractionResult.PASS
        }
        events.onPlayerUseEntity { _, _, _, _ ->
            asked += "consume"
            InteractionResult.CONSUME
        }
        events.onPlayerUseEntity { _, _, _, _ ->
            asked += "after"
            InteractionResult.SUCCESS
        }

        assertEquals(InteractionResult.CONSUME, events.firePlayerUseEntity(player, level, InteractionHand.MAIN_HAND, entity) { true })
        assertEquals(listOf("pass", "consume"), asked)
    }

    /** 指令與伺服器即將啟動不經存檔登記，誤用時立即失敗。 */
    @Test
    fun `command and about-to-start registration are rejected`() {
        val events = WorldServerEvents()
        assertFailsWith<UnsupportedOperationException> { events.onRegisterCommands { } }
        assertFailsWith<UnsupportedOperationException> { events.onServerAboutToStart { } }
    }
}
