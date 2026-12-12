@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.RoomActionDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.metadata.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.RoomScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientTableOccupancyKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEventRouter
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.MinecraftServer
import net.minecraft.world.InteractionHand
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import java.util.Collections
import java.util.UUID
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 在真實的載入器回呼上確認連線身分與破壞否決。
 *
 * - 開始前中止本機玩家還坐在其中的對局，讓它回到房間：前面的步驟可能留下進行中的對局，玩家同時只能屬於一個場地。
 * - 同一條連線上死亡並重生：伺服器上的玩家物件換了，連線處理器不變。
 * - 重生後送出真的開房封包：伺服器照常處理，房間有這位玩家。
 * - 就緒時破壞有房間的麻將桌：伺服器記下這位玩家在這個位置的破壞判斷為拒絕，方塊仍在；破壞一般方塊的判斷為允許，方塊移除。
 * - 這個步驟沒有驗證的（由共用層以真的玩家表與可控排程的單元測試涵蓋）：
 *   - 早期與停止期間的破壞否決；
 *   - 收件之後才換線、重新登入的舊封包，以及重新登入後處理器換成新的；
 *   - 派送時交給處理的是哪一個玩家物件（這裡只確認重生後的真實開房封包有效）。
 */
internal object AutotestConnectionStep : AutotestStep {
    override val id: String = "connection"

    override suspend fun run(context: AutotestContext) {
        val client = context.client
        val playerUuid = checkNotNull(client.player).uuid
        val before = context.onServer { server -> server.playerList.getPlayer(playerUuid)?.let { it to it.connection } }
        if (!context.check("The player is on the server", before != null)) return
        val (playerBefore, connectionBefore) = checkNotNull(before)
        if (!endMatchesWithPlayer(context)) return

        if (!context.runCheckedCommand("kill @s")) return
        if (!context.check("The player died", context.waitUntil { client.player?.isDeadOrDying == true })) return
        checkNotNull(client.player).respawn()
        val respawned = context.waitUntil {
            context.onServer { server -> server.playerList.getPlayer(playerUuid)?.let { it !== playerBefore && it.isAlive } == true }
        }
        client.setScreen(null)
        if (!context.check("The player respawned", respawned)) return
        val after = context.onServer { server -> server.playerList.getPlayer(playerUuid)?.let { it to it.connection } }
        context.check("Respawning replaces the server player object", after != null && after.first !== playerBefore)
        context.check("Respawning keeps the same connection handler", after?.second === connectionBefore)

        val tableId = placeTableAndOpenRoom(context) ?: return
        breakTableAndStone(context, tableId)
    }

