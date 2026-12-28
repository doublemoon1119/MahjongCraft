package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.observeWhen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitShowcaseTick
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentPrompt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.dispatchAsLocalPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.handScreenshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.offeredActions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.seatedScreenshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.submit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.tableScreenshots
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitForAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.winSettlement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.winSettlementScreenshots
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationShowcaseEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GuobiaoGameAction
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower.GuobiaoFlowerRuleDecisionIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.GuobiaoGameActionVoiceSoundIds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.world.phys.Vec3
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 載入國標麻將的開局：本人當莊家、起手兩張花，補花後自摸大三元。檢查開局補花、補花語音、大牌展示與和牌結算，並截圖。
 *
 * - 先中止牌桌上的對局，記下房間原本的設定，再開新的一局載入場景。
 * - 之後在可以不補花的場景再開一局：開局把花留著，輪到自己時再逐張補花，補完後同樣可以自摸。
 * - 場景把牌桌換成國標麻將，回到房間後也沿用；步驟結束時（包括提早結束）中止對局，再把房間改回原本的設定。
 */
internal object AutotestGuobiaoOpeningStep : AutotestStep {
    override val id: String = "guobiao-opening"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        val freed = context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for the Guobiao opening")
        if (!context.check("The table is a room before the step", freed)) return
        val original = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig
        if (!context.check("The room has settings", original != null)) return
        checkNotNull(original)
        try {
            context.winAfterOpeningFlowers(tableId)
            context.replaceKeptFlowers(tableId, original)
        } finally {
            withContext(NonCancellable) { context.restoreRoom(tableId, original) }
        }
    }

    /**
     * 開新的一局並載入場景，檢查補花的結果後自摸。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.winAfterOpeningFlowers(tableId: Uuid) {
        if (!check("A game is ready before the Guobiao opening scenario", ensureGameRunning())) return
        val sounds = AutotestRuntime.peekSounds().size
        if (!loadScenario(SCENARIO_ID)) return

        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val tsumo = waitForAction(BuiltInGameActionIds.TSUMO)
        if (!check("Tsumo is offered after the opening flowers", tsumo != null, offeredActions()) || tsumo == null) return
        val flowers = revealedFlowerCounts(tableId)
        check("The dealer revealed two flowers and one other player revealed one", flowers[playerId] == 2 && flowers.values.sum() == 3, flowers.toString())
        val voices = AutotestRuntime.peekSounds().drop(sounds).count { it.soundId == GuobiaoGameActionVoiceSoundIds.FLOWER }
        check("Each player's opening flowers are voiced once", voices == 2, "$voices voices")
        tableScreenshots("guobiao-opening-flowers")
        handScreenshot("guobiao-opening-flowers-hand")

        val winSounds = AutotestRuntime.peekSounds().size
        if (!check("Tsumo is accepted", submit(tsumo)) || !watchShowcase(tableId)) return
        // 結算面板在展示播放時就已放好，停住世界會讓展示停在半途，所以截完展示才開始觀察面板。
        observeWhen(
            subject = "the Guobiao win settlement",
            condition = { server -> winSettlement(server, tableId) != null },
            trigger = { true },
            observe = {
                val heard = AutotestRuntime.peekSounds().drop(winSounds).any { it.soundId == GuobiaoGameActionVoiceSoundIds.TSUMO }
                check("The tsumo call is voiced", heard)
                winSettlementScreenshots("guobiao-settlement", tableId)
            },
        )
    }

    /**
     * 在可以不補花的場景把起手的兩張花留著，輪到自己時再逐張補花，檢查補完之前不能自摸、補完後可以。
     *
     * 開局的選擇與自己的回合都要截圖，所以先把房間的思考時間改長。
     *
     * @param tableId 牌桌。
     * @param original 房間原本的設定。
     */
    private suspend fun AutotestContext.replaceKeptFlowers(tableId: Uuid, original: GameConfig) {
        val freed = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest starts a fresh game for the optional flowers")
        if (!check("The table is a room before the optional flowers", freed)) return
        val long = original.copy(flowConfig = original.flowConfig.copy(timeControl = ActionTimeControl.VeryLong))
        if (!applyRoomSettings(tableId, long, "The room waits long for decisions")) return
        if (!check("A game is ready before the optional flowers", ensureGameRunning()) || !loadScenario(OPTIONAL_SCENARIO_ID)) return

        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val repository = AutotestWorldServices.services().gameRepository
        val window = awaitCheck("The opening flower choice waits for the local player", "the opening flower choice") {
            val decision = repository.getGame(tableId)?.pendingRuleDecision
            when {
                decision == null -> AutotestWaitOutcome.Pending("No rule decision yet")
                decision.timing != RuleDecisionTiming.ROUND_START -> AutotestWaitOutcome.Failed("Another rule decision opened: ${decision.timing}")
                decision.step.inputSpecsByPlayerId.keys == setOf(playerId) -> AutotestWaitOutcome.Ready(decision.id)
                else -> AutotestWaitOutcome.Pending("The round start decision does not wait for the local player yet")
            }
        } ?: return
        if (!check("The table is idle before keeping the flowers", waitUntilTableIdle())) return
        val synced = waitUntil { currentPrompt?.ruleDecision != null }
        val choice = currentPrompt?.ruleDecision as? RuleDecisionPromptDto.SingleChoice
        val expected = listOf(GuobiaoFlowerRuleDecisionIds.REPLACE_ONE_FLOWER, GuobiaoFlowerRuleDecisionIds.REPLACE_ALL_FLOWERS, GuobiaoFlowerRuleDecisionIds.KEEP_FLOWERS)
        check("Two opening flowers can be replaced together, one at a time or kept", synced && choice?.optionIds == expected, choice?.optionIds.toString())
        check("Keeping the opening flowers is the usual skip", choice?.passOptionId == GuobiaoFlowerRuleDecisionIds.KEEP_FLOWERS, choice?.passOptionId)
        check("No turn action is offered in the opening", currentPrompt?.actions.isNullOrEmpty(), offeredActions())
        tableScreenshots("guobiao-optional-flowers-choice")
        val kept = dispatchAsLocalPlayer(
            tableId = tableId,
            playerId = playerId,
            command = GameCommand.SubmitRuleDecision(window, RuleDecisionSubmission.Choice(GuobiaoFlowerRuleDecisionIds.KEEP_FLOWERS)),
        )
        if (!check("Keeping the flowers is accepted", kept.accepted, kept.outcome.toString())) return

        repeat(KEPT_FLOWERS) { revealed ->
            val reveal = waitForAction(GuobiaoGameAction.RevealFlower.id)
            if (!check("Replacing a kept flower is offered with $revealed revealed", reveal != null, offeredActions()) || reveal == null) return
            check("A hand holding a flower cannot win", reveal.prompt.actions.none { it.actionId == BuiltInGameActionIds.TSUMO }, offeredActions())
            val flowers = revealedFlowerCounts(tableId)
            check("Only the other player's flower and $revealed kept flowers are revealed", flowers[playerId] == revealed && flowers.values.sum() == revealed + 1, flowers.toString())
            if (revealed == 0) {
                tableScreenshots("guobiao-optional-flowers-turn")
                handScreenshot("guobiao-optional-flowers-hand")
            }
            if (!check("Replacing a kept flower is accepted", submit(reveal))) return
        }
        val tsumo = waitForAction(BuiltInGameActionIds.TSUMO)
        if (!check("Tsumo is offered after every kept flower is replaced", tsumo != null, offeredActions()) || tsumo == null) return
        check("Both kept flowers are revealed", revealedFlowerCounts(tableId)[playerId] == KEPT_FLOWERS, revealedFlowerCounts(tableId).toString())
        check("Tsumo after replacing the kept flowers is accepted", submit(tsumo))
    }

    /**
     * 載入場景。
     *
     * @param scenarioId 場景識別碼。
     * @return 載入成功時為 true。結果已記為檢查。
     */
    private suspend fun AutotestContext.loadScenario(scenarioId: String): Boolean {
        val feedback = runCommand("mahjongcraft debug scenario load $scenarioId")
        // 指令只排程載入，結果之後才以回饋送回。
        val answered = waitUntil { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" }
        return check("The scenario $scenarioId loads", answered && feedback.succeeded, detail)
    }

    /**
     * 各家已亮出的花牌張數。
     *
     * @param tableId 牌桌。
     * @return 以玩家識別碼對應張數。沒有對局時為空。
     */
    private suspend fun revealedFlowerCounts(tableId: Uuid): Map<Uuid, Int> = AutotestWorldServices.services().gameRepository.getGame(tableId)?.tableState?.players
        ?.associate { player -> player.id to player.tileAreas[GuobiaoPlayerTileAreaIds.FLOWERS]?.tiles.orEmpty().size }
        .orEmpty()

    /**
     * 等大三元的展示出現，標題亮出後截圖。
     *
     * @param tableId 牌桌。
     * @return 展示內容正確而且截到標題時為 true。結果已記為檢查。
     */
    private suspend fun AutotestContext.watchShowcase(tableId: Uuid): Boolean {
        val showcase = awaitCheck("The showcase stage spawns before the settlement panel", "the Guobiao showcase stage") {
            val entities = client.level?.entitiesForRendering()?.toList().orEmpty()
            val stage = entities.filterIsInstance<WinCelebrationShowcaseEntity>().firstOrNull { it.managedTableId == tableId }
            when {
                stage != null -> AutotestWaitOutcome.Ready(stage)
                entities.any { it is WinSettlementPresentationEntity && it.managedTableId == tableId } -> AutotestWaitOutcome.Failed("The settlement panel spawned without a showcase")
                else -> AutotestWaitOutcome.Pending("No showcase stage yet")
            }
        } ?: return false
        val cue = GuobiaoWinCelebrationCueIds.bigHand(GuobiaoFanType.BigThreeDragons)
        check("The showcase plays the Big Three Dragons title", showcase.wings.singleOrNull()?.cueKey == cue, showcase.wings.toString())
        if (!awaitShowcaseTick(showcase, TITLE_CAPTURE_TICK)) return false
        seatedScreenshot("guobiao-big-three-dragons-title", Vec3(showcase.x, showcase.y, showcase.z))
        return true
    }

    /**
     * 中止牌桌上的對局讓共用牌桌回到房間，房間設定已改變時改回原本的設定。
     *
     * @param tableId 牌桌識別碼。
     * @param original 房間原本的設定。
     */
    private suspend fun AutotestContext.restoreRoom(tableId: Uuid, original: GameConfig) {
        val inRoom = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the Guobiao opening step")
        if (!check("The table is a room at the end of the step", inRoom)) return
        if (AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig != original) {
            applyRoomSettings(tableId, original, "The room uses its original settings")
        }
    }

    /** 步驟中止對局時的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_guobiao_opening"

    /** 莊家補花後可以自摸大三元的場景。 */
    private const val SCENARIO_ID = "mahjongcraft:guobiao/debug/opening_flowers"

    /** 可以不補花，補完留著的兩張花後可以自摸大三元的場景。 */
    private const val OPTIONAL_SCENARIO_ID = "mahjongcraft:guobiao/debug/optional_flowers"

    /** 本人起手留著的花牌張數。 */
    private const val KEPT_FLOWERS = 2

    /** 標題亮出之後。 */
    private const val TITLE_CAPTURE_TICK = WinCelebrationShowcaseEntity.SHOWCASE_CONTENT_START_TICK + 48L
}
