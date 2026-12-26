package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.event.PublicGameActionIds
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
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.observeWhen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitMatchReturn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitShowcaseTick
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentPrompt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.dispatchAsLocalPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.enableAutomaticPlay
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
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.flower.HongKongFlowerRuleDecisionIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.HongKongGameActionVoiceSoundIds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.world.phys.Vec3
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 在香港麻將驗收開局補花、例牌、花糊，再完整打完一場。
 *
 * - 先中止牌桌上的對局，記下房間原本的設定，再開新的一局載入場景。
 * - 例牌：本人當莊家、起手兩張花，補花後自摸大四喜。檢查補花語音、例牌展示與食糊結算，並截圖。
 * - 花糊：本人起手七張花，在詢問時選擇食糊，檢查結算與回到房間。
 * - 最後從正式開局起由自動操作打完一場一局戰。
 * - 前一段有檢查失敗時不做後面的段落。
 * - 步驟結束時（包括提早結束）中止對局，再把房間改回原本的設定。
 */
internal object AutotestHongKongMatchStep : AutotestStep {
    override val id: String = "hongkong-match"

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        val freed = context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for the Hong Kong opening")
        if (!context.check("The table is a room before the step", freed)) return
        val original = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig
        if (!context.check("The room has settings", original != null)) return
        checkNotNull(original)
        try {
            context.winAfterOpeningFlowers(tableId)
            if (context.checks.any { !it.passed }) return
            context.winWithFlowers(tableId, original)
            if (context.checks.any { !it.passed }) return
            context.playWholeMatch(tableId, original)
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
        if (!check("A game is ready before the Hong Kong opening scenario", ensureGameRunning())) return
        val sounds = AutotestRuntime.peekSounds().size
        if (!loadScenario(SCENARIO_ID)) return

        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val tsumo = waitForAction(BuiltInGameActionIds.TSUMO)
        if (!check("Tsumo is offered after the opening flowers", tsumo != null, offeredActions()) || tsumo == null) return
        val flowers = revealedFlowerCounts(tableId)
        check("The dealer revealed two flowers and one other player revealed one", flowers[playerId] == 2 && flowers.values.sum() == 3, flowers.toString())
        val voices = AutotestRuntime.peekSounds().drop(sounds).count { it.soundId == HongKongGameActionVoiceSoundIds.FLOWER }
        check("Each player's opening flowers are voiced once", voices == 2, "$voices voices")
        tableScreenshots("hong-kong-opening-flowers")
        handScreenshot("hong-kong-opening-flowers-hand")

        val winSounds = AutotestRuntime.peekSounds().size
        if (!check("Tsumo is accepted", submit(tsumo)) || !watchShowcase(tableId)) return
        // 結算面板在展示播放時就已放好，停住世界會讓展示停在半途，所以截完展示才開始觀察面板。
        observeWhen(
            subject = "the Hong Kong win settlement",
            condition = { server -> winSettlement(server, tableId) != null },
            trigger = { true },
            observe = {
                val heard = AutotestRuntime.peekSounds().drop(winSounds).any { it.soundId == HongKongGameActionVoiceSoundIds.TSUMO }
                check("The tsumo call is voiced", heard)
                winSettlementScreenshots("hong-kong-settlement", tableId)
            },
        )
    }

    /**
     * 載入起手七張花的場景，在詢問時選擇食糊，檢查花糊的語音、不攤牌的結算，以及一局戰接著結束並回到房間。
     *
     * 詢問與結算都要截圖，所以先把房間的思考時間改長。
     *
     * @param tableId 牌桌。
     * @param original 房間原本的設定。
     */
    private suspend fun AutotestContext.winWithFlowers(tableId: Uuid, original: GameConfig) {
        val freed = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest starts a fresh game for the flower win")
        if (!check("The table is a room before the flower win", freed)) return
        val long = GameConfig(HongKongRuleConfig(), original.flowConfig.copy(timeControl = ActionTimeControl.VeryLong))
        if (!applyRoomSettings(tableId, long, "The room waits long for decisions")) return
        if (!check("A game is ready before the flower win", ensureGameRunning()) || !loadScenario(FLOWER_WIN_SCENARIO_ID)) return

        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val repository = AutotestWorldServices.services().gameRepository
        val window = awaitCheck("The flower win choice waits for the local player", "the flower win choice") {
            val decision = repository.getGame(tableId)?.pendingRuleDecision
            when {
                decision == null -> AutotestWaitOutcome.Pending("No rule decision yet")
                decision.timing != RuleDecisionTiming.ROUND_START -> AutotestWaitOutcome.Failed("Another rule decision opened: ${decision.timing}")
                decision.step.inputSpecsByPlayerId.keys == setOf(playerId) -> AutotestWaitOutcome.Ready(decision.id)
                else -> AutotestWaitOutcome.Pending("The round start decision does not wait for the local player yet")
            }
        } ?: return
        if (!check("The table is idle before the flower win", waitUntilTableIdle())) return
        val synced = waitUntil { currentPrompt?.ruleDecision != null }
        val choice = currentPrompt?.ruleDecision as? RuleDecisionPromptDto.SingleChoice
        val expected = listOf(PublicGameActionIds.TSUMO, HongKongFlowerRuleDecisionIds.PASS_FLOWER_WIN)
        check("Seven flowers can win or be passed", synced && choice?.optionIds == expected, choice?.optionIds.toString())
        tableScreenshots("hong-kong-flower-win-choice")
        handScreenshot("hong-kong-flower-win-hand")
        val game = checkNotNull(repository.getGame(tableId))
        val sounds = AutotestRuntime.peekSounds().size
        val won = dispatchAsLocalPlayer(
            tableId = tableId,
            playerId = playerId,
            command = GameCommand.SubmitRuleDecision(window, RuleDecisionSubmission.Choice(PublicGameActionIds.TSUMO)),
        )
        if (!check("Winning with seven flowers is accepted", won.accepted, won.outcome.toString())) return
        observeWhen(
            subject = "the flower win settlement",
            condition = { server -> winSettlement(server, tableId) != null },
            trigger = { true },
            observe = {
                val heard = AutotestRuntime.peekSounds().drop(sounds).any { it.soundId == HongKongGameActionVoiceSoundIds.TSUMO }
                check("The flower win is voiced", heard)
                checkFlowerSettlement(tableId)
                winSettlementScreenshots("hong-kong-flower-settlement", tableId)
            },
        )
        checkMatchFinished("The one-hand match ends after the flower win", tableId, game.matchId)
    }

