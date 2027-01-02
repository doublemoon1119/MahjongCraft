package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.get
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.messageReceiver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.operatorPermissions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.prepareMessageReceiver
import net.minecraft.commands.CommandSource
import net.minecraft.commands.CommandSourceStack
import net.minecraft.network.chat.Component
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.phys.Vec2
import net.minecraft.world.phys.Vec3
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/** 驗證延後回覆以伺服器真的玩家表找出收件來源。 */
class CommandSourceRepliesTest {
    /**
     * - 玩家仍在線：收件者是玩家表中的同一位玩家。
     * - 同一個 UUID 從新的連線重新登入：收件者換成新的玩家。
     * - 連線已關閉、玩家表還沒移除：沒有收件者。
     * - 已離線：沒有收件者。
     * - 控制台等非玩家來源：原樣保留。
     */
    @Test
    fun `a deferred reply goes only to the player's current open connection`() {
        val server = WorldRuntimeTestSupport.server()
        val requester = WorldRuntimeTestSupport.player(Uuid.random(), server).apply { prepareMessageReceiver() }
        WorldRuntimeTestSupport.connect(requester, server)
        val source = source(server, requester)

        assertSame(requester.messageReceiver, source.forCurrentConnection()?.recipient())

        val relogged = WorldRuntimeTestSupport.player(requester.uuid.toKotlinUuid(), server).apply { prepareMessageReceiver() }
        val connection = WorldRuntimeTestSupport.connect(relogged, server)
        assertSame(relogged.messageReceiver, source.forCurrentConnection()?.recipient())

        WorldRuntimeTestSupport.disconnect(connection)
        assertNull(source.forCurrentConnection(), "a reply went to a closed connection")

        WorldRuntimeTestSupport.playerTable(server).remove(requester.uuid)
        assertNull(source.forCurrentConnection(), "a reply went to a player who left")

        val console = source(server, entity = null)
        assertSame(console, console.forCurrentConnection())
    }

    /** @return 這個來源送訊息時的收件對象。 */
    private fun CommandSourceStack.recipient(): Any = CommandSourceStack::class.java.getDeclaredField("source").apply { isAccessible = true }.get(this)

    /**
     * 建立指令來源。
     *
     * @param server 伺服器。
     * @param entity 執行指令的玩家；控制台為 null。
     * @return 指令來源。
     */
    private fun source(server: MinecraftServer, entity: ServerPlayer?): CommandSourceStack = CommandSourceStack(
        entity?.messageReceiver ?: CommandSource.NULL,
        Vec3.ZERO,
        Vec2.ZERO,
        WorldRuntimeTestSupport.allocate(ServerLevel::class.java),
        operatorPermissions(ADMIN_PERMISSION_LEVEL),
        "test",
        Component.literal("test"),
        server,
        entity,
    )

    /** 測試用的權限等級。 */
    private companion object {
        /** 管理員權限等級。 */
        const val ADMIN_PERMISSION_LEVEL: Int = 4
    }
}
