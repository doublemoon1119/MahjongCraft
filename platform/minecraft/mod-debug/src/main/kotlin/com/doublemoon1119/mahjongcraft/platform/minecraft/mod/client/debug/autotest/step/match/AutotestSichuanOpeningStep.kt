package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runAdmitted
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.handScreenshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.tableScreenshots
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server.SichuanRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanRuleModule
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 載入四川麻將的開局，本人當莊家，依序完成換三張與定缺，截圖看選擇時的牌桌與手牌，以及定缺後的牌桌。
 *
 * - 需要前面步驟開好的牌局。場景把牌桌換成四川麻將，之後回到房間也沿用，所以排在其他使用這張牌桌的規則步驟之後。
 * - 本人送出的選擇與電腦玩家逾時時的預設選擇相同；其他座位由電腦玩家自己選。
 */
internal object AutotestSichuanOpeningStep : AutotestStep {
    override val id: String = "sichuan-opening"

    override suspend fun run(context: AutotestContext) {
        if (!context.check("A game is ready before the Sichuan opening scenario", context.ensureGameRunning())) return
        val tableId = checkNotNull(AutotestTable.tableId)
        val feedback = context.runCommand("mahjongcraft debug scenario load $SCENARIO_ID")
        // 指令只排程載入，結果之後才以回饋送回。
        val answered = context.waitUntil { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" }
        if (!context.check("The Sichuan opening scenario loads", answered && feedback.succeeded, detail)) return

        val playerId = checkNotNull(context.client.player).uuid.toKotlinUuid()
        val exchange = context.awaitStep(tableId, playerId, SichuanRuleDecisionResolver.EXCHANGE_STEP) ?: return
        val handBefore = exchange.game.localHandIds(playerId)
        context.check("The local player is the dealer", exchange.game.tableState.dealerPlayerId == playerId)
        context.tableScreenshots("sichuan-exchange")
        context.handScreenshot("sichuan-exchange-hand")
        val given = context.submitDefault(tableId, playerId, exchange) as? RuleDecisionSubmission.Tiles ?: return

        val voidSuit = context.awaitStep(tableId, playerId, SichuanRuleDecisionResolver.VOID_SUIT_STEP) ?: return
        val handAfter = voidSuit.game.localHandIds(playerId)
        context.check(
            name = "The three given tiles left the local hand and three received tiles replaced them",
            passed = given.tileIds.none { it in handAfter } && handAfter.size == handBefore.size,
            detail = "given ${given.tileIds}, before $handBefore, after $handAfter",
        )
        context.tableScreenshots("sichuan-void-suit")
        if (context.submitDefault(tableId, playerId, voidSuit) == null) return

        val finished = context.waitUntil { AutotestWorldServices.services().gameRepository.getGame(tableId)?.pendingRuleDecision == null }
        if (!context.check("The opening decisions finish after the void suit choice", finished)) return
        if (!context.check("The table is idle after the opening decisions", context.waitUntilTableIdle())) return
        context.tableScreenshots("sichuan-void-suit-chosen")
    }

    /**
     * 選擇中的對局與這一步的選擇。
     *
     * @property game 對局。
     * @property decision 等待中的選擇。
     */
    private class OpenStep(val game: Game, val decision: PendingRuleDecision)

    /**
     * 等到局首選擇走到 [stepId]，而且還在等本人送出。
     *
     * @param tableId 牌桌。
     * @param playerId 本人。
     * @param stepId 要等的步驟。
     * @return 對局與選擇。等不到，或選擇已經走到別的步驟或結束時記錄失敗並回傳 null。
     */
    private suspend fun AutotestContext.awaitStep(tableId: Uuid, playerId: Uuid, stepId: String): OpenStep? {
        val repository = AutotestWorldServices.services().gameRepository
        var open: OpenStep? = null
        var seenStepId: String? = null
        waitUntil {
            val game = repository.getGame(tableId)
            val decision = game?.pendingRuleDecision?.takeIf { it.timing == RuleDecisionTiming.ROUND_START }
            seenStepId = decision?.stepId
            open = decision?.takeIf { it.stepId == stepId && playerId in it.inputSpecsByPlayerId && playerId !in it.submissionsByPlayerId }
                ?.let { OpenStep(game, it) }
            open != null || (seenStepId != null && seenStepId != stepId && seenStepId != SichuanRuleDecisionResolver.EXCHANGE_STEP)
        }
        return open.takeIf { check("The Sichuan opening waits for the local player at $stepId", it != null, "current step $seenStepId") }
    }

    /**
     * 以本人身分送出與逾時預設相同的選擇。
     *
     * @param tableId 牌桌。
     * @param playerId 本人。
     * @param open 等待中的選擇。
     * @return 送出的選擇。伺服器拒絕時記錄失敗並回傳 null。
     */
    private suspend fun AutotestContext.submitDefault(tableId: Uuid, playerId: Uuid, open: OpenStep): RuleDecisionSubmission? {
        val config = open.game.tableState.config as SichuanRuleConfig
        val module = SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, config)
        val submission = SichuanRuleDecisionResolver.fallbackSubmission(open.game.tableState, open.decision, playerId, module)
        val accepted = dispatch(tableId, playerId, GameCommand.SubmitRuleDecision(open.decision.id, submission))
        return submission.takeIf { check("The local ${open.decision.stepId} choice is accepted", accepted, submission.toString()) }
    }

    /**
     * 本人目前手上的牌。
     *
     * @param playerId 本人。
     * @return 手牌識別碼。
     */
    private fun Game.localHandIds(playerId: Uuid): Set<Uuid> = tableState.players.first { it.id == playerId }.hand.allTiles.mapTo(mutableSetOf()) { it.id }

    /**
     * 以本機玩家的身分在伺服器送出命令。等到准許遊戲推進才送出，被擋下時等到再次准許後重送。
     *
     * @param tableId 牌桌。
     * @param playerId 本機玩家。
     * @param command 命令。
     * @return 伺服器接受時為 true。
     */
    private suspend fun dispatch(tableId: Uuid, playerId: Uuid, command: GameCommand): Boolean {
        val services = AutotestWorldServices.services()
        val debug = AutotestWorldServices.debug()
        return debug.gameplayAdmission.runAdmitted {
            withContext(services.dispatchers.main) { debug.gameFlowCoordinator.dispatch(tableId, playerId, command).accepted }
        }
    }

    /** 四川麻將開局場景。 */
    private const val SCENARIO_ID = "mahjongcraft:sichuan/debug/opening"
}
