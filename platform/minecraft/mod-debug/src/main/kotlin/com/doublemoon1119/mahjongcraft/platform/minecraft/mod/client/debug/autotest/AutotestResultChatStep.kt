@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiGameLength
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.contents.TranslatableContents
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 打完一場一局戰，檢查客戶端實際收到結果並印出聊天：每一局的結算各一則，終局一則，終局排在最後。
 *
 * - 中止牌桌上的對局，把房間改成一局戰再開一場，本機玩家開啟自動操作，不需要任何輸入就打到終局。
 * - 一局戰可能因連莊或流局重來打不只一局，結算的則數以伺服器上這一場開過的局數為準。
 * - 終局訊息列出的名次與分數和伺服器固定的終局結果相同，本機玩家的名字在其中。
 * - 終局之後牌桌自行回到房間。回房之後伺服器至少再跑兩個 tick（重試待送的結果），之後才送出的聊天到達時，
 *   聊天中的結果則數不變，沒有重印。
 * - 步驟結束時（包括檢查失敗而提早結束時）中止牌桌上的對局，讓共用牌桌回到房間，並還原房間原本的設定。程式例外中斷時不做這個收尾。
 */
internal object AutotestResultChatStep : AutotestStep {
    override val id: String = "result-chat"

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        if (!context.check("The table is a room before the step", context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for a one-hand match"))) return
        val original = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig
        if (!context.check("The room has settings", original != null)) return
        val printed = context.playOneHandMatch(tableId, checkNotNull(original))
        if (printed != null) context.checkNoReprint(tableId, printed)
        val inRoom = context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the result chat step")
        if (!context.check("The table is a room at the end of the step", inRoom)) return
        if (AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig != original) {
            context.applyRoomSettings(tableId, original, "The room uses its original settings")
        }
    }

    /**
     * 把房間改成一局戰，開一場自動打到終局，檢查結果聊天。
     *
     * @param tableId 牌桌識別碼。
     * @param original 房間原本的設定。
     * @return 終局印出時聊天中的結果則數。沒有打到終局印出結果時為 `null`。
     */
    private suspend fun AutotestContext.playOneHandMatch(tableId: Uuid, original: GameConfig): Int? {
        val rule = original.ruleConfig
        if (!check("The table plays riichi", rule is RiichiRuleConfig, rule::class.simpleName)) return null
        val oneHand = original.copy(ruleConfig = (rule as RiichiRuleConfig).copy(gameLength = RiichiGameLength.OneGame))
        if (!applyRoomSettings(tableId, oneHand, "The room plays a one-hand match")) return null
        if (!check("A one-hand match is ready at the table", ensureGameRunning())) return null
        val started = checkNotNull(AutotestWorldServices.services().gameRepository.getGame(tableId))
        // 開局到可以操作之前，這一場的第一局不會結算，所以之後記到的結果都屬於這一場。
        if (!check("The match is still in its first hand", started.tableState.roundSerial == 0 && started.pendingTransition == null, "round ${started.tableState.roundSerial}")) return null
        AutotestRuntime.clearChat()
        if (!enableAutomaticPlay(tableId)) return null

        var ended: Game? = null
        val over = waitUntil(MATCH_TIMEOUT) {
            ended = AutotestWorldServices.services().gameRepository.getGame(tableId)?.takeIf { it.matchId == started.matchId && it.isMatchOver }
            ended != null
        }
        if (!check("The one-hand match plays to its end", over)) return null
        val game = checkNotNull(ended)
        val result = game.matchResult
        if (!check("The ended match has a fixed result", result != null)) return null
        val printed = waitUntil(SYNC_TIMEOUT) { AutotestRuntime.peekChat().any { it.hasKey(MinecraftMessageKeys.RANKING_LINE) } }
        if (!check("The match result is printed in chat", printed)) return null

        val results = resultMessages()
        val rounds = results.count { it.hasKey(MinecraftMessageKeys.ROUND_RESULT_PLAYER_LINE) }
        val matches = results.filter { it.hasKey(MinecraftMessageKeys.RANKING_LINE) }
        check("Every hand of the match prints one round result", rounds == game.tableState.roundSerial + 1, "printed $rounds, hands ${game.tableState.roundSerial + 1}")
        check("The match result prints once", matches.size == 1, "printed ${matches.size}")
        check("The match result is the last result printed", results.lastOrNull()?.hasKey(MinecraftMessageKeys.RANKING_LINE) == true)
        val lines = matches.first().arguments(MinecraftMessageKeys.RANKING_LINE)
        val expected = checkNotNull(result).players.sortedBy { it.rank }.map { listOf(it.rank.toString(), it.finalScore.toString()) }
        check("The match result lists the server's ranks and scores", lines.map { listOf(it[0], it[2]) } == expected, "printed $lines, expected $expected")
        val playerName = checkNotNull(client.player).gameProfile.name
        check("The match result names the local player", lines.any { it[1] == playerName }, "printed $lines")
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        check("The local player is in the match result", result.players.any { it.playerId == playerId })
        return results.size
    }

    /**
     * 等牌桌自行回到房間、伺服器重試過待送的結果並送到客戶端，再確認結果沒有重印。
     *
     * @param tableId 牌桌識別碼。
     * @param printed 終局印出時聊天中的結果則數。
     */
    private suspend fun AutotestContext.checkNoReprint(tableId: Uuid, printed: Int) {
        val returned = waitUntil(ROOM_TIMEOUT) { AutotestWorldServices.services().roomRepository.getRoom(tableId) != null }
        if (!check("The table returns to the room after the match", returned)) return
        val start = onServer { it.tickCount }
        val ticked = waitUntil(SYNC_TIMEOUT) { onServer { it.tickCount } >= start + RETRY_TICKS }
        if (!check("The server retries pending results after the room returns", ticked)) return
        // 同一條連線依序送達：標記訊息出現時，之前排出的結果都已處理完。
        val marker = "Autotest result chat marker ${Uuid.random()}"
        val playerId = checkNotNull(client.player).uuid
        onServer { server -> server.playerList.getPlayer(playerId)?.sendSystemMessage(Component.literal(marker)) }
        val arrived = waitUntil(SYNC_TIMEOUT) { AutotestRuntime.peekChat().any { it.string == marker } }
        if (!check("Results sent before the marker reach the client", arrived)) return
        val after = resultMessages().size
        check("No result is printed again after the table returns to the room", after == printed, "printed $printed, now $after")
    }

    /**
     * 聊天中的局結算與終局訊息，依收到順序。
     *
     * @return 結果訊息。
     */
    private fun resultMessages(): List<Component> = AutotestRuntime.peekChat().filter { it.hasKey(MinecraftMessageKeys.ROUND_RESULT_PLAYER_LINE) || it.hasKey(MinecraftMessageKeys.RANKING_LINE) }

    /**
     * 這則訊息或其中任何部分是否使用 [key] 翻譯。
     *
     * @param key 翻譯鍵。
     * @return 使用時為 true。
     */
    private fun Component.hasKey(key: String): Boolean = parts().any { (it.contents as? TranslatableContents)?.key == key }

    /**
     * 訊息中每個以 [key] 翻譯的部分的參數文字，依出現順序。
     *
     * @param key 翻譯鍵。
     * @return 每個部分的參數文字。
     */
    private fun Component.arguments(key: String): List<List<String>> = parts()
        .mapNotNull { (it.contents as? TranslatableContents)?.takeIf { contents -> contents.key == key } }
        .map { contents -> contents.args.map { argument -> (argument as? Component)?.string ?: argument.toString() } }
        .toList()

    /**
     * 訊息顯示的部分，再接上滑鼠移上去時顯示的說明文字的部分。
     *
     * - 同一段說明掛在好幾個部分上（例如「[詳細]」的括號與文字）時只算一次。
     *
     * @return 全部部分。
     */
    private fun Component.parts(): Sequence<Component> {
        val shown = shownParts().toList()
        val hovers = shown.mapNotNull { it.style.hoverEvent?.getValue(HoverEvent.Action.SHOW_TEXT) }.distinct()
        return shown.asSequence() + hovers.asSequence().flatMap { it.shownParts() }
    }

    /**
     * 訊息本身、後接的部分與翻譯參數中的訊息，依出現順序。
     *
     * @return 顯示的部分。
     */
    private fun Component.shownParts(): Sequence<Component> = sequence {
        yield(this@shownParts)
        (contents as? TranslatableContents)?.args?.forEach { argument -> if (argument is Component) yieldAll(argument.shownParts()) }
        siblings.forEach { yieldAll(it.shownParts()) }
    }

    /** 這一步中止對局時使用的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_result_chat"

    /** 等伺服器套用或客戶端收到結果的最長時間。 */
    private val SYNC_TIMEOUT = 10.seconds

    /** 等終局演出結束、牌桌自行回到房間的最長時間。 */
    private val ROOM_TIMEOUT = 1.minutes

    /** 回房之後等伺服器跑過的 tick 數，期間會重試待送的結果。 */
    private const val RETRY_TICKS = 2

    /** 等一局戰打到終局的最長時間，連莊或流局重來時會打不只一局。 */
    private val MATCH_TIMEOUT = 15.minutes
}