    /**
     * 放一張新的麻將桌並右鍵打開房間畫面，再以真的離開封包離開前面步驟留下的房間，最後以真的開房封包建立房間，確認重生後的玩家在房間裡。
     *
     * 玩家同時只能屬於一個房間；前面步驟的共用測試桌房間還在時，開新房會被拒絕。
     *
     * @param context 自動測試的環境。
     * @return 桌子 ID；任何一步失敗時為 null。
     */
    private suspend fun placeTableAndOpenRoom(context: AutotestContext): Uuid? {
        val client = context.client
        val player = checkNotNull(client.player)
        if (!context.teleport(x = TABLE.x + 0.5, y = -60.0, z = TABLE.z - 2.5, yaw = 0f, pitch = 30f)) return null
        player.inventory.selected = 0
        if (!context.clearInventory()) return null
        if (!context.runCheckedCommand("give @s $TABLE_ITEM")) return null
        if (!context.check("Holding a wooden table", context.waitUntil { BuiltInRegistries.ITEM.getKey(player.mainHandItem.item).toString() == TABLE_ITEM })) return null
        val below = TABLE.below()
        client.gameMode?.useItemOn(player, InteractionHand.MAIN_HAND, BlockHitResult(Vec3.atCenterOf(below).add(0.0, 0.5, 0.0), Direction.UP, below, false))
        val placed = context.waitUntil { BuiltInRegistries.BLOCK.getKey(checkNotNull(client.level).getBlockState(TABLE).block).toString() == TABLE_ITEM }
        if (!context.check("Placed a table after respawning", placed)) return null
        client.gameMode?.useItemOn(player, InteractionHand.MAIN_HAND, BlockHitResult(Vec3.atCenterOf(TABLE), Direction.UP, TABLE, false))
        if (!context.check("Right-clicking the table opens the room screen", context.waitUntil { client.screen is RoomScreen })) return null
        val tableId = checkNotNull(client.screen as? RoomScreen).tableId
        client.setScreen(null)
        if (!context.clearInventory()) return null
        val koin = GlobalContext.get()
        val json = koin.get<NetworkJson>()
        val playerId = player.uuid.toKotlinUuid()
        val earlier = context.onServer { server -> roomsWith(server, playerId) }
        if (earlier.isEmpty()) {
            context.check("The player has no earlier room to leave", passed = true)
        } else {
            earlier.forEach { venue -> MahjongChannels.roomAction.sendToServer(json, RoomActionDto.Leave(venue.toString())) }
            val left = context.waitUntil { context.onServer { server -> roomsWith(server, playerId).isEmpty() } }
            if (!context.check("A real leave packet after respawning leaves the earlier room", left, "${context.onServer { server -> roomsWith(server, playerId) }}")) return null
        }
        MahjongChannels.roomAction.sendToServer(json, RoomActionDto.Create(tableId.toString()))
        val inRoom = context.waitUntil { koin.get<ClientMahjongStateStore>().roomSnapshot(tableId)?.isInRoom == true }
        val detail = context.onServer { server -> "rooms with the player ${roomsWith(server, playerId)}, room at $tableId ${AutotestWorldServices.services(server).authoritativeStore.state.value.rooms[tableId]?.playerIds}" }
        return tableId.takeIf { context.check("A real room packet after respawning creates a room with the player", inRoom, detail) }
    }

