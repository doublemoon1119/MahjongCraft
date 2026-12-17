package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/** 驗證離線處理以伺服器真的玩家表判斷離線的連線是否仍是這位玩家目前的連線。 */
class PlayerConnectionIdentityTest {
    /**
     * - 玩家表中就是這條連線、或已經沒有這位玩家時，是唯一的連線。
     * - 同一條連線上重生後，舊的玩家物件仍算同一條連線。
     * - 同一個 UUID 從另一條連線重新登入後，舊連線不是唯一的連線。
     */
    @Test
    fun `only another connection of the same player blocks a disconnect`() {
        val server = WorldRuntimeTestSupport.server()
        val table = WorldRuntimeTestSupport.playerTable(server)
        val original = WorldRuntimeTestSupport.player(Uuid.random(), server)
        val connection = WorldRuntimeTestSupport.connect(original, server)
        assertTrue(original.hasNoOtherLiveConnection())

        WorldRuntimeTestSupport.respawn(connection, server)
        assertTrue(original.hasNoOtherLiveConnection(), "respawning on the same connection counted as another connection")

        val relogged = WorldRuntimeTestSupport.connect(WorldRuntimeTestSupport.player(original.uuid.toKotlinUuid(), server), server)
        assertFalse(original.hasNoOtherLiveConnection(), "a newer connection of the same player was ignored")
        assertTrue(relogged.player.hasNoOtherLiveConnection())

        table.remove(original.uuid)
        assertTrue(original.hasNoOtherLiveConnection())
    }
}
