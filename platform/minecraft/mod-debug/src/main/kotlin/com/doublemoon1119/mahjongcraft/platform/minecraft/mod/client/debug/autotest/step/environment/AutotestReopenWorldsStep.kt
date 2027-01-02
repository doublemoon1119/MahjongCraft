package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.RoomActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.standNorthOfTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.selectFirstHotbarSlot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.sendToServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.RoomScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWorldOpenings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.keyId
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.InteractionHand
import net.minecraft.world.level.Level
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import java.util.concurrent.atomic.AtomicInteger
import kotlin.uuid.toKotlinUuid

/**
 * 同一個遊戲程序先後開啟兩個新建的世界：驗證第二次開啟取代第一個世界殘留的執行環境、本機玩家加入只通知新的執行環境，
 * 以及開房封包在第二個世界建立房間。
 *
 * - 第一個世界正常開啟並關閉，關閉後沒有開啟中的執行環境。
 * - 模擬上一次沒有收到 stopped：把第一個世界的執行環境重新發布回去，並在它與第二個世界的執行環境登記計數用的監聽器。
 *   這些監聽器只計數，不使用已停止的服務。
 * - 第二個世界開啟後，殘留的執行環境已撤除，換成屬於第二個世界伺服器的新執行環境；本機玩家加入只送到新的那一個。
 * - 第二個世界放下一張牌桌，經由開房封包建立房間，再查證伺服器上的房間與牌桌位置。
 * - 這個步驟離開其他步驟共用的測試世界，所以排在最後。
 */
internal object AutotestReopenWorldsStep : AutotestStep {
    override val id: String = "reopen-worlds"

    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.NONE

    override suspend fun run(context: AutotestContext) {
        val client = context.client
        val holder = GlobalContext.get().get<WorldRuntimeHolder>()
        if (!leave(context, "Left the shared test world")) return
        if (!context.waitToEnterWorld("Entered the first new world", AutotestWorld.createAndEnter(client, FIRST_LEVEL_ID))) return
        val first = context.onServer { server -> AutotestWorldServices.runtime(server).takeIf { it.server === server } }
        if (!context.check("The first world has a runtime of its own server", first != null)) return
        val firstWorld = checkNotNull(first)
        if (!leave(context, "Left the first world")) return
        // 第一個世界的撤除可能在伺服器結束後才完成；等它離開發布槽再模擬漏收 stopped。
        val cleared = context.waitUntil { holder.findOwnedBy(firstWorld.server) == null }
        if (!context.check("No world runtime is open after the first world stopped", cleared)) return

        holder.publish(firstWorld)
        if (!context.check("The first world's runtime is published again as if it missed its stopped event", holder.findOwnedBy(firstWorld.server) === firstWorld)) return
        val staleJoins = AtomicInteger()
        val freshJoins = AtomicInteger()
        firstWorld.events.onPlayerJoin { staleJoins.incrementAndGet() }
        AutotestWorldOpenings.onNextOpening { runtime -> runtime.events.onPlayerJoin { freshJoins.incrementAndGet() } }
        try {
            if (!context.waitToEnterWorld("Entered the second new world", AutotestWorld.createAndEnter(client, SECOND_LEVEL_ID))) return
        } finally {
            AutotestWorldOpenings.cancel()
        }
        val opened = context.onServer { server -> Opened(server === holder.findOwnedBy(server)?.server, holder.findOwnedBy(server), staleJoins.get(), freshJoins.get()) }
        val second = opened.runtime
        context.check("The runtime left by the first world is discarded", second != null && second !== firstWorld)
        context.check("The new runtime belongs to the second world's server", opened.ownServer)
        context.check("The player's join reaches only the new runtime", opened.staleJoins == 0 && opened.freshJoins == 1, "stale ${opened.staleJoins}, new ${opened.freshJoins}")
        if (second != null) createRoom(context, second)
    }