    /**
     * 中止本機玩家還坐在其中的對局，等它們回到房間，見 [endMatchAt]。
     *
     * @param context 自動測試的環境。
     * @return 沒有這樣的對局，或每一場都已回到房間時為 true。
     */
    private suspend fun endMatchesWithPlayer(context: AutotestContext): Boolean {
        val playerId = checkNotNull(context.client.player).uuid.toKotlinUuid()
        val games = context.onServer { server -> gamesWith(server, playerId) }
        for (game in games) {
            val inRoom = context.endMatchAt(game.id, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the player for a new room")
            if (!context.check("An earlier match with the player returns to its room", inRoom, "venue ${game.id}, match ${game.matchId}")) return false
        }
        return true
    }

    /**
     * 找出權威狀態中有這位玩家的對局。
     *
     * @param server 整合伺服器。
     * @param playerId 玩家。
     * @return 對局。
     */
    private fun gamesWith(server: MinecraftServer, playerId: Uuid): List<Game> = AutotestWorldServices.services(server).authoritativeStore.state.value.games.values.filter { game -> game.tableState.players.any { it.id == playerId } }

    /**
     * 找出權威狀態中有這位玩家的房間。
     *
     * @param server 整合伺服器。
     * @param playerId 玩家。
     * @return 房間所在的場地 UUID。
     */
    private fun roomsWith(server: MinecraftServer, playerId: Uuid): List<Uuid> = AutotestWorldServices.services(server).authoritativeStore.state.value.rooms.values.filter { playerId in it.playerIds }.map { it.id }

    /**
     * 一般方塊照常移除；有房間的麻將桌被玩家破壞時，載入器的破壞回呼拒絕，方塊仍在。
     *
     * - 創造模式兩次破壞之間有冷卻，先破壞石頭，等客戶端過了冷卻的 tick 數再破壞桌子。
     * - 以 `startDestroyBlock` 的回傳值確認這次破壞確實送出，避免把冷卻中沒送出的操作當成被拒絕。
     * - 伺服器端以破壞判斷的觀察者記下每次判斷的玩家、位置與結果；等到這位玩家在這個位置的判斷出現，再確認伺服器上的方塊。
     * - 創造模式的破壞會先在客戶端預測成空氣；被拒絕後伺服器送回原本的方塊，客戶端恢復成桌子。
     *
     * @param context 自動測試的環境。
     * @param tableId 有房間的桌子 ID。
     */
    private suspend fun breakTableAndStone(context: AutotestContext, tableId: Uuid) {
        val router = GlobalContext.get().get<WorldEventRouter>()
        val server = checkNotNull(context.client.singleplayerServer)
        val decisions = BreakDecisions()
        val previous = router.breakDecisionObserver
        router.breakDecisionObserver = { player, pos, allowed ->
            if (player.server === server) decisions.record(player.uuid, pos, allowed)
            previous?.invoke(player, pos, allowed)
        }
        try {
            breakTableAndStone(context, tableId, decisions)
        } finally {
            router.breakDecisionObserver = previous
        }
    }

    /**
     * [breakTableAndStone] 的內容。
     *
     * @param context 自動測試的環境。
     * @param tableId 有房間的桌子 ID。
     * @param decisions 伺服器記下的破壞判斷。
     */
    private suspend fun breakTableAndStone(context: AutotestContext, tableId: Uuid, decisions: BreakDecisions) {
        val client = context.client
        val playerId = checkNotNull(client.player).uuid
        if (!context.runCheckedCommand("setblock ${STONE.x} ${STONE.y} ${STONE.z} minecraft:stone")) return
        if (!context.check("A stone block is placed", context.waitUntil { checkNotNull(client.level).getBlockState(STONE).`is`(Blocks.STONE) })) return
        val stoneSince = decisions.count()
        if (!context.check("Breaking the stone is sent", client.gameMode?.startDestroyBlock(STONE, Direction.UP) == true)) return
        if (!context.check("The server decides the stone break", context.waitUntil { decisions.first(playerId, STONE, stoneSince) != null })) return
        if (!context.check("The server allows breaking an ordinary block", decisions.first(playerId, STONE, stoneSince) == true)) return
        val removed = context.waitUntil { context.onServer { server -> server.overworld().getBlockState(STONE).isAir } }
        if (!context.check("Breaking an ordinary block removes it", removed)) return

        val cooledAt = checkNotNull(client.level).gameTime + DESTROY_COOLDOWN_TICKS
        if (!context.check("The break cooldown passed", context.waitUntil { checkNotNull(client.level).gameTime > cooledAt })) return
        val tableSince = decisions.count()
        if (!context.check("Breaking the table is sent", client.gameMode?.startDestroyBlock(TABLE, Direction.UP) == true)) return
        if (!context.check("The client predicts the table break", checkNotNull(client.level).getBlockState(TABLE).isAir)) return
        if (!context.check("The server decides the table break", context.waitUntil { decisions.first(playerId, TABLE, tableSince) != null })) return
        if (!context.check("The server refuses breaking a table with room $tableId", decisions.first(playerId, TABLE, tableSince) == false)) return
        val restored = context.waitUntil { BuiltInRegistries.BLOCK.getKey(checkNotNull(client.level).getBlockState(TABLE).block).toString() == TABLE_ITEM }
        if (!context.check("The server answers the table break by sending the table back", restored)) return
        val tableKept = context.onServer { server -> BuiltInRegistries.BLOCK.getKey(server.overworld().getBlockState(TABLE).block).toString() == TABLE_ITEM }
        if (!context.check("Breaking a table with room $tableId is refused and the table stays", tableKept)) return
        breakEmptyTable(context, tableId, decisions)
    }

    /**
     * 離開房間讓桌子變空，打開它的房間畫面後破壞它：伺服器允許並移除桌子，客戶端關閉這張桌子的房間畫面並忘記它。
     *
     * @param context 自動測試的環境。
     * @param tableId 桌子 ID。
     * @param decisions 伺服器記下的破壞判斷。
     */
    private suspend fun breakEmptyTable(context: AutotestContext, tableId: Uuid, decisions: BreakDecisions) {
        val client = context.client
        val player = checkNotNull(client.player)
        val koin = GlobalContext.get()
        val states = koin.get<ClientMahjongStateStore>()
        MahjongChannels.roomAction.sendToServer(koin.get<NetworkJson>(), RoomActionDto.Leave(tableId.toString()))
        val dissolved = context.waitUntil { context.onServer { server -> tableId !in AutotestWorldServices.services(server).authoritativeStore.state.value.rooms } }
        if (!context.check("Leaving as the only player dissolves the room", dissolved)) return
        client.gameMode?.useItemOn(player, InteractionHand.MAIN_HAND, BlockHitResult(Vec3.atCenterOf(TABLE), Direction.UP, TABLE, false))
        val opened = context.waitUntil {
            (client.screen as? RoomScreen)?.tableId == tableId && states.tableOccupancy(tableId)?.kind == ClientTableOccupancyKind.VACANT
        }
        if (!context.check("Right-clicking the empty table opens its room screen", opened)) return
        val cooledAt = checkNotNull(client.level).gameTime + DESTROY_COOLDOWN_TICKS
        if (!context.check("The break cooldown passed again", context.waitUntil { checkNotNull(client.level).gameTime > cooledAt })) return
        if (!context.check("The empty table's room screen is still open before breaking", (client.screen as? RoomScreen)?.tableId == tableId)) return
        val since = decisions.count()
        if (!context.check("Breaking the empty table is sent", client.gameMode?.startDestroyBlock(TABLE, Direction.UP) == true)) return
        if (!context.check("The server decides the empty table break", context.waitUntil { decisions.first(player.uuid, TABLE, since) != null })) return
        if (!context.check("The server allows breaking an empty table", decisions.first(player.uuid, TABLE, since) == true)) return
        val removed = context.waitUntil { context.onServer { server -> server.overworld().getBlockState(TABLE).isAir } }
        if (!context.check("Breaking an empty table removes it", removed)) return
        if (!context.check("The removed table closes its room screen", context.waitUntil { client.screen !is RoomScreen })) return
        context.check("The client forgets the removed table", context.waitUntil { states.tableOccupancy(tableId) == null })
    }

    /** 伺服器依序記下的破壞判斷。觀察者在伺服器執行緒寫入，測試在用戶端執行緒讀取。 */
    private class BreakDecisions {
        /** 依判斷順序排列：玩家 UUID、位置與是否允許。 */
        private val entries = Collections.synchronizedList(mutableListOf<Triple<UUID, BlockPos, Boolean>>())

        /**
         * 記下一次判斷。
         *
         * @param playerId 玩家 UUID。
         * @param pos 位置。
         * @param allowed 是否允許。
         */
        fun record(playerId: UUID, pos: BlockPos, allowed: Boolean) {
            entries += Triple(playerId, pos, allowed)
        }

        /** @return 目前記下的判斷數量。送出破壞前取得，之後只看這之後的判斷。 */
        fun count(): Int = entries.size

        /**
         * 第 [since] 筆之後，伺服器對這位玩家在 [pos] 的第一次判斷。
         *
         * @param playerId 玩家 UUID。
         * @param pos 位置。
         * @param since 送出破壞前的 [count]。
         * @return 是否允許。還沒判斷時為 null。
         */
        fun first(playerId: UUID, pos: BlockPos, since: Int): Boolean? = synchronized(entries) {
            entries.drop(since).firstOrNull { (id, at, _) -> id == playerId && at == pos }?.third
        }
    }

    /** 創造模式兩次破壞之間的冷卻 tick 數。 */
    private const val DESTROY_COOLDOWN_TICKS = 5L

    /** 這個步驟新放的麻將桌位置，離共用的測試桌夠遠。 */
    private val TABLE: BlockPos = BlockPos(8, -60, 6)

    /** 用來確認一般方塊可以破壞的位置。 */
    private val STONE: BlockPos = BlockPos(8, -60, 2)

    /** 木製麻將桌的物品與方塊 ID。 */
    private const val TABLE_ITEM = "${MinecraftModMetadata.MOD_ID}:wooden_mahjong_table"

    /** 中止前面步驟留下的對局使用的原因。不是正式原因，訊息與牌譜顯示為未知原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_connection"
}
