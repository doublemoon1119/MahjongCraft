package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.room

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.LeaveRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.session.ServerSessionAuthority
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestBotPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestServerTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.AuthoritativeStatePersistence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.MahjongTableRoomService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.keyId
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.sendTo
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.literal
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.level.GameType
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 建立 `/mahjongcraft debug room watch`：讓呼叫者一個人也能旁觀完整的對局。
 *
 * 1. 呼叫者先以房主身分開好房間，選好規則與設定。
 * 2. 執行後呼叫者離開房間，由一位機器人玩家以相同的設定重新開房，其他座位補滿 AI，接著開局。
 * 3. 機器人自動摸切、自動和牌。對局結束後機器人解散房間並離開伺服器。
 *
 * 對局中途關閉存檔時，重新進入後再執行一次就接著打。
 *
 * 全員離線的對局會暫停，所以至少要有一位在線的玩家參加，不能四家都是 AI。
 *
 * @property persistence 查詢呼叫者可以使用的房間與對局。
 * @property authority 讀取目前的房間，並得知場次何時結束。
 * @property roomService 正式的開房、設定與開局入口。
 * @property leaveRoom 讓呼叫者與機器人離開房間。
 * @property tableLocations 查詢牌桌的位置，機器人站到牌桌旁才能開房。
 * @property scope 執行整段流程的範圍，隨存檔關閉。
 * @property dispatchers 切換到伺服器主執行緒。
 */
internal class DebugRoomWatchCommand(
    private val persistence: AuthoritativeStatePersistence,
    private val authority: ServerSessionAuthority,
    private val roomService: MahjongTableRoomService,
    private val leaveRoom: LeaveRoomUseCase,
    private val tableLocations: TableLocationRegistry,
    private val scope: AppCoroutineScope,
    private val dispatchers: CoroutineDispatchers,
) {
    /** 機器人的玩家識別碼。 */
    private val botId: Uuid = AutotestBotPlayer.playerIdOf(BOT_NAME)

    /**
     * 在背景換成機器人的對局，或讓機器人回到上次沒打完的對局。
     *
     * @param source 指令發起來源。
     * @return 已開始時為 1，否則為 0。
     */
    private fun watch(source: CommandSourceStack): Int {
        val player = source.player ?: return source.fail("This debug subcommand must be run by a player")
        if (source.server.playerList.getPlayerByName(BOT_NAME) != null) return source.fail("$BOT_NAME is already playing a match")
        val authoritative = persistence.characterSnapshot()?.authoritative ?: return source.fail("The mahjong data is not available")
        val unfinished = authoritative.games.entries.firstOrNull { (_, game) -> game.tableState.players.any { it.id == botId } }
        if (unfinished != null) {
            scope.launch(dispatchers.main) { play(source, unfinished.key) { unfinished.value.matchId } }
            return 1
        }
        val (tableId, room) = authoritative.rooms.entries.firstOrNull { (tableId, room) -> room.hostId == player.uuid.toKotlinUuid() && tableId !in authoritative.games }
            ?: return source.fail("Host a waiting mahjong room first; its settings are used for the match")
        scope.launch(dispatchers.main) {
            if (leaveRoom(tableId, room.hostId, expectedRoom = room) is Outcome.Error) {
                source.fail("The room changed; try again")
            } else {
                play(source, tableId) { bot -> start(bot, tableId, room) }
            }
        }
        return 1
    }

    /**
     * 讓機器人加入伺服器、打完一場並離開。在伺服器主執行緒上執行。
     *
     * 存檔關閉時停在當下，下次執行指令再接著打。
     *
     * @param source 接收結果的指令來源。
     * @param tableId 牌桌識別碼。
     * @param matchOf 取得機器人要打的場次。沒有開成時為 null。
     */
    private suspend fun play(source: CommandSourceStack, tableId: Uuid, matchOf: suspend (ServerPlayer) -> Uuid?) {
        val table = tableLocations.get(tableId)?.location
        val level = source.server.allLevels.firstOrNull { it.dimension().keyId.toString() == table?.dimensionId }
        if (table == null || level == null) {
            source.fail("The mahjong table is not in this world")
            return
        }
        val bot = AutotestBotPlayer.join(source.server, BOT_NAME)
        // 創造模式的玩家不會被怪物攻擊，對局不會中斷。
        bot.setGameMode(GameType.CREATIVE)
        bot.sendTo(level, table.x + 0.5, table.y.toDouble(), table.z + 0.5 - STANDING_DISTANCE, 0f, 30f)
        val matchId = matchOf(bot)
        if (matchId == null) {
            source.fail("$BOT_NAME could not start the match")
        } else {
            source.sendSuccess({ Component.literal("$BOT_NAME plays this match; stand near the table and enter mouse mode to watch") }, false)
            authority.store.state.first { it.games[tableId]?.matchId != matchId }
        }
        leaveRoom(tableId, botId)
        AutotestBotPlayer.leave(bot)
    }

    /**
     * 回報沒有成功的原因。
     *
     * @receiver 指令來源。
     * @param reason 原因。
     * @return 失敗的結果碼。
     */
    private fun CommandSourceStack.fail(reason: String): Int {
        sendFailure(Component.literal(reason))
        return 0
    }

    /**
     * 機器人開房、套用呼叫者的設定、補滿 AI 並開局。
     *
     * @param bot 機器人。
     * @param tableId 牌桌識別碼。
     * @param room 呼叫者原本的房間，沿用它的設定與 AI 策略。
     * @return 開好的場次。任何一步沒有成功時為 null。
     */
    private suspend fun start(bot: ServerPlayer, tableId: Uuid, room: Room): Uuid? {
        val rooms = authority.rooms
        roomService.createFromScreen(tableId, bot)?.join()
        roomService.updateConfig(bot, room.gameConfig)?.join()
        if (rooms.getRoom(tableId)?.gameConfig != room.gameConfig) return null
        val strategies = room.aiPlayerStrategyKeys.values.toList()
        repeat(room.gameConfig.ruleConfig.maxPlayers - 1) { index -> roomService.addAi(bot, strategies.getOrNull(index))?.join() }
        val filled = rooms.getRoom(tableId) ?: return null
        val matchId = Uuid.random()
        val outcome = CompletableDeferred<Outcome<Uuid, RoomError>?>()
        roomService.start(
            player = bot,
            matchId = matchId,
            expectedRoom = filled,
            initialAutomaticControls = mapOf(botId to AutotestServerTable.AUTOMATIC_CONTROLS),
            outcome = outcome,
        )
        return matchId.takeIf { outcome.await() is Outcome.Success }
    }

    /** 程序常駐的指令子樹。 */
    companion object {
        /**
         * 建立旁觀用的開發指令。
         *
         * @param commands 執行時取得所屬存檔處理物件的查找。
         * @return `watch` 指令節點，掛在 `room` 之下。
         */
        fun build(commands: WorldCommands<DebugRoomWatchCommand>): LiteralArgumentBuilder<CommandSourceStack> = literal("watch").executes { context -> commands.execute(context.source) { it.watch(context.source) } }

        /** 參加對局的機器人名稱。 */
        const val BOT_NAME: String = "WatchedPlayer"

        /** 機器人站在牌桌北方多遠，不會進到牌桌的範圍。 */
        private const val STANDING_DISTANCE: Double = 3.0
    }
}
