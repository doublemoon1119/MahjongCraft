@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.logic.rules.taiwan.TaiwanPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.logic.rules.taiwan.tile.TaiwanTileTypes
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.toKotlinUuid

/**
 * 單獨載入台灣麻將的莊家補花場景：本人當莊家、起手一張花。載入後的局首補花把花移到花牌區並補牌，手牌排列與擺放跟著更新。
 *
 * - 需要前面步驟開好的牌局。
 * - 場景把牌桌換成台灣麻將，之後回到房間也沿用，所以排在最後一個使用這張牌桌的步驟之後。
 */
internal object AutotestDealerFlowerStep : AutotestStep {
    override val id: String = "dealer-flower"

    override suspend fun run(context: AutotestContext) {
        if (!context.check("A game is ready before the dealer flower scenario", context.ensureGameRunning())) return
        val tableId = checkNotNull(AutotestTable.tableId)
        val feedback = context.runCommand("mahjongcraft debug scenario load $SCENARIO_ID")
        // 指令只排程載入，結果之後才以回饋送回。
        val answered = context.waitUntil(LOAD_TIMEOUT) { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result within $LOAD_TIMEOUT" }
        if (!context.check("The dealer flower scenario loads", answered && feedback.succeeded, detail)) return

        val playerId = checkNotNull(context.client.player).uuid.toKotlinUuid()
        val repository = AutotestWorldServices.services().gameRepository
        val replaced = context.waitUntil(FLOWER_TIMEOUT) {
            val game = repository.getGame(tableId)
            val flowers = game?.tableState?.players?.firstOrNull { it.id == playerId }?.tileAreas?.get(TaiwanPlayerTileAreaIds.FLOWERS)?.tiles
            game?.pendingRuleDecision == null && flowers?.size == 1
        }
        val game = repository.getGame(tableId)
        val player = game?.tableState?.players?.firstOrNull { it.id == playerId }
        if (!context.check("The round-start decision moves the dealer's flower to the flower area", replaced, player?.tileAreas.toString())) return
        val handTiles = player?.hand?.allTiles.orEmpty()
        context.check("The dealer holds no flower after the replacement", handTiles.none { TaiwanTileTypes.isFlower(it.tile) }, handTiles.toString())
        context.check("The replacement tile joins the dealer's hand", handTiles.size == DEALER_HAND_SIZE, "${handTiles.size} tiles")
        context.check("The local player is the dealer", game?.tableState?.let { it.players[it.dealerIndex].id } == playerId)
        if (context.checkHandOrderAtRest(label = "after the dealer's flower replacement", requireTimeline = true) == null) return
        context.tableScreenshots("dealer-flower-replaced")
    }

    /** 莊家起手有花的場景。 */
    private const val SCENARIO_ID = "mahjongcraft:taiwan/debug/dealer_flower"

    /** 莊家摸開門牌後的手牌張數：十六張加開門牌。補花補進一張，所以補完仍是這個張數。 */
    private const val DEALER_HAND_SIZE = 17

    /** 等場景載入結果的最長時間。比載入指令自己等牌桌空下來的上限更長，失敗時收到的是指令回報的原因。 */
    private val LOAD_TIMEOUT = 3.minutes

    /** 等載入後的局首補花完成的最長時間。 */
    private val FLOWER_TIMEOUT = 60.seconds
}
