package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitWhileMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.checkHandOrderAtRest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.enableAutomaticPlay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.handScreenshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.tableScreenshots
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.TaiwanGameActionVoiceSoundIds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 單獨載入台灣麻將的莊家補花場景：本人當莊家、起手一張花。載入後的局首補花把花移到花牌區並補牌，手牌排列與擺放跟著更新，自動摸切打出摸牌位上的牌。
 *
 * - 先中止牌桌上的對局，記下房間原本的設定，再開新的一局載入場景。
 * - 場景把牌桌換成台灣麻將，回到房間後也沿用；步驟結束時（包括提早結束）中止對局，再把房間改回原本的設定，
 *   之後的步驟照常使用原本的規則。
 */
internal object AutotestDealerFlowerStep : AutotestStep {
    override val id: String = "dealer-flower"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        val freed = context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for the dealer flower")
        if (!context.check("The table is a room before the step", freed)) return
        val original = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig
        if (!context.check("The room has settings", original != null)) return
        checkNotNull(original)
        try {
            context.replaceDealerFlower(tableId)
        } finally {
            withContext(NonCancellable) { context.restoreRoom(tableId, original) }
        }
    }

    /**
     * 開新的一局並載入場景，檢查局首補花後的手牌、花牌區與補花語音並截圖。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.replaceDealerFlower(tableId: Uuid) {
        if (!check("A game is ready before the dealer flower scenario", ensureGameRunning())) return
        val sounds = AutotestRuntime.peekSounds().size
        val feedback = runCommand("mahjongcraft debug scenario load $SCENARIO_ID")
        // 指令只排程載入，結果之後才以回饋送回。
        val answered = waitUntil { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" }
        if (!check("The dealer flower scenario loads", answered && feedback.succeeded, detail)) return

        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val repository = AutotestWorldServices.services().gameRepository
        val replaced = waitUntil {
            val game = repository.getGame(tableId)
            val flowers = game?.tableState?.players?.firstOrNull { it.id == playerId }?.tileAreas?.get(TaiwanPlayerTileAreaIds.FLOWERS)?.tiles
            game?.pendingRuleDecision == null && flowers?.size == 1
        }
        val game = repository.getGame(tableId)
        val player = game?.tableState?.players?.firstOrNull { it.id == playerId }
        if (!check("The round-start decision moves the dealer's flower to the flower area", replaced, player?.tileAreas.toString())) return
        val handTiles = player?.hand?.allTiles.orEmpty()
        check("The dealer holds no flower after the replacement", handTiles.none { TaiwanTileTypes.isFlower(it.tile) }, handTiles.toString())
        check("The replacement tile joins the dealer's hand", handTiles.size == DEALER_HAND_SIZE, "${handTiles.size} tiles")
        check("The local player is the dealer", game?.tableState?.let { it.players[it.dealerIndex].id } == playerId)
        if (checkHandOrderAtRest(label = "after the dealer's flower replacement", requireTimeline = true) == null) return
        val voices = AutotestRuntime.peekSounds().drop(sounds).count { it.soundId == TaiwanGameActionVoiceSoundIds.FLOWER }
        check("The opening flower replacement is voiced once", voices == 1, "$voices voices")
        tableScreenshots("dealer-flower-replaced")
        handScreenshot("dealer-flower-replaced-hand")
        val drawn = player?.hand?.lastDrawn
        if (!check("The dealer's last tile stays in the drawn slot after sorting", game != null && drawn != null) || game == null || drawn == null) return
        if (!enableAutomaticPlay(tableId)) return
        awaitWhileMatchAt("Automatic tsumogiri discards the dealer's drawn tile", tableId, game.matchId) {
            val dealer = repository.getGame(tableId)?.tableState?.players?.firstOrNull { it.id == playerId }
            dealer?.discardPile?.entries?.any { it.tile.id == drawn.id } == true
        }
    }

    /**
     * 中止牌桌上的對局讓共用牌桌回到房間，房間設定已改變時改回原本的設定。
     *
     * @param tableId 牌桌識別碼。
     * @param original 房間原本的設定。
     */
    private suspend fun AutotestContext.restoreRoom(tableId: Uuid, original: GameConfig) {
        val inRoom = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the dealer flower step")
        if (!check("The table is a room at the end of the step", inRoom)) return
        if (AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig != original) {
            applyRoomSettings(tableId, original, "The room uses its original settings")
        }
    }

    /** 步驟中止對局時的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_dealer_flower"

    /** 莊家起手有花的場景。 */
    private const val SCENARIO_ID = "mahjongcraft:taiwan/debug/dealer_flower"

    /** 莊家摸開門牌後的手牌張數：十六張加開門牌。補花補進一張，所以補完仍是這個張數。 */
    private const val DEALER_HAND_SIZE = 17
}