    /**
     * 從正式開局起讓本人自動摸切，打完一場一局戰並回到房間。
     *
     * @param tableId 牌桌。
     * @param original 房間原本的設定。
     */
    private suspend fun AutotestContext.playWholeMatch(tableId: Uuid, original: GameConfig) {
        if (!applyRoomSettings(tableId, original.copy(ruleConfig = HongKongRuleConfig()), "The room plays a one-hand Hong Kong match")) return
        if (!check("A Hong Kong match is ready at the table", ensureGameRunning())) return
        val game = AutotestWorldServices.services().gameRepository.getGame(tableId)
        if (!check("The match uses the Hong Kong rules", game?.tableState?.config is HongKongRuleConfig) || game == null) return
        if (!enableAutomaticPlay(tableId)) return
        checkMatchFinished("The Hong Kong match is played to its end", tableId, game.matchId)
    }

    /**
     * 檢查花糊的結算：不攤手牌，前六張花和最後亮出的一張分開列出。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.checkFlowerSettlement(tableId: Uuid) {
        val winner = onServer { server -> winSettlement(server, tableId)?.winners?.singleOrNull() }
        val tiles = winner?.details.orEmpty().associate { it.id to it.values.size }
        check("The flower win shows no hand", winner != null && winner.handAssetKeys.isEmpty(), winner?.handAssetKeys.toString())
        check(
            name = "The last flower is listed apart from the other six",
            passed = tiles[HongKongWinSettlementIds.FLOWERS_FIELD] == 6 && tiles[HongKongWinSettlementIds.WINNING_FLOWER_FIELD] == 1,
            detail = tiles.toString(),
        )
    }

    /**
     * 等這一場回到房間，檢查它是正常打完而不是中止。中止的對局不會在房間留下結果。
     *
     * @param name 檢查名稱。
     * @param tableId 牌桌。
     * @param matchId 要等的那一場。
     */
    private suspend fun AutotestContext.checkMatchFinished(name: String, tableId: Uuid, matchId: Uuid) {
        val returned = awaitMatchReturn(tableId, matchId)
        val result = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.lastMatchResult
        check(name, returned && result?.matchId == matchId, "returned $returned, result of ${result?.matchId}")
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
        ?.associate { player -> player.id to player.tileAreas[HongKongPlayerTileAreaIds.FLOWERS]?.tiles.orEmpty().size }
        .orEmpty()

    /**
     * 等大四喜的展示出現，標題亮出後截圖。
     *
     * @param tableId 牌桌。
     * @return 展示內容正確而且截到標題時為 true。結果已記為檢查。
     */
    private suspend fun AutotestContext.watchShowcase(tableId: Uuid): Boolean {
        val showcase = awaitCheck("The showcase stage spawns before the settlement panel", "the Hong Kong showcase stage") {
            val entities = client.level?.entitiesForRendering()?.toList().orEmpty()
            val stage = entities.filterIsInstance<WinCelebrationShowcaseEntity>().firstOrNull { it.managedTableId == tableId }
            when {
                stage != null -> AutotestWaitOutcome.Ready(stage)
                entities.any { it is WinSettlementPresentationEntity && it.managedTableId == tableId } -> AutotestWaitOutcome.Failed("The settlement panel spawned without a showcase")
                else -> AutotestWaitOutcome.Pending("No showcase stage yet")
            }
        } ?: return false
        val cue = HongKongWinCelebrationCueIds.limitHand(HongKongFanType.BigFourWinds)
        check("The showcase plays the Big Four Winds title", showcase.wings.singleOrNull()?.cueKey == cue, showcase.wings.toString())
        if (!awaitShowcaseTick(showcase, TITLE_CAPTURE_TICK)) return false
        seatedScreenshot("hong-kong-big-four-winds-title", Vec3(showcase.x, showcase.y, showcase.z))
        return true
    }

    /**
     * 中止牌桌上的對局讓共用牌桌回到房間，房間設定已改變時改回原本的設定。
     *
     * @param tableId 牌桌識別碼。
     * @param original 房間原本的設定。
     */
    private suspend fun AutotestContext.restoreRoom(tableId: Uuid, original: GameConfig) {
        val inRoom = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the Hong Kong match step")
        if (!check("The table is a room at the end of the step", inRoom)) return
        if (AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig != original) {
            applyRoomSettings(tableId, original, "The room uses its original settings")
        }
    }

    /** 步驟中止對局時的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_hongkong_match"

    /** 莊家補花後可以自摸大四喜的場景。 */
    private const val SCENARIO_ID = "mahjongcraft:hongkong/debug/opening_limit_hand"

    /** 莊家起手七張花的場景。 */
    private const val FLOWER_WIN_SCENARIO_ID = "mahjongcraft:hongkong/debug/flower_win"

    /** 標題亮出之後。 */
    private const val TITLE_CAPTURE_TICK = WinCelebrationShowcaseEntity.SHOWCASE_CONTENT_START_TICK + 48L
}
