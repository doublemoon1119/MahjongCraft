package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitWhileMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.restorePlayerRoom
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestBotPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.room.DebugRoomWatchCommand
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 旁觀用的開發指令：房主執行後由機器人玩家接手開局，自己不在對局中；對局結束後機器人解散房間並離開。
 */
internal object AutotestRoomWatchStep : AutotestStep {
    override val id: String = "room-watch"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null) || tableId == null) return
        if (!context.check("The table is a room before the step", context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest prepares a room to watch"))) return
        val config = roomSettings(tableId)
        if (!context.check("The room has settings", config != null) || config == null) return
        try {
            context.watch(tableId, config)
        } finally {
            withContext(NonCancellable) { context.restorePlayerRoom(tableId, config) }
        }
    }

    /**
     * 執行指令、確認對局進行，再中止對局並確認機器人收拾乾淨。
     *
     * @param tableId 牌桌。
     * @param config 房主原本的設定。
     */
    private suspend fun AutotestContext.watch(tableId: Uuid, config: GameConfig) {
        if (!runCheckedCommand("mahjongcraft debug room watch")) return
        val botId = AutotestBotPlayer.playerIdOf(DebugRoomWatchCommand.BOT_NAME)
        val games = AutotestWorldServices.services().gameRepository
        if (!check("The bot plays at the table", waitUntil { games.getGame(tableId)?.tableState?.players?.any { it.id == botId } == true })) return
        val game = checkNotNull(games.getGame(tableId))
        check("The player only watches", game.tableState.players.none { it.id == client.player?.uuid?.toKotlinUuid() })
        check("The match keeps the settings of the room", game.tableState.config == config.ruleConfig)
        awaitWhileMatchAt("The match goes on by itself", tableId, game.matchId) { games.getGame(tableId)?.tableState?.discardOrder?.size?.let { it >= WATCHED_DISCARDS } == true }
        AutotestWorldServices.debug().matchAbort.abortMatch(venueId = tableId, matchId = game.matchId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the watched match")
        check("The bot leaves after the match", waitUntil { onServer { server -> server.playerList.getPlayerByName(DebugRoomWatchCommand.BOT_NAME) == null } })
        check("The room of the bot is closed", waitUntil { roomSettings(tableId) == null })
    }

    /**
     * 牌桌上的房間使用的設定。
     *
     * @param tableId 牌桌。
     * @return 設定。沒有房間時為 null。
     */
    private suspend fun roomSettings(tableId: Uuid): GameConfig? = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig

    /** 步驟中止對局時的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_room_watch"

    /** 至少打出幾張牌才算對局有在進行。 */
    private const val WATCHED_DISCARDS = 4
}
