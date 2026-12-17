package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.checkHandOrderAtRest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.handScreenshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.tableScreenshots
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes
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
        val answered = context.waitUntil { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" }
        if (!context.check("The dealer flower scenario loads", answered && feedback.succeeded, detail)) return

        val playerId = checkNotNull(context.client.player).uuid.toKotlinUuid()
        val repository = AutotestWorldServices.services().gameRepository
        val replaced = context.waitUntil {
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
        context.handScreenshot("dealer-flower-replaced-hand")
    }

    /** 莊家起手有花的場景。 */
    private const val SCENARIO_ID = "mahjongcraft:taiwan/debug/dealer_flower"

    /** 莊家摸開門牌後的手牌張數：十六張加開門牌。補花補進一張，所以補完仍是這個張數。 */
    private const val DEALER_HAND_SIZE = 17
}