    /**
     * 在第二個世界放下一張牌桌並經由開房封包建立房間，再查證伺服器的狀態：房間有本機玩家，牌桌以第二個世界的位置登記。
     *
     * @param context 自動測試的環境。
     * @param second 第二個世界的執行環境。
     */
    private suspend fun createRoom(context: AutotestContext, second: WorldRuntime) {
        val client = context.client
        val player = checkNotNull(client.player)
        val position = stepTable.position
        if (!context.standNorthOfTable(distance = 2.5, pitch = 30f)) return
        player.selectFirstHotbarSlot()
        if (!context.clearInventory()) return
        if (!context.runCheckedCommand("give @s $TABLE_ITEM")) return
        if (!context.check("Holding a wooden table", context.waitUntil { BuiltInRegistries.ITEM.getKey(player.mainHandItem.item).toString() == TABLE_ITEM })) return
        val below = position.below()
        client.gameMode?.useItemOn(player, InteractionHand.MAIN_HAND, BlockHitResult(Vec3.atCenterOf(below).add(0.0, 0.5, 0.0), Direction.UP, below, false))
        val placed = context.waitUntil { BuiltInRegistries.BLOCK.getKey(checkNotNull(client.level).getBlockState(position).block).toString() == TABLE_ITEM }
        if (!context.check("Placed a table in the second world", placed)) return
        client.gameMode?.useItemOn(player, InteractionHand.MAIN_HAND, BlockHitResult(Vec3.atCenterOf(position), Direction.UP, position, false))
        if (!context.check("Right-clicking the table opens the room screen", context.waitUntil { client.screen is RoomScreen })) return
        val tableId = checkNotNull(client.screen as? RoomScreen).tableId
        client.setScreen(null)
        val koin = GlobalContext.get()
        val states = koin.get<ClientMahjongStateStore>()
        MahjongChannels.roomAction.sendToServer(koin.get<NetworkJson>(), RoomActionDto.Create(tableId.toString()))
        if (!context.check("The room snapshot shows the player in the room", context.waitUntil { states.roomSnapshot(tableId)?.isInRoom == true })) return
        // 回覆只代表伺服器處理了封包，再到伺服器上查證：查找表仍是第二個世界的執行環境，房間與牌桌位置在它的服務中。
        val current = context.onServer { server -> holder().findOwnedBy(server) }
        if (!context.check("The second world's runtime is still the open one", current === second)) return
        val playerId = player.uuid.toKotlinUuid()
        val room = second.services.roomRepository.getRoom(tableId)
        context.check("The server's room has the player", room?.playerIds?.contains(playerId) == true, "$room")
        val expected = TableLocation(dimensionId = Level.OVERWORLD.keyId.toString(), x = position.x, y = position.y, z = position.z)
        val location = second.services.tableLocationRegistry.get(tableId)?.location
        context.check("The server registers the table where it was placed in the second world", location == expected, "$location")
    }

    /**
     * 離開目前的世界，等整合伺服器確實結束。
     *
     * @param context 自動測試的環境。
     * @param name 檢查的名稱。
     * @return 離開時為 true。
     */
    private suspend fun leave(context: AutotestContext, name: String): Boolean {
        val client = context.client
        AutotestWorld.saveAndQuit(client)
        return context.waitToLeaveWorld(name)
    }

    /** @return 保存目前執行環境的查找表。 */
    private fun holder(): WorldRuntimeHolder = GlobalContext.get().get()

    /**
     * 第二個世界開啟後在伺服器執行緒取得的快照。
     *
     * @property ownServer 查到的執行環境是否屬於這個伺服器。
     * @property runtime 查到的執行環境。
     * @property staleJoins 殘留的執行環境收到的玩家加入次數。
     * @property freshJoins 新的執行環境收到的玩家加入次數。
     */
    private data class Opened(val ownServer: Boolean, val runtime: WorldRuntime?, val staleJoins: Int, val freshJoins: Int)

    /** 第一個新世界的存檔名稱。 */
    private const val FIRST_LEVEL_ID = "${AutotestWorld.LEVEL_ID}-reopen-1"

    /** 第二個新世界的存檔名稱。 */
    private const val SECOND_LEVEL_ID = "${AutotestWorld.LEVEL_ID}-reopen-2"

    /** 放下的麻將桌物品。 */
    private const val TABLE_ITEM = "${MinecraftModMetadata.MOD_ID}:wooden_mahjong_table"
}
