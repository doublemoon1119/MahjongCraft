package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestServerTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestServerTable.Companion.playerId
import net.minecraft.server.level.ServerPlayer
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid

/**
 * 機器人房主照玩家流程開房、改成牌桌的規則並補滿 AI。
 *
 * @param table 機器人的牌桌。
 * @param bot 機器人玩家。
 * @param tableId 牌桌識別碼。
 * @return 房間已經坐滿時為 true。失敗時已記錄。
 */
internal suspend fun AutotestContext.openBotRoom(table: AutotestServerTable, bot: ServerPlayer, tableId: Uuid): Boolean {
    val created = onServer { server -> AutotestServerTable.rooms(AutotestWorldServices.services(server)).createFromScreen(tableId, bot) }
    if (!awaitJob("The bot's room request finishes", created)) return false
    if (!check("The bot opens a room", botRoom(tableId) != null)) return false
    val config = table.gameConfig(GlobalContext.get(), checkNotNull(botRoom(tableId)).gameConfig)
    val configured = onServer { server -> AutotestServerTable.rooms(AutotestWorldServices.services(server)).updateConfig(bot, config) }
    if (!awaitJob("The bot's settings request finishes", configured)) return false
    if (!check("The room uses ${table.rule}", AutotestServerTable.hasConfig(AutotestWorldServices.services(), tableId, config))) return false
    for (count in 2..config.ruleConfig.maxPlayers) {
        val added = onServer { server -> AutotestServerTable.rooms(AutotestWorldServices.services(server)).addAi(bot, AutotestServerTable.AI_STRATEGY) }
        if (!awaitJob("The bot's request for AI player ${count - 1} finishes", added)) return false
        val players = botRoom(tableId)?.playerIds
        if (!check("AI player ${count - 1} joins the room", players?.size == count, "players $players")) return false
    }
    return true
}

/**
 * 機器人與房間裡的 AI 開一場，種子是牌桌的第一場。
 *
 * @param table 機器人的牌桌。
 * @param bot 機器人玩家。
 * @param tableId 牌桌識別碼。
 * @param botSeat 機器人坐的起家座位，`0` 是起家莊家。
 * @return 開好的那一場；失敗時為 null，已記錄。
 */
internal suspend fun AutotestContext.startBotMatch(table: AutotestServerTable, bot: ServerPlayer, tableId: Uuid, botSeat: Int = 0): Uuid? {
    val runtime = AutotestWorldServices.runtime()
    val members = checkNotNull(runtime.services.roomRepository.getRoom(tableId)).playerIds
    val seatOrder = (members - bot.playerId()).toMutableList().apply { add(botSeat, bot.playerId()) }
    val matchId = Uuid.random()
    val started = onServer { server ->
        // 目前的執行環境與讀取名單時相同，才用這份名單開局。
        val current = AutotestWorldServices.runtime(server)
        if (current === runtime) {
            AutotestServerTable.rooms(current.services).start(player = bot, seatOrder = seatOrder, matchSeed = table.matchSeed(0), matchId = matchId)
        } else {
            null
        }
    }
    if (!awaitJob("The bot's match start finishes", started)) return null
    val game = AutotestWorldServices.services().gameRepository.getGame(tableId)
    return matchId.takeIf { check("The bot starts a match", game?.matchId == matchId, "match ${game?.matchId}") }
}

/**
 * 目前開啟的存檔中這張牌桌的房間。每次使用時查找。
 *
 * @param tableId 牌桌識別碼。
 * @return 房間。還沒開房時為 null。
 */
internal suspend fun botRoom(tableId: Uuid): Room? = AutotestWorldServices.services().roomRepository.getRoom(tableId)
