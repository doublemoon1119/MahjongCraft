package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.RoomActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.breaking.AutotestBlockAcks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.selectFirstHotbarSlot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.sendToServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.RoomScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientTableOccupancyKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.breaking.AutotestBreakRequests
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.breaking.BreakRequestMailbox
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.breaking.BreakRequestResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.deferredOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.executeDeferred
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugClientLevelAccess
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEventRouter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.gameServer
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.MinecraftServer
import net.minecraft.world.InteractionHand
import net.minecraft.world.level.GameType
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import java.util.concurrent.RejectedExecutionException
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 在真實的載入器回呼上確認連線身分與破壞否決。
 *
 * - 開始前中止本機玩家還坐在其中的對局，讓它回到房間：前面的步驟可能留下進行中的對局，玩家同時只能屬於一個場地。
 * - 同一條連線上死亡並重生：伺服器上的玩家物件換了，連線處理器不變。
 * - 重生後送出真的開房封包：伺服器照常處理，房間有這位玩家。
 * - 放桌與開房期間伺服器設定只開放台麻：右鍵開啟房間畫面時，用戶端收到的開放規則只有台麻；新房間不用原本預設的日麻，改用台麻；
 *   房主把房間改成日麻被拒絕，房間仍是台麻。之後（包括檢查失敗而提早結束時）還原伺服器設定。
 * - 就緒時破壞有房間的麻將桌：伺服器處理這次要求時的判斷為拒絕，方塊仍在；破壞一般方塊的判斷為允許，方塊移除；在判斷之前就取消的
 *   要求以「沒有判斷」完成。每次破壞都有伺服器處理完的結果與用戶端套用確認兩段有名稱的等待。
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

        val tableId = withOnlyTaiwanOpen(context) {
            placeTableAndOpenRoom(context)?.takeIf { checkClosedRuleRejected(context, it) }
        } ?: return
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
        player.selectFirstHotbarSlot()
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
        val openRules = GlobalContext.get().get<ClientMahjongStateStore>().selectableRuleModuleIds(tableId)
        if (!context.check("The table open reply lists only the rules the server opens", openRules == listOf(TaiwanRuleModuleIds.TAIWAN), "$openRules")) return null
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
        if (!context.check("A real room packet after respawning creates a room with the player", inRoom, detail)) return null
        val rule = context.onServer { server -> AutotestWorldServices.services(server).authoritativeStore.state.value.rooms[tableId]?.gameConfig?.ruleConfig }
        return tableId.takeIf { context.check("A new room uses the first open rule when the default rule is closed", rule is TaiwanRuleConfig, rule?.let { it::class.simpleName }) }
    }

    /**
     * 伺服器設定只開放台麻時執行 [block]，結束後（包括失敗或取消時）還原原本的設定。
     *
     * @param context 自動測試的環境。
     * @param block 只開放台麻時的內容。
     * @return [block] 的結果。
     */
    private suspend fun <T> withOnlyTaiwanOpen(context: AutotestContext, block: suspend () -> T): T {
        val original = context.onServer { server ->
            val configState = AutotestWorldServices.services(server).configState
            configState.current.also { configState.replace(it.copy(selectableRuleModuleIds = listOf(TaiwanRuleModuleIds.TAIWAN))) }
        }
        return try {
            block()
        } finally {
            withContext(NonCancellable) { context.onServer { server -> AutotestWorldServices.services(server).configState.replace(original) } }
        }
    }

    /**
     * 房主把房間改成沒開放的日麻，確認伺服器拒絕、房間仍是台麻。
     *
     * @param context 自動測試的環境。
     * @param tableId 房間所在的桌子。
     * @return 被拒絕時為 true。
     */
    private suspend fun checkClosedRuleRejected(context: AutotestContext, tableId: Uuid): Boolean {
        val playerId = checkNotNull(context.client.player).uuid
        val riichi = GameConfig(RiichiRuleConfig())
        val job = context.onServer { server -> AutotestWorldServices.services(server).roomService.updateConfig(checkNotNull(server.playerList.getPlayer(playerId)), riichi) }
        if (!context.awaitJob("The request to switch to a closed rule finishes", job)) return false
        val rule = context.onServer { server -> AutotestWorldServices.services(server).authoritativeStore.state.value.rooms[tableId]?.gameConfig?.ruleConfig }
        return context.check("Switching the room to a closed rule is rejected", rule is TaiwanRuleConfig, rule?.let { it::class.simpleName })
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
     * 一般方塊照常移除；有房間的麻將桌被玩家破壞時，載入器的破壞回呼拒絕，方塊仍在；在判斷之前就取消的要求以「沒有判斷」完成。
     *
     * - 每次破壞都等伺服器處理完這次要求的結果（判斷與處理完時的方塊來自同一次處理，見 [AutotestBreakRequests]），再等用戶端套用
     *   這次要求的序號確認（[AutotestBlockAcks]），之後立即讀用戶端的方塊。
     * - 創造模式的破壞直接送出，不讀兩次破壞之間的冷卻，所以不等冷卻。
     * - 只涵蓋破壞要求本身與預測的確認；放石頭、解散房間、打開與關閉房間畫面、忘記被移除的桌子，仍是只有成功條件與連線壽命的等待。
     *
     * @param context 自動測試的環境。
     * @param tableId 有房間的桌子 ID。
     */
    private suspend fun breakTableAndStone(context: AutotestContext, tableId: Uuid) {
        val router = GlobalContext.get().get<WorldEventRouter>()
        val server = checkNotNull(context.client.singleplayerServer)
        val tracker = AutotestBreakRequests.tracker
        val mailbox = BreakRequestMailbox()
        val previous = router.breakDecisionObserver
        router.breakDecisionObserver = { player, pos, allowed ->
            // 判斷在伺服器主執行緒上，記進目前開著的要求範圍；範圍外的判斷不算。
            if (player.gameServer === server) tracker.decide(player.uuid, pos, allowed)
            previous?.invoke(player, pos, allowed)
        }
        tracker.sink = mailbox
        try {
            breakTableAndStone(context, tableId, mailbox)
        } finally {
            tracker.sink = null
            router.breakDecisionObserver = previous
        }
    }

    /**
     * [breakTableAndStone] 的內容。
     *
     * @param context 自動測試的環境。
     * @param tableId 有房間的桌子 ID。
     * @param mailbox 伺服器交出的破壞結果。
     */
    private suspend fun breakTableAndStone(context: AutotestContext, tableId: Uuid, mailbox: BreakRequestMailbox) {
        val client = context.client
        if (!context.runCheckedCommand("setblock ${STONE.x} ${STONE.y} ${STONE.z} minecraft:stone")) return
        if (!context.check("A stone block is placed", context.waitUntil { checkNotNull(client.level).getBlockState(STONE).`is`(Blocks.STONE) })) return

        val cancelled = breakBlock(context, mailbox, STONE, "the stone break cancelled before the decision", cancelFirst = true) { result ->
            context.check("A break cancelled before the decision completes without a decision", result.decisions == 0, "$result") &&
                context.check("The cancelled break leaves the stone on the server", result.blockId == STONE_ID, "$result")
        } ?: return
        if (!context.check("The client predicts the cancelled stone break", cancelled.predictedBlock == AIR_ID, cancelled.predictedBlock)) return
        if (!context.check("The acknowledgement brings the stone back on the client", cancelled.clientBlock == STONE_ID, cancelled.clientBlock)) return

        val stone = breakBlock(context, mailbox, STONE, "the stone break") { result ->
            decided(context, result, expected = true, name = "The server allows breaking an ordinary block") &&
                context.check("Breaking an ordinary block removes it", result.blockId == AIR_ID, "$result")
        } ?: return
        if (!context.check("The client keeps the stone removed after the acknowledgement", stone.clientBlock == AIR_ID, stone.clientBlock)) return

        val table = breakBlock(context, mailbox, TABLE, "the table break") { result ->
            decided(context, result, expected = false, name = "The server refuses breaking a table with room $tableId") &&
                context.check("Breaking a table with room $tableId is refused and the table stays", result.blockId == TABLE_ITEM, "$result")
        } ?: return
        if (!context.check("The client predicts the table break", table.predictedBlock == AIR_ID, table.predictedBlock)) return
        if (!context.check("The acknowledgement brings the table back on the client", table.clientBlock == TABLE_ITEM, table.clientBlock)) return
        breakEmptyTable(context, tableId, mailbox)
    }

    /**
     * 離開房間讓桌子變空，打開它的房間畫面後破壞它：伺服器允許並移除桌子，客戶端關閉這張桌子的房間畫面並忘記它。
     *
     * @param context 自動測試的環境。
     * @param tableId 桌子 ID。
     * @param mailbox 伺服器交出的破壞結果。
     */
    private suspend fun breakEmptyTable(context: AutotestContext, tableId: Uuid, mailbox: BreakRequestMailbox) {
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
        if (!context.check("The empty table's room screen is still open before breaking", (client.screen as? RoomScreen)?.tableId == tableId)) return
        val table = breakBlock(context, mailbox, TABLE, "the empty table break") { result ->
            decided(context, result, expected = true, name = "The server allows breaking an empty table") &&
                context.check("Breaking an empty table removes it", result.blockId == AIR_ID, "$result")
        } ?: return
        if (!context.check("The client keeps the empty table removed after the acknowledgement", table.clientBlock == AIR_ID, table.clientBlock)) return
        if (!context.check("The removed table closes its room screen", context.waitUntil { client.screen !is RoomScreen })) return
        context.check("The client forgets the removed table", context.waitUntil { states.tableOccupancy(tableId) == null })
    }

    /**
     * 一次破壞的觀察。
     *
     * @property server 伺服器處理完的結果。
     * @property predictedBlock 送出之後、確認之前用戶端預測的方塊 ID。
     * @property clientBlock 套用這次確認之後用戶端的方塊 ID。
     */
    private class BreakObservation(val server: BreakRequestResult, val predictedBlock: String, val clientBlock: String)

    /**
     * 以創造模式送出一次破壞，等伺服器處理完這次要求、先確認伺服器的結果，再等用戶端套用這次要求的確認。
     *
     * - 送出前抓住世界、連線與整合伺服器；查伺服器端連線處理者與兩段等待的壽命都綁在它們，送出前再確認一次它們與創造模式。
     * - 送出前後在同一個用戶端世界讀預測序號，正好加一才算送出了這一次預測。
     * - 伺服器的結果以連線處理者、預測序號與位置配對，要正好一個；用戶端套用確認之後再數一次（伺服器先交出結果才排確認）。用戶端已套用涵蓋這個序號的確認卻沒有結果時，以「沒有交出處理完成」
     *   失敗（伺服器先交出結果才排確認）。
     * - [verifyServer] 不通過時不等用戶端的確認。
     *
     * @param context 自動測試的環境。
     * @param mailbox 伺服器交出的破壞結果。
     * @param pos 位置。
     * @param name 這次破壞的說明。
     * @param cancelFirst 是否讓這次要求在伺服器處理開頭就取消（送出前立即設定，結束時清掉沒用到的）。
     * @param verifyServer 檢查伺服器的結果並記成檢查。
     * @return 觀察；送不出、等不到、伺服器的結果不通過或連線結束時記為失敗並回傳 null。
     */
    private suspend fun breakBlock(
        context: AutotestContext,
        mailbox: BreakRequestMailbox,
        pos: BlockPos,
        name: String,
        cancelFirst: Boolean = false,
        verifyServer: (BreakRequestResult) -> Boolean,
    ): BreakObservation? {
        val client = context.client
        val level = client.level
        val connection = client.connection
        val server = client.singleplayerServer
        val gameMode = client.gameMode
        val player = client.player
        if (level == null || connection == null || server == null || gameMode == null || player == null) {
            context.check("The client is in the world for $name", false)
            return null
        }
        val lifetime = {
            when {
                client.level !== level -> "The client level changed"
                client.connection !== connection -> "The connection changed"
                client.singleplayerServer !== server || !server.isRunning -> "The integrated server stopped or changed"
                else -> null
            }
        }
        val playerId = player.uuid
        val lookup = try {
            server.executeDeferred { server.playerList.getPlayer(playerId)?.connection }
        } catch (e: RejectedExecutionException) {
            return null.also { context.check("The server has the connection for $name", false, "$e") }
        }
        val listener = when (val found = context.awaitWithLifetime("the server connection for $name", lifetime) { deferredOutcome("the server connection for $name", lookup) }) {
            is AutotestWaitResult.Failed -> return null.also { context.check("The server has the connection for $name", false, found.reason) }
            is AutotestWaitResult.Ready -> found.value
        }
        if (!context.check("The server has the connection for $name", listener != null) || listener == null) return null
        // 查詢期間可能換了世界或連線；送出前再確認一次，並確認走創造模式直接送出的路徑。
        lifetime()?.let { return null.also { _ -> context.check("The client is still in the world before sending $name", false, it) } }
        if (!context.check("$name uses the creative break path", gameMode.playerMode == GameType.CREATIVE, "${gameMode.playerMode}")) return null
        val tracker = AutotestBreakRequests.tracker
        try {
            if (cancelFirst) tracker.cancelNext(listener, pos)
            val access = level as DebugClientLevelAccess
            val before = access.`mahjongcraft$predictionSequence`()
            val sent = gameMode.startDestroyBlock(pos, Direction.UP)
            val sequence = access.`mahjongcraft$predictionSequence`()
            if (!context.check("$name is sent as one prediction", sent && sequence == before + 1, "sent $sent, sequence $before -> $sequence")) return null
            val predicted = blockId(level, pos)
            val completed = context.awaitWithLifetime("the server to finish $name (sequence $sequence)", lifetime) {
                // 先讀確認再讀結果：伺服器先交出結果才排確認，所以確認已涵蓋而沒有結果就是沒有交出。
                val acknowledged = AutotestBlockAcks.covers(level, sequence)
                val results = mailbox.results(listener, sequence, pos)
                when {
                    results.isNotEmpty() -> AutotestWaitOutcome.Ready(results)
                    acknowledged -> AutotestWaitOutcome.Failed("The client applied the acknowledgement of sequence $sequence but the server published no completion")
                    else -> AutotestWaitOutcome.Pending("No server completion for sequence $sequence")
                }
            }
            val results = when (completed) {
                is AutotestWaitResult.Failed -> return null.also { context.check("The server finishes $name", false, completed.reason) }
                is AutotestWaitResult.Ready -> completed.value
            }
            if (!context.check("The server finishes $name exactly once", results.size == 1, "$results")) return null
            val result = results.single()
            if (!verifyServer(result)) return null
            val applied = context.awaitWithLifetime("the client to apply the acknowledgement of $name (sequence $sequence)", lifetime) {
                if (AutotestBlockAcks.covers(level, sequence)) AutotestWaitOutcome.Ready(Unit) else AutotestWaitOutcome.Pending("Applied acknowledgement ${AutotestBlockAcks.applied(level)}")
            }
            if (applied is AutotestWaitResult.Failed) return null.also { context.check("The client applies the acknowledgement of $name", false, applied.reason) }
            // 伺服器先交出結果才排確認，所以確認套用之後的數量是最後的數量。
            val final = mailbox.results(listener, sequence, pos)
            if (!context.check("The server published exactly one completion for $name by the acknowledgement", final.size == 1, "$final")) return null
            return BreakObservation(server = result, predictedBlock = predicted, clientBlock = blockId(level, pos))
        } finally {
            if (cancelFirst) tracker.clearCancel()
        }
    }

    /**
     * 伺服器這次處理中的判斷是 [expected]；沒有判斷時以「沒有判斷就處理完」失敗。
     *
     * @param context 自動測試的環境。
     * @param result 伺服器的結果。
     * @param expected 預期是否允許。
     * @param name 檢查名稱。
     * @return 通過時為 true。
     */
    private fun decided(context: AutotestContext, result: BreakRequestResult, expected: Boolean, name: String): Boolean {
        val detail = if (result.decision == null) "The server processed the break request without a decision: $result" else "$result"
        return context.check(name, result.decision == expected, detail)
    }

    /** @return 用戶端世界在 [pos] 的方塊 ID。 */
    private fun blockId(level: Level, pos: BlockPos): String = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).block).toString()

    /** 這個步驟新放的麻將桌位置，離共用的測試桌夠遠。 */
    private val TABLE: BlockPos = BlockPos(8, -60, 6)

    /** 用來確認一般方塊可以破壞的位置。 */
    private val STONE: BlockPos = BlockPos(8, -60, 2)

    /** 空氣的方塊 ID。 */
    private const val AIR_ID = "minecraft:air"

    /** 石頭的方塊 ID。 */
    private const val STONE_ID = "minecraft:stone"

    /** 木製麻將桌的物品與方塊 ID。 */
    private const val TABLE_ITEM = "${MinecraftModMetadata.MOD_ID}:wooden_mahjong_table"

    /** 中止前面步驟留下的對局使用的原因。不是正式原因，訊息與牌譜顯示為未知原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_connection"
}
