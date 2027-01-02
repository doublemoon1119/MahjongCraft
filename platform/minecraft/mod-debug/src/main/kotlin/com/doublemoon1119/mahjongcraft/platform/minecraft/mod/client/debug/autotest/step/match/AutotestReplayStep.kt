package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayFactDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayTransactionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftHistoryConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestClientRunner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.areSeparate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.withSmallInterface
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestHistoryFixtureGeneration
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.dragMouse
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.relayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.scrollScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryQuerySettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayDrawnTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplaySeatViewState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen.HistoryScreenAutomation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen.HistoryScreenAutomationPage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen.HistoryScreenAutomationSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen.HistoryScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.pressKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.pressMouseButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.releaseMouseButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestPhaseTimer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTickMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture.HistoryFixture
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture.HistoryFixtures
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiGameActionVoiceSoundIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server.SichuanRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.TaiwanGameActionVoiceSoundIds
import com.mojang.blaze3d.platform.InputConstants
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.client.gui.screens.Screen
import org.koin.core.context.GlobalContext

/**
 * 以固定內容的測試牌譜檢查牌譜畫面。
 *
 * - 測試牌譜在背景產生，這一步等它們完成，每一份各記一項檢查，見 [AutotestHistoryFixtureGeneration]。
 * - 從牌譜列表依序打開摘要、規則設定、單局事件、牌面與回放，在回放中跳到要檢查的步驟截圖。
 * - 每份測試牌譜照腳本產生，內容固定。
 * - 加速的一輪中，查詢間隔使用設定允許的最短值，牌的動畫以最快的播放速度播放；原速的一輪沿用伺服器的
 *   設定，以一倍速播放。
 * - 要看的步驟依回放中的事件種類找出，不寫死第幾步。
 * - 第一局另外檢查拖曳中重建版面時，舊的拖曳會結束：單局桌況的捲軸遇到改變視窗大小，回放的進度條與場景轉動遇到切換全螢幕或
 *   改變視窗大小。
 */
internal object AutotestReplayStep : AutotestStep {
    override val id: String = "replay"

    override val requires: Set<String> = setOf(AutotestStepIds.HISTORY_FIXTURES)

    /** 這一次執行的分段計時。開始執行前為 null。 */
    private var phases: AutotestPhaseTimer? = null

    override suspend fun run(context: AutotestContext) {
        val timer = AutotestPhaseTimer(id)
        phases = timer
        try {
            context.withShortQueryInterval { runMeasured() }
        } finally {
            phases = null
            context.timings += timer.timing()
        }
    }

    /**
     * 在 [phases] 計入 [phase]。沒有在執行時直接執行。
     *
     * @param T 結果型別。
     * @param phase 段落名稱。
     * @param block 這一段的動作。
     * @return [block] 的結果。
     */
    private suspend fun <T> measured(phase: String, block: suspend () -> T): T {
        val timer = phases ?: return block()
        return timer.measure(phase, block)
    }

    /**
     * 截一張圖，耗時計入 `screenshot` 段。
     *
     * @param name 截圖名稱。
     */
    private suspend fun AutotestContext.shot(name: String) {
        measured(SCREENSHOT) { screenshot(name) }
    }

    /**
     * 打開回放的結算卡片，每一頁各截一張後收起。
     *
     * @param name 截圖名稱。第二頁起在後面接頁碼。
     * @return 卡片打開、至少有一頁、每一頁都翻得到而且收得起來時為 true。
     */
    private suspend fun AutotestContext.shootSettlementCard(name: String): Boolean {
        if (!check("The replay opens its settlement card", automation().automationShowReplaySettlement(shown = true), describe())) return false
        val pages = automation().automationReplaySettlementPageCount()
        if (!check("The replay settlement card has pages", pages > 0, describe())) return false
        for (page in 0 until pages) {
            if (!check("The replay settlement card turns to page ${page + 1}", automation().automationShowReplaySettlementPage(page), describe())) return false
            shot(if (page == 0) name else "$name-page${page + 1}")
        }
        return check("The replay closes its settlement card", automation().automationShowReplaySettlement(shown = false), describe())
    }

    /**
     * 加速的一輪中，以伺服器設定允許的最短查詢間隔執行 [block]，結束時恢復原本的設定；其他時候照原本的設定執行。
     *
     * - 用戶端收到最短間隔之後才執行 [block]。
     * - 恢復之後等用戶端收到原本的間隔才結束，之後的步驟查詢牌譜時不會送得比伺服器接受的更快。取消或拋出例外時只恢復設定，不等用戶端。
     * - 只恢復開始時的伺服器。它已經停止或換掉時不做任何事，設定不會留到下一個世界。
     *
     * @param block 要執行的內容。
     */
    private suspend fun AutotestContext.withShortQueryInterval(block: suspend AutotestContext.() -> Unit) {
        if (AutotestClientRunner.tickMode() != AutotestTickMode.ACCELERATED) return block()
        val server = client.singleplayerServer
        if (!check("An integrated server sets the history query interval", server != null) || server == null) return
        val original = AutotestWorldServices.services(server).configState.current
        try {
            val shortest = original.copy(history = original.history.copy(queryMinimumInterval = MinecraftHistoryConfig.MIN_QUERY_MINIMUM_INTERVAL))
            replaceConfig(shortest)
            if (clientUses(shortest)) block()
        } finally {
            withContext(NonCancellable) {
                if (server.isRunning && client.singleplayerServer === server) replaceConfig(original)
            }
        }
        clientUses(original)
    }

    /**
     * 在伺服器上換掉伺服器設定。
     *
     * @param config 新的設定。
     */
    private suspend fun AutotestContext.replaceConfig(config: MinecraftServerConfig) {
        onServer { server -> AutotestWorldServices.services(server).configState.replace(config) }
    }

    /**
     * 等用戶端收到伺服器設定中的查詢間隔。世界、連線或伺服器換掉或停止時以失敗結束。
     *
     * @param config 伺服器目前的設定。
     * @return 用戶端已使用這個查詢間隔時為 true。
     */
    private suspend fun AutotestContext.clientUses(config: MinecraftServerConfig): Boolean {
        val interval = config.history.queryMinimumInterval
        val settings = GlobalContext.get().get<ClientHistoryQuerySettings>()
        val received = awaitOutcome("the history query interval of the client") {
            if (settings.minimumInterval.value == interval) AutotestWaitOutcome.Ready(Unit) else AutotestWaitOutcome.Pending("The client uses ${settings.minimumInterval.value}")
        }
        return check("The client uses the history query interval $interval", received is AutotestWaitResult.Ready, (received as? AutotestWaitResult.Failed)?.reason)
    }

    /** 產生測試牌譜，依序瀏覽與回放各場對局。 */
    private suspend fun AutotestContext.runMeasured() {
        val context = this
        val matchIds = measured(GENERATE) { context.generatedFixtures() } ?: return
        context.client.setScreen(null)
        if (!context.openAllMatches(matchIds.values, firstPageShot = "list")) return
        automation().automationClose()
        val ponRiichi = matchIds.getValue(HistoryFixtures.RIICHI_PON_RIICHI_IPPATSU_TSUMO)
        if (!context.openAllMatches(matchIds.values, target = ponRiichi)) return
        if (!context.browseMatch(ponRiichi)) return
        if (!context.replayRound(name = "pon-riichi-tsumo", round = 1, targets = PON_RIICHI_TARGETS, checkDrags = true)) return
        automation().automationClose()
        val ronDraw = matchIds.getValue(HistoryFixtures.RIICHI_RON_THEN_EXHAUSTIVE_DRAW)
        if (!context.openAllMatches(matchIds.values, target = ronDraw)) return
        if (!context.openPage("summary of the ron fixture", HistoryScreenAutomationPage.SUMMARY) { it.automationOpenSummary(ronDraw) }) return
        if (!context.replayRound(name = "ron", round = 1, targets = RON_TARGETS)) return
        if (!context.openPage("summary after the ron round", HistoryScreenAutomationPage.SUMMARY) { it.automationBackToSummary() }) return
        if (!context.replayRound(name = "exhaustive-draw", round = 2, targets = DRAW_TARGETS)) return
        automation().automationClose()
        for ((fixture, rounds) in ROUND_TOURS) {
            if (!context.openAllMatches(matchIds.values, target = matchIds.getValue(fixture))) return
            if (!context.replayRounds(matchIds.getValue(fixture), rounds)) return
            automation().automationClose()
        }
    }

    /**
     * 從牌譜列表打開一場對局的摘要，依序回放指定的局，每局看完回到摘要。
     *
     * @param matchId 對局識別碼。
     * @param rounds 要回放的局。
     * @return 全部局都回放完時為 true。
     */
    private suspend fun AutotestContext.replayRounds(matchId: String, rounds: List<RoundTour>): Boolean {
        if (!openPage("summary of $matchId", HistoryScreenAutomationPage.SUMMARY) { it.automationOpenSummary(matchId) }) return false
        for (tour in rounds) {
            if (!replayRound(name = tour.name, round = tour.round, targets = tour.targets)) return false
            if (!openPage("summary after the ${tour.name} round", HistoryScreenAutomationPage.SUMMARY) { it.automationBackToSummary() }) return false
        }
        return true
    }

    /**
     * 等背景產生的全部測試牌譜（見 [AutotestHistoryFixtureGeneration]），每一份各記一項檢查。
     *
     * - `history-fixtures` 步驟沒有執行過時（例如只選了這一步），在這裡開始產生。
     * - 開始之後有步驟離開過世界時產生已經中斷，記下失敗並重新開始。
     *
     * @return 每一份封存的對局識別碼。任何一份失敗或等不到時為 null。
     */
    private suspend fun AutotestContext.generatedFixtures(): Map<HistoryFixture, String>? {
        val server = client.singleplayerServer
        if (!check("An integrated server generates the history fixtures", server != null)) return null
        check("No step interrupted the generation of the history fixtures", !AutotestHistoryFixtureGeneration.isInterrupted(checkNotNull(server)))
        val outcomes = awaitDeferred("the history fixtures", AutotestHistoryFixtureGeneration.start(server))
        if (outcomes !is AutotestWaitResult.Ready) return null.also { check("The history fixtures are generated", passed = false, detail = "$outcomes") }
        val matchIds = outcomes.value.mapValues { (fixture, outcome) ->
            check("Fixture ${fixture.id} is generated and archived", outcome.matchId != null, outcome.failure)
            outcome.matchId
        }
        return matchIds.takeIf { ids -> ids.values.all { it != null } }?.mapValues { (_, id) -> checkNotNull(id) }
    }

    /**
     * 打開牌譜列表並切換成顯示所有人的對局，再往後一頁一頁找：
     *
     * - 沒有 [target] 時找到全部測試牌譜為止，確認它們都在列表中。
     * - 有 [target] 時停在它所在的那一頁，之後可以從這一頁打開它的摘要。
     * - 列表依結束時間由新到舊，一頁 20 場；別的步驟打完的對局可能排在測試牌譜前面。
     *
     * @param matchIds 應該出現在列表中的對局識別碼。
     * @param target 要停在哪一場所在的頁。
     * @param firstPageShot 第一頁載入後截圖的名稱；不截圖時為 null。
     * @return 列表打開，而且找到要找的對局時為 true。
     */
    private suspend fun AutotestContext.openAllMatches(matchIds: Collection<String>, target: String? = null, firstPageShot: String? = null): Boolean = measured(LIST) {
        historyScreens().openFromCommand()
        if (!checkPage("The history list opens", waitForPage(HistoryScreenAutomationPage.LIST))) return@measured false
        if (!check("The history list switches to every match", automation().automationShowAllMatches(), describe())) return@measured false
        var listed = waitForPage(HistoryScreenAutomationPage.LIST)
        if (!checkPage("The history list loads every match", listed)) return@measured false
        firstPageShot?.let { shot(it) }
        val seen = mutableListOf<String>()
        while (true) {
            val page = (listed as AutotestWaitResult.Ready).value.listedMatchIds
            seen += page
            if (if (target != null) target in page else seen.containsAll(matchIds)) break
            if (!automation().automationNextPage()) break
            listed = waitForPage(HistoryScreenAutomationPage.LIST)
            if (!checkPage("The next history list page loads", listed)) return@measured false
        }
        if (target != null) {
            check("The history list has a page with fixture $target", listed.value.listedMatchIds.contains(target), "listed $seen")
        } else {
            check("The history list shows every fixture", seen.containsAll(matchIds), "listed $seen")
        }
    }

    /**
     * 從摘要依序打開規則設定、第一局事件與初始牌面，各截一張圖，最後回到單局事件。
     *
     * @param matchId 對局識別碼。
     * @return 全部畫面都打開時為 true。
     */
    private suspend fun AutotestContext.browseMatch(matchId: String): Boolean {
        if (!openPage("match summary", HistoryScreenAutomationPage.SUMMARY) { it.automationOpenSummary(matchId) }) return false
        shot("summary")
        if (!openPage("rule settings", HistoryScreenAutomationPage.RULE_SETTINGS) { it.automationOpenRuleSettings() }) return false
        shot("rule-settings")
        return openPage("summary again", HistoryScreenAutomationPage.SUMMARY) { it.automationBackToSummary() }
    }

    /**
     * 打開一局的事件、初始牌面與回放，在回放中跳到每個要看的步驟截圖，打開回放的顯示設定，最後回到事件頁，替每個動作收付分數的步驟截圖。
     *
     * @param name 截圖名稱前綴。
     * @param round 局序號。
     * @param targets 要看的步驟與找出它的條件。
     * @param checkDrags 是否檢查單局桌況與回放進度條的拖曳，在改變視窗大小或重建版面時結束。
     * @return 全部步驟都找到並截圖，結束時停在事件頁時為 true。
     */
    private suspend fun AutotestContext.replayRound(name: String, round: Int, targets: List<ReplayTarget>, checkDrags: Boolean = false): Boolean {
        if (!openPage("round $round events", HistoryScreenAutomationPage.ROUND_EVENTS) { it.automationOpenRound(round) }) return false
        shot("$name-events")
        if (!openPage("round $round initial state", HistoryScreenAutomationPage.ROUND_STATE) { it.automationOpenRoundState(null) }) return false
        shot("$name-state")
        if (checkDrags && !checkRoundStateDragEndsOnResize()) return false
        if (!openPage("round $round events again", HistoryScreenAutomationPage.ROUND_EVENTS) { it.automationBackToRound() }) return false
        if (!check("The history round $round replay opens", automation().automationOpenReplay(0), describe())) return false
        val opened = measured("$PAGE:${HistoryScreenAutomationPage.ROUND_REPLAY.name.lowercase()}") { awaitReplay { !it.loading } }
        if (!checkReplay("The history round $round replay loads its first step", opened)) return false
        val loaded = measured(REPLAY_LOAD) { awaitReplay { it.replayTransactions != null } }
        if (!checkReplay("The round $round replay loads its events", loaded)) return false
        // 加速的一輪中以最快的播放速度播放牌的動畫，原速的一輪使用一倍速。
        val fastest = AutotestClientRunner.tickMode() == AutotestTickMode.ACCELERATED
        if (!check("The replay speed is set", automation().automationReplaySpeed(fastest))) return false
        val transactions = checkNotNull(automation().automationSnapshot()?.replayTransactions)
        if (!check("The round $round replay has events", transactions.isNotEmpty(), describe())) return false
        var previous = 0
        for (target in targets) {
            // 每個要看的步驟都在上一個之後；同一種事件出現多次時（例如同一局的幾次槓）依序取用。
            val index = (previous until transactions.size).firstOrNull { transactions[it].facts.any(target.matches) }
            if (!check("The round $round replay has ${target.name}", index != null, describeFacts(transactions))) return false
            val step = checkNotNull(index) + 1
            previous = step
            if (!check("The replay accepts a move to step $step", automation().automationReplayTo(step), describe())) return false
            val shown = measured(REPLAY_STEP) { awaitReplay { it.replayStep == step && it.replayStepReady } }
            if (!checkReplay("The replay shows ${target.name} at step $step", shown)) return false
            if (target.framed) {
                val frames = automation().automationSnapshot()?.replayStepFrames ?: 0
                if (!check("The replay keeps the presented steps of ${target.name}", frames >= 2, "frames=$frames")) return false
                if (!check("The replay accepts a move to step ${step - 1}", automation().automationReplayTo(step - 1), describe())) return false
                if (!checkReplay("The replay settles before ${target.name}", awaitSettledStep(step - 1))) return false
                val soundsBefore = AutotestRuntime.peekSounds().size
                if (!check("The replay moves on to ${target.name}", automation().automationReplayNext(), describe())) return false
                if (!checkReplay("The replay settles at ${target.name}", awaitSettledStep(step))) return false
                val sounds = AutotestRuntime.peekSounds().size - soundsBefore
                if (!check("The replay plays the tile moves of ${target.name}", sounds > 0, "$sounds sounds")) return false
            }
            shot("$name-${target.name.replace(' ', '-')}")
            if (target.seatView != null && !checkSeatView("$name-${target.name.replace(' ', '-')}", target.seatView)) return false
            if (target.tileSeat != null && !checkTileVisibility("$name-${target.name.replace(' ', '-')}", target.tileSeat)) return false
            if (target.withoutWall && !drawn("The replay projects the transparent tiles without a wall") { it.faceDownWallTiles == 0 && it.projectedTiles > 0 }) return false
            if (target.handAnalysis && !checkHandAnalysis("$name-${target.name.replace(' ', '-')}", step)) return false
            if (target.voice != null && !checkCallVoice(target.name, step, target.voice)) return false
            if (target.settlementCard && !shootSettlementCard("$name-${target.name.replace(' ', '-')}-card")) return false
            if (target.roundContinues) {
                val pages = automation().automationReplaySettlementPageCount()
                if (!check("The replay offers no settlement card while the round continues", pages == 0, "pages=$pages")) return false
            }
        }
        if (checkDrags && !checkReplayDragsEndOnRebuild()) return false
        val visibility = automation().automationOpenReplayVisibility()
        if (!check("The replay visibility settings open", visibility)) return false
        shot("$name-visibility")
        client.screen?.onClose()
        val returned = awaitReplay { true }
        if (!checkReplay("The replay returns from its visibility settings", returned)) return false
        if (!check("The replay sound settings open", automation().automationOpenReplaySounds())) return false
        shot("$name-sounds")
        client.screen?.onClose()
        if (!checkReplay("The replay returns from its sound settings", awaitReplay { true })) return false
        // 遊戲面板預設隱藏；打開本局資訊與每一家的玩家資訊截一張，再恢復預設值。
        if (!check("The replay shows its game panels", automation().automationShowReplayPanels(shown = true))) return false
        shot("$name-panels")
        if (checkDrags) {
            if (!checkPlayerPanels(name)) return false
        }
        if (!check("The replay restores its game panels", automation().automationShowReplayPanels(shown = false))) return false
        if (!openPage("round $round events after the replay", HistoryScreenAutomationPage.ROUND_EVENTS) { it.automationBackToRound() }) return false
        // 動作當下收付的分數（例如立直棒）顯示在事件頁那一步的卡片裡；捲到那張卡片截圖。
        val scored = transactions.indices.filter { index -> transactions[index].facts.any { it is HistoryReplayFactDto.ActionScored } }
        for (index in scored) {
            val scrolled = automation().automationScrollRoundEventsTo(index)
            if (!check("The round $round events scroll to the scored step ${index + 1}", scrolled, describe())) return false
            shot("$name-events-step-${index + 1}")
        }
        return true
    }

    /**
     * 檢查某一家的視角：手牌移到鏡頭前面，右鍵拖曳轉動鏡頭後回到桌上，再選一次那一家時轉正，滾輪改變
     * 遠近。結束時回到自由視角。
     *
     * @param name 截圖名稱的開頭。
     * @param seat 觀看的玩家初始座位。
     * @return 全部檢查通過時為 true。
     */
    private suspend fun AutotestContext.checkSeatView(name: String, seat: Int): Boolean {
        if (!check("The replay is viewed from seat $seat", automation().automationViewReplaySeat(seat = seat))) return false
        if (!checkReplay("The hand of seat $seat comes to the camera", awaitSeatView { !it.turned && it.handProgress > 0.0 })) return false
        shot("$name-seat-view")
        val straight = automation().automationReplaySeatView() ?: return check("The seat view is drawn", false)
        val screen = client.screen ?: return check("The replay screen is open", false)
        val (x, y) = automation().automationReplayScene() ?: return check("The seat view can be turned", false)
        screen.pressMouseButton(x, y, InputConstants.MOUSE_BUTTON_RIGHT)
        screen.dragMouse(x + SCENE_DRAG_PIXELS, y, InputConstants.MOUSE_BUTTON_RIGHT, SCENE_DRAG_PIXELS, 0.0)
        screen.releaseMouseButton(x + SCENE_DRAG_PIXELS, y, InputConstants.MOUSE_BUTTON_RIGHT)
        if (!checkReplay("Dragging turns the camera and returns the hand to the table", awaitSeatView { it.turned && it.handProgress == 0.0 && it.yawDegrees != straight.yawDegrees })) return false
        shot("$name-seat-view-turned")
        if (!check("The replay is viewed from seat $seat again", automation().automationViewReplaySeat(seat = seat))) return false
        if (!checkReplay("Choosing the seat again straightens the camera", awaitSeatView { !it.turned && it.handProgress > 0.0 })) return false
        scrollScreen(screen, x, y, -SCENE_ZOOM_NOTCHES)
        if (!checkReplay("The wheel moves the camera away", awaitSeatView { it.distance > straight.distance + SCENE_ZOOM_DISTANCE })) return false
        scrollScreen(screen, x, y, SCENE_ZOOM_NOTCHES)
        if (!checkReplay("The wheel moves the camera back", awaitSeatView { it.distance < straight.distance + SCENE_ZOOM_DISTANCE })) return false
        if (!check("The visibility settings open from seat $seat", automation().automationOpenReplayVisibility())) return false
        shot("$name-seat-visibility")
        client.screen?.onClose()
        if (!checkReplay("The replay returns to seat $seat from its visibility settings", awaitSeatView { !it.turned && it.handProgress > 0.0 })) return false
        return check("The replay returns to the free view after seat $seat", automation().automationViewReplaySeat(seat = null) && automation().automationReplaySeatView() == null)
    }

    /**
     * 等到畫出的牌符合條件，沒有符合時檢查失敗。
     *
     * @param what 檢查的內容。
     * @param ready 畫出的牌要符合的條件。
     * @return 符合時為 true。
     */
    private suspend fun AutotestContext.drawn(what: String, ready: (HistoryReplayDrawnTiles) -> Boolean): Boolean = checkReplay(what, measured(DRAWN) { awaitReplay { automation().automationReplayDrawnTiles()?.let(ready) == true } })

    /**
     * 檢查牌牆與透明牌投影的設定：預設都顯示；隱藏牌牆後只留下翻開的牌，某一家的視角不投影那一家的手牌，關掉投影後桌面上沒有圖案。攤開手牌時不投影。
     * 結束時恢復預設值並回到自由視角。
     *
     * @param name 截圖名稱的開頭。
     * @param seat 截圖時觀看的玩家初始座位。
     * @return 全部檢查通過時為 true。
     */
    private suspend fun AutotestContext.checkTileVisibility(name: String, seat: Int): Boolean {
        if (!drawn("The replay shows the wall and the transparent tiles") { it.faceDownWallTiles > 0 && it.faceUpWallTiles > 0 && it.projectedTiles > 0 }) return false
        val everyHand = automation().automationReplayDrawnTiles()?.projectedTiles ?: 0
        shot("$name-projection")
        if (!check("The replay hides its wall", automation().automationShowReplayTiles(wall = false, projection = true))) return false
        if (!drawn("Only the face-up tiles of the wall stay") { it.faceDownWallTiles == 0 && it.faceUpWallTiles > 0 && it.projectedTiles > 0 }) return false
        shot("$name-hidden-wall")
        if (!check("The replay is viewed from seat $seat without its wall", automation().automationViewReplaySeat(seat = seat))) return false
        if (!checkReplay("The seat view without the wall settles", awaitSeatView { !it.turned && it.handProgress > 0.0 })) return false
        if (!drawn("The seat view projects only the other hands") { it.faceDownWallTiles == 0 && it.projectedTiles in 1..<everyHand }) return false
        shot("$name-hidden-wall-seat-view")
        if (!check("The replay turns its projection off", automation().automationShowReplayTiles(wall = false, projection = false))) return false
        if (!drawn("No transparent tile is projected") { it.projectedTiles == 0 }) return false
        if (!check("The visibility settings list the tiles", automation().automationOpenReplayVisibility())) return false
        shot("$name-tile-visibility")
        client.screen?.onClose()
        if (!checkReplay("The replay returns from its tile visibility settings", awaitReplay { true })) return false
        return check("The replay restores its tiles", automation().automationShowReplayTiles(wall = true, projection = true) && automation().automationViewReplaySeat(seat = null))
    }

    /**
     * 檢查和牌之前的回放列出聽的牌、把會放銃的手牌染紅，而且可以各自關掉。結束時恢復設定，停在檢查的步驟。
     *
     * @param name 截圖名稱的開頭。
     * @param winStep 放銃和牌的步數。
     * @return 全部檢查通過時為 true。
     */
    private suspend fun AutotestContext.checkHandAnalysis(name: String, winStep: Int): Boolean {
        // 放銃的牌打出之後就不在手上，往前找到它還在手上的那一步。
        var found = false
        for (step in winStep - 1 downTo maxOf(0, winStep - DEAL_IN_SEARCH_STEPS)) {
            if (!check("The replay accepts a move to step $step", automation().automationReplayTo(step), describe())) return false
            if (!checkReplay("The replay settles at step $step", awaitSettledStep(step))) return false
            found = automation().automationReplayDrawnTiles()?.let { it.dealInTiles > 0 } == true
            if (found) break
        }
        if (!check("The replay marks the tile that deals in before the win", found, "win at step $winStep")) return false
        if (!check("The replay lists the waits of a player before the win", automation().automationReplayWaitingSeats().isNotEmpty())) return false
        if (!check("The replay shows its floating panels", automation().automationShowReplayPanels(shown = true))) return false
        shot("$name-waits")
        val seat = automation().automationReplayWaitingSeats().first()
        if (!check("The replay is viewed from a waiting seat", automation().automationViewReplaySeat(seat = seat))) return false
        if (!checkReplay("The waiting seat view settles", awaitSeatView { !it.turned })) return false
        shot("$name-waits-seat-view")
        if (!check("The replay hides the waits", automation().automationShowReplayHandAnalysis(waits = false, dealInTiles = true) && automation().automationReplayWaitingSeats().isEmpty())) return false
        if (!drawn("The deal-in marks stay without the waits") { it.dealInTiles > 0 }) return false
        if (!check("The replay hides the deal-in marks", automation().automationShowReplayHandAnalysis(waits = true, dealInTiles = false))) return false
        if (!drawn("No tile is marked") { it.dealInTiles == 0 }) return false
        if (!check("The waits stay without the deal-in marks", automation().automationReplayWaitingSeats().isNotEmpty())) return false
        return check(
            name = "The replay restores its hand analysis",
            passed = automation().automationShowReplayHandAnalysis(waits = true, dealInTiles = true) &&
                automation().automationShowReplayPanels(shown = false) &&
                automation().automationViewReplaySeat(seat = null),
        )
    }

    /**
     * 檢查某一家的視角中的玩家資訊面板：從側邊座位看得到本局資訊，點另一家的面板時改看那一家。結束時回到自由視角。
     *
     * @param name 截圖名稱的開頭。
     * @return 全部檢查通過時為 true。
     */
    private suspend fun AutotestContext.checkPlayerPanels(name: String): Boolean {
        // 側邊座位的視角與桌子的正面垂直，面板要轉向鏡頭才看得到內容。
        if (!check("The replay is viewed from a side seat", automation().automationViewReplaySeat(seat = 1))) return false
        if (!checkReplay("The side seat view settles", awaitSeatView { !it.turned })) return false
        shot("$name-seat-view")
        val screen = client.screen ?: return check("The replay screen is open", false)
        // 全螢幕的範圍較寬，鏡頭可以更靠近牌桌，離開後回到原本的距離。
        val windowed = automation().automationReplaySeatView()?.distance ?: return check("The side seat view is drawn", false)
        screen.pressKey(InputConstants.KEY_F, 0, 0)
        if (!checkReplay("The camera moves closer in full screen", awaitSeatView { it.distance < windowed - SCENE_ZOOM_DISTANCE })) return false
        shot("$name-seat-view-fullscreen")
        screen.pressKey(InputConstants.KEY_F, 0, 0)
        if (!checkReplay("The camera moves back after full screen", awaitSeatView { it.distance > windowed - SCENE_ZOOM_DISTANCE })) return false
        val (seat, point) = listOf(3, 2, 0).firstNotNullOfOrNull { seat -> automation().automationReplayPlayerPanelPoint(seat)?.let { seat to it } }
            ?: return check("Another player's panel is on the screen", false)
        screen.pressMouseButton(point.first, point.second, InputConstants.MOUSE_BUTTON_LEFT)
        screen.releaseMouseButton(point.first, point.second, InputConstants.MOUSE_BUTTON_LEFT)
        val viewed = automation().automationReplayViewedSeat()
        if (!check("Clicking a player's panel changes the seat", viewed == seat, "seat $viewed, expected $seat")) return false
        if (!checkSmallScenePanels(name)) return false
        return check("The replay returns to the free view", automation().automationViewReplaySeat(seat = null))
    }

    /**
     * 檢查場景很小時某一家的視角：本局資訊與每一家的資訊都畫出來，彼此不重疊，點其中一家時改看那一家。
     * 以較大的介面大小讓場景變小，結束時恢復。
     *
     * @param name 截圖名稱的開頭。
     * @return 全部檢查通過時為 true。
     */
    private suspend fun AutotestContext.checkSmallScenePanels(name: String): Boolean = withSmallInterface {
        for (seat in 0 until SEAT_COUNT) {
            if (!check("The small replay is viewed from seat $seat", automation().automationViewReplaySeat(seat = seat))) return@withSmallInterface false
            if (!checkReplay("The small seat view of seat $seat settles", awaitSeatView { !it.turned })) return@withSmallInterface false
            shot("$name-small-seat-$seat")
            val areas = automation().automationReplaySeatPanelAreas()
            if (!check("The panels of the small seat view $seat do not overlap", areas.size == SEAT_COUNT + 1 && areas.areSeparate(), "$areas")) return@withSmallInterface false
            if (!check("The panels of the small seat view $seat are smaller", areas.drop(1).all { it.width() < FULL_PANEL_MINIMUM_WIDTH }, "$areas")) return@withSmallInterface false
        }
        val screen = client.screen ?: return@withSmallInterface check("The small replay screen is open", false)
        val point = automation().automationReplayPlayerPanelPoint(0) ?: return@withSmallInterface check("The panel of seat 0 is on the small screen", false)
        screen.pressMouseButton(point.first, point.second, InputConstants.MOUSE_BUTTON_LEFT)
        screen.releaseMouseButton(point.first, point.second, InputConstants.MOUSE_BUTTON_LEFT)
        val viewed = automation().automationReplayViewedSeat()
        check("Clicking a small panel changes the seat", viewed == 0, "seat $viewed")
    }

    /**
     * 等到某一家的視角中鏡頭與手牌都停下，而且 [ready] 成立，沒有時限。回放已不可能就緒時以失敗結束，見 [awaitReplay]。
     *
     * @param ready 目前的狀態是否就是要等的。
     * @return 等到時為就緒，否則為失敗原因。
     */
    private suspend fun AutotestContext.awaitSeatView(ready: (HistoryReplaySeatViewState) -> Boolean): AutotestWaitResult<Unit> = measured(SEAT_VIEW) {
        awaitReplay { automation().automationReplaySeatView()?.let { it.settled && ready(it) } == true }
    }

    /**
     * 等回放停在一步，而且這一步的動畫播完。回放已不可能就緒時以失敗結束，見 [awaitReplay]。
     *
     * @param step 步數。
     * @return 等到時為就緒，否則為失敗原因。
     */
    private suspend fun AutotestContext.awaitSettledStep(step: Int): AutotestWaitResult<Unit> = measured(ANIMATION) {
        awaitReplay { it.replaySettledStep == step && it.replayStep == step }
    }

    /**
     * 檢查一步的宣告語音：預設不播放；開啟後按下一步到這一步時播放一次，直接跳到這一步時不播放，從前一步跳也一樣。
     * 結束時停在這一步，並關掉宣告語音。
     *
     * @param name 步驟名稱。
     * @param step 步數，從 2 開始。
     * @param soundId 應該播放的語音。
     * @return 全部檢查通過時為 true。
     */
    private suspend fun AutotestContext.checkCallVoice(name: String, step: Int, soundId: String): Boolean {
        /**
         * 停在 [from] 之後換到要檢查的步驟，等動畫播完。
         *
         * @param from 換步前停留的步數。
         * @param next 是否按下一步。否則直接跳到要檢查的步驟。
         * @return 這段期間播放這個語音的次數。換不到時為 null。
         */
        suspend fun voicesFrom(from: Int, next: Boolean): Int? {
            var before = 0
            for (target in listOf(from, step)) {
                before = AutotestRuntime.peekSounds().size
                if (!check("The replay accepts a move to step $target", if (next && target == step) automation().automationReplayNext() else automation().automationReplayTo(target), describe())) return null
                if (!checkReplay("The replay settles at step $target", awaitSettledStep(target))) return null
            }
            return AutotestRuntime.peekSounds().drop(before).count { it.soundId == soundId }
        }
        val silent = voicesFrom(step - 1, next = true) ?: return false
        if (!check("The replay keeps $name silent by default", silent == 0, "$silent voices")) return false
        if (!check("The replay turns its calls on", automation().automationPlayReplayCalls(on = true))) return false
        val voiced = voicesFrom(step - 1, next = true) ?: return false
        val adjacent = voicesFrom(step - 1, next = false) ?: return false
        val jumped = voicesFrom(0, next = false) ?: return false
        automation().automationPlayReplayCalls(on = false)
        return check("The replay voices $name once when it plays forward", voiced == 1, "$voiced voices") &&
            check("The replay does not voice $name when it jumps", adjacent == 0 && jumped == 0, "$adjacent voices from the previous step, $jumped from the start")
    }

    /**
     * 在回放畫面以真實的滑鼠與按鍵事件檢查：按住進度條時切換全螢幕或改變視窗大小，之後移動滑鼠不會換步；放開後重新按下
     * 進度條可以照常換步。
     *
     * @return 全部檢查通過時為 true。
     */
    private suspend fun AutotestContext.checkReplayDragsEndOnRebuild(): Boolean {
        val screen = client.screen
        val stepCount = automation().automationSnapshot()?.replayTransactions.orEmpty().size + 1
        if (!check("The replay has steps to drag across", screen != null && stepCount >= 3, describe())) return false
        checkNotNull(screen)
        val start = 1
        val last = stepCount - 1
        if (!check("The replay accepts a move to step $start", automation().automationReplayTo(start), describe())) return false
        if (!checkReplay("The replay moves to step $start before dragging", awaitReplay { it.replayStep == start && it.replayStepReady })) return false

        /**
         * 按住進度條的起點，執行版面重建，再把滑鼠拖到新版面的終點。
         *
         * @param name 檢查名稱。
         * @param rebuild 重建版面的操作。
         * @return 拖曳後步數不變時為 true。
         */
        fun dragAcross(name: String, rebuild: () -> Unit): Boolean {
            val (pressX, pressY) = automation().automationReplayProgressPoint(start) ?: return check("The replay progress bar is shown before $name", false)
            screen.pressMouseButton(pressX, pressY, InputConstants.MOUSE_BUTTON_LEFT)
            val pressed = automation().automationSnapshot()?.replayStep == start
            rebuild()
            val (dragX, dragY) = automation().automationReplayProgressPoint(last) ?: return check("The replay progress bar is shown after $name", false)
            screen.dragMouse(dragX, dragY, InputConstants.MOUSE_BUTTON_LEFT, dragX - pressX, dragY - pressY)
            val step = automation().automationSnapshot()?.replayStep
            screen.releaseMouseButton(dragX, dragY, InputConstants.MOUSE_BUTTON_LEFT)
            return check("A progress drag ends when $name", pressed && step == start, "step $step, ${describe()}")
        }
        if (!dragAcross("full screen is toggled") { screen.pressKey(InputConstants.KEY_F, 0, 0) }) return false
        screen.pressKey(InputConstants.KEY_F, 0, 0)
        if (!dragAcross("the window is resized") { screen.relayout(client) }) return false
        val (x, y) = automation().automationReplayProgressPoint(last) ?: return check("The replay progress bar is shown again", false)
        screen.pressMouseButton(x, y, InputConstants.MOUSE_BUTTON_LEFT)
        screen.releaseMouseButton(x, y, InputConstants.MOUSE_BUTTON_LEFT)
        if (!check("A new press on the progress bar moves the replay", automation().automationSnapshot()?.replayStep == last, describe())) return false
        return checkSceneDragEndsOnRebuild(screen, start)
    }

    /**
     * 在回放畫面檢查：按住場景轉動時切換全螢幕或改變視窗大小，之後移動滑鼠不會再轉動；重新按下可以照常轉動。
     *
     * @param screen 回放畫面。
     * @param step 檢查時停留的步數，選在沒有結算卡片蓋住場景的步數。
     * @return 全部檢查通過時為 true。
     */
    private suspend fun AutotestContext.checkSceneDragEndsOnRebuild(screen: Screen, step: Int): Boolean {
        if (!check("The replay accepts a move to step $step", automation().automationReplayTo(step), describe())) return false
        if (!checkReplay("The replay moves to step $step before rotating the scene", awaitReplay { it.replayStep == step && it.replayStepReady })) return false

        /**
         * 按住場景中央，執行版面重建，再往右拖曳。
         *
         * @param name 檢查名稱。
         * @param rebuild 重建版面的操作。
         * @return 拖曳後角度不變時為 true。
         */
        fun rotateAcross(name: String, rebuild: () -> Unit): Boolean {
            val (pressX, pressY, before) = automation().automationReplayScene() ?: return check("The replay scene can be rotated before $name", false)
            screen.pressMouseButton(pressX, pressY, InputConstants.MOUSE_BUTTON_LEFT)
            rebuild()
            screen.dragMouse(pressX + SCENE_DRAG_PIXELS, pressY, InputConstants.MOUSE_BUTTON_LEFT, SCENE_DRAG_PIXELS, 0.0)
            val after = automation().automationReplayScene()?.third
            screen.releaseMouseButton(pressX + SCENE_DRAG_PIXELS, pressY, InputConstants.MOUSE_BUTTON_LEFT)
            return check("A scene rotation ends when $name", after == before, "yaw $before -> $after")
        }
        if (!rotateAcross("full screen is toggled") { screen.pressKey(InputConstants.KEY_F, 0, 0) }) return false
        screen.pressKey(InputConstants.KEY_F, 0, 0)
        if (!rotateAcross("the window is resized") { screen.relayout(client) }) return false
        val (x, y, before) = automation().automationReplayScene() ?: return check("The replay scene can be rotated again", false)
        screen.pressMouseButton(x, y, InputConstants.MOUSE_BUTTON_LEFT)
        screen.dragMouse(x + SCENE_DRAG_PIXELS, y, InputConstants.MOUSE_BUTTON_LEFT, SCENE_DRAG_PIXELS, 0.0)
        val after = automation().automationReplayScene()?.third
        screen.releaseMouseButton(x + SCENE_DRAG_PIXELS, y, InputConstants.MOUSE_BUTTON_LEFT)
        return check("A new press on the scene rotates it", after != null && after != before, "yaw $before -> $after")
    }

    /**
     * 在單局桌況畫面檢查：按住捲軸時改變視窗大小，之後移動滑鼠不會再捲動；重新按下可以照常捲動。先展開牌牆讓內容需要捲動，
     * 檢查完收起。
     *
     * @return 全部檢查通過時為 true。
     */
    private fun AutotestContext.checkRoundStateDragEndsOnResize(): Boolean {
        val screen = client.screen ?: return check("The round state screen is shown", false)
        if (!check("The round state wall expands", automation().automationExpandRoundStateWall(expanded = true))) return false
        val passed = checkRoundStateScrollbar(screen)
        return check("The round state wall collapses", automation().automationExpandRoundStateWall(expanded = false)) && passed
    }

    /**
     * 按住單局桌況的捲軸，改變視窗大小後拖曳，再重新按下拖曳。
     *
     * @param screen 單局桌況畫面。
     * @return 全部檢查通過時為 true。
     */
    private fun AutotestContext.checkRoundStateScrollbar(screen: Screen): Boolean {
        val (x, y, before) = automation().automationRoundStateScrollbar() ?: return check("The round state content can be scrolled", false, describe())
        screen.pressMouseButton(x, y, InputConstants.MOUSE_BUTTON_LEFT)
        val pressed = automation().automationRoundStateScrollbar()?.third
        screen.relayout(client)
        screen.dragMouse(x, y + SCROLLBAR_DRAG_PIXELS, InputConstants.MOUSE_BUTTON_LEFT, 0.0, SCROLLBAR_DRAG_PIXELS)
        val dragged = automation().automationRoundStateScrollbar()?.third
        screen.releaseMouseButton(x, y + SCROLLBAR_DRAG_PIXELS, InputConstants.MOUSE_BUTTON_LEFT)
        if (!check("A scrollbar drag ends when the round state screen is resized", dragged == pressed, "scroll $before, pressed $pressed, dragged $dragged")) return false
        val (againX, againY, start) = automation().automationRoundStateScrollbar() ?: return check("The round state content can be scrolled again", false)
        screen.pressMouseButton(againX, againY, InputConstants.MOUSE_BUTTON_LEFT)
        screen.dragMouse(againX, againY + SCROLLBAR_DRAG_PIXELS, InputConstants.MOUSE_BUTTON_LEFT, 0.0, SCROLLBAR_DRAG_PIXELS)
        val scrolled = automation().automationRoundStateScrollbar()?.third
        screen.releaseMouseButton(againX, againY + SCROLLBAR_DRAG_PIXELS, InputConstants.MOUSE_BUTTON_LEFT)
        return check("A new press on the round state scrollbar scrolls it", scrolled != null && scrolled > start, "scroll $start -> $scrolled")
    }

    /**
     * 執行一個切換頁面的操作，等新頁面載入完成。
     *
     * @param name 檢查名稱。
     * @param page 應該切換到的頁面。
     * @param action 切換的操作。
     * @return 操作被接受而且新頁面載入完成時為 true。
     */
    private suspend fun AutotestContext.openPage(name: String, page: HistoryScreenAutomationPage, action: (HistoryScreenAutomation) -> Boolean): Boolean {
        if (!check("The history accepts opening the $name", action(automation()), describe())) return false
        return checkPage("The history $name opens", measured("$PAGE:${page.name.lowercase()}") { waitForPage(page) })
    }

    /**
     * 把頁面等待的結果記為一項檢查。
     *
     * @param name 檢查的名稱。
     * @param result 等待的結果。
     * @return 等到時為 true。
     */
    private fun AutotestContext.checkPage(name: String, result: AutotestWaitResult<HistoryScreenAutomationSnapshot>): Boolean = check(name, passed = result is AutotestWaitResult.Ready, detail = (result as? AutotestWaitResult.Failed)?.let { "${it.reason}; ${describe()}" })

    /**
     * 等牌譜瀏覽切換到指定頁面並載入完成，沒有時限。開啟要求還沒處理時繼續等；頁面的切換在操作當下就完成。
     * 頁面已不可能載入時以失敗結束：
     * - 牌譜畫面沒有開啟，也沒有還沒處理的開啟要求，例如要求被放棄或畫面已關閉；
     * - 牌譜畫面在別的頁面；
     * - 那一頁的查詢失敗；
     * - 世界、連線或伺服器換掉或停止，見 [AutotestContext.awaitOutcome]。
     *
     * @param page 頁面。
     * @return 等待的結果，載入完成時帶著那時的狀態。
     */
    private suspend fun AutotestContext.waitForPage(page: HistoryScreenAutomationPage): AutotestWaitResult<HistoryScreenAutomationSnapshot> = awaitOutcome(operation = "the history ${page.name.lowercase()} page") {
        val snapshot = automation().automationSnapshot()
        when {
            snapshot == null && automation().automationOpenPending() -> AutotestWaitOutcome.Pending("The history screen opens at the next client tick")
            snapshot == null -> AutotestWaitOutcome.Failed("The history screen is not open")
            snapshot.page != page -> AutotestWaitOutcome.Failed("The history screen shows ${snapshot.page}")
            snapshot.loading -> AutotestWaitOutcome.Pending("The page is loading")
            snapshot.failed -> AutotestWaitOutcome.Failed("The history ${page.name.lowercase()} page failed to load")
            else -> AutotestWaitOutcome.Ready(snapshot)
        }
    }

    /**
     * 在回放頁等到 [ready] 成立，沒有時限。回放已不可能就緒時以失敗結束：
     * - 牌譜畫面關閉，或離開回放頁；
     * - 目前這一步或整局事件讀取失敗；
     * - 世界、連線或伺服器換掉或停止，見 [AutotestContext.awaitOutcome]。
     *
     * @param ready 回放目前的狀態是否就是要等的。
     * @return 等到時為就緒，否則為失敗原因。
     */
    private suspend fun AutotestContext.awaitReplay(ready: (HistoryScreenAutomationSnapshot) -> Boolean): AutotestWaitResult<Unit> = awaitOutcome(operation = "the round replay") {
        val snapshot = automation().automationSnapshot()
        when {
            snapshot == null -> AutotestWaitOutcome.Failed("The history screen closed")
            snapshot.page != HistoryScreenAutomationPage.ROUND_REPLAY -> AutotestWaitOutcome.Failed("The history screen left the replay for ${snapshot.page}")
            snapshot.failed -> AutotestWaitOutcome.Failed("The replay failed to load")
            ready(snapshot) -> AutotestWaitOutcome.Ready(Unit)
            else -> AutotestWaitOutcome.Pending("Step ${snapshot.replayStep}, ready ${snapshot.replayStepReady}")
        }
    }

    /**
     * 把回放等待的結果記為一項檢查。
     *
     * @param name 檢查的名稱。
     * @param result 等待的結果。
     * @return 等到時為 true。
     */
    private fun AutotestContext.checkReplay(name: String, result: AutotestWaitResult<Unit>): Boolean = check(name, passed = result is AutotestWaitResult.Ready, detail = (result as? AutotestWaitResult.Failed)?.let { "${it.reason}; ${describe()}" })

    /**
     * 目前牌譜瀏覽狀態的說明，放在檢查失敗的細節中。
     *
     * @return 說明文字。
     */
    private fun AutotestContext.describe(): String = "screen ${client.screen?.javaClass?.simpleName}, state ${automation().automationSnapshot()?.copy(replayTransactions = null)}"

    /**
     * 回放中全部事件的種類，放在找不到步驟時的細節中。
     *
     * @param transactions 回放的交易。
     * @return 說明文字。
     */
    private fun describeFacts(transactions: List<HistoryReplayTransactionDto>): String = transactions.joinToString { transaction ->
        transaction.facts.joinToString("+") { fact -> if (fact is HistoryReplayFactDto.KnownAction) "${fact.typeKey}:${fact.actionType}:${fact.extensionTypeId}" else fact.typeKey }
    }

    /**
     * 操作牌譜畫面的入口。
     *
     * @return 入口。
     */
    private fun automation(): HistoryScreenAutomation = historyScreens()

    /**
     * 牌譜畫面的開啟入口，與玩家執行開啟牌譜的指令相同。
     *
     * @return 牌譜畫面的開啟入口。
     */
    private fun historyScreens(): HistoryScreenController = GlobalContext.get().get<HistoryScreenController>()

    /**
     * 回放中要看的一個步驟。
     *
     * @property name 截圖與檢查使用的名稱。
     * @property framed 這一步的交易在對局中是否分成幾段呈現，回放要帶著這些段落依序播放，例如槓後補牌。
     * @property settlementCard 是否打開結算卡片，每一頁各截一張。
     * @property roundContinues 這一步之後本局還會繼續，結算卡片還不能打開。
     * @property seatView 另外從這個初始座位的視角截一張圖。不需要時為 null。
     * @property tileSeat 檢查牌牆與透明牌投影的設定，並從這個初始座位的視角截圖。不需要時為 null。
     * @property withoutWall 檢查沒有畫出牌牆，仍有透明牌的投影。
     * @property handAnalysis 檢查這一步之前各家聽的牌與會放銃的牌。
     * @property voice 往後播到這一步時應該播放一次的宣告語音。不檢查時為 null。
     * @property matches 找出這一步的條件。
     */
    private class ReplayTarget(
        val name: String,
        val framed: Boolean = false,
        val settlementCard: Boolean = false,
        val roundContinues: Boolean = false,
        val seatView: Int? = null,
        val tileSeat: Int? = null,
        val withoutWall: Boolean = false,
        val handAnalysis: Boolean = false,
        val voice: String? = null,
        val matches: (HistoryReplayFactDto) -> Boolean,
    )

    /** 碰、立直與一發自摸那一局要看的步驟。 */
    private val PON_RIICHI_TARGETS = listOf(
        ReplayTarget("pon") { it is HistoryReplayFactDto.KnownAction && it.actionType.contains("pon", ignoreCase = true) },
        ReplayTarget("riichi", seatView = 1, voice = RiichiGameActionVoiceSoundIds.RIICHI) { it is HistoryReplayFactDto.KnownAction && it.extensionTypeId.orEmpty().contains("riichi") },
        ReplayTarget("tsumo") { it is HistoryReplayFactDto.KnownAction && it.actionType == "tsumo" },
        ReplayTarget("settlement") { it.typeKey == ROUND_COMPLETED },
    )

    /** 榮和那一局要看的步驟。 */
    private val RON_TARGETS = listOf(
        ReplayTarget("ron discard", tileSeat = 1) { it is HistoryReplayFactDto.KnownAction && it.actionType == "discard" },
        ReplayTarget("ron", handAnalysis = true) { it.typeKey == WIN_SETTLED },
        ReplayTarget("settlement") { it.typeKey == ROUND_COMPLETED },
    )

    /** 從和牌往前找放銃的牌還在手上的步驟時，最多往前幾步。 */
    private const val DEAL_IN_SEARCH_STEPS = 4

    /** 流局那一局要看的步驟。 */
    private val DRAW_TARGETS = listOf(ReplayTarget("exhaustive draw") { it.typeKey == ROUND_COMPLETED })

    /** 一局的結算。 */
    private val SETTLEMENT = ReplayTarget("settlement", settlementCard = true) { it.typeKey == ROUND_COMPLETED }

    /** 本局還會繼續的自摸，結算卡片要等本局結果確定才出現。 */
    private val CONTINUING_TSUMO = ReplayTarget("continuing tsumo", roundContinues = true) {
        it is HistoryReplayFactDto.KnownAction && it.actionType == "tsumo"
    }

    /** 胡牌後判定本局繼續，倒下的手牌收起來。 */
    private val HAND_PUT_AWAY = ReplayTarget("round continues", roundContinues = true) {
        it is HistoryReplayFactDto.WinContinuation && it.roundContinues
    }

    /** 換三張時第一家選好，三張牌蓋著放在面前。 */
    private val EXCHANGE_LAID = ReplayTarget("exchange laid") { it is HistoryReplayFactDto.RuleDecision && it.stepId == SichuanRuleDecisionResolver.EXCHANGE_STEP && it.actorSeat != null }

    /** 四家都選好，三張牌移到下家面前、收進手牌並理牌。 */
    private val EXCHANGED = ReplayTarget("exchanged", framed = true) {
        it is HistoryReplayFactDto.RuleDecision && it.stepId == SichuanRuleDecisionResolver.EXCHANGE_STEP && it.nextStepId == SichuanRuleDecisionResolver.VOID_SUIT_STEP
    }

    /** 自摸。 */
    private val TSUMO = ReplayTarget("tsumo") { it is HistoryReplayFactDto.KnownAction && it.actionType == "tsumo" }

    /**
     * 回放一局時要看的步驟。
     *
     * @property name 截圖名稱前綴。
     * @property round 局序號。
     * @property targets 要看的步驟。
     */
    private class RoundTour(val name: String, val round: Int, val targets: List<ReplayTarget>)

    /**
     * 指定動作種類的步驟。
     *
     * @param name 截圖與檢查使用的名稱。
     * @param actionType 動作種類。
     * @param framed 這一步的交易在對局中是否分成幾段呈現。
     * @return 要看的步驟。
     */
    private fun action(name: String, actionType: String, framed: Boolean = false) = ReplayTarget(name, framed) { it is HistoryReplayFactDto.KnownAction && it.actionType == actionType }

    /** 開局補花的事件種類。 */
    private const val FLOWER_REPLACEMENT = "tile_replacement_round_resolved"

    /** 由規則效果結束一局的花牌和牌。 */
    private val FLOWER_WIN = ReplayTarget("flower win") { it.typeKey == "rule_effect_resolved" || it.typeKey == WIN_SETTLED }

    /** 其餘測試牌譜各自要回放的局。 */
    private val ROUND_TOURS: List<Pair<HistoryFixture, List<RoundTour>>> = listOf(
        HistoryFixtures.RIICHI_WITHOUT_WALL_RON to listOf(
            element = RoundTour(
                name = "without-wall",
                round = 1,
                targets = listOf(
                    ReplayTarget("ron discard", withoutWall = true) { it is HistoryReplayFactDto.KnownAction && it.actionType == "discard" },
                    ReplayTarget("ron") { it.typeKey == WIN_SETTLED },
                    SETTLEMENT,
                ),
            ),
        ),
        HistoryFixtures.RIICHI_CALLS_AND_KANS to listOf(
            element = RoundTour(
                name = "calls-kans",
                round = 1,
                targets = listOf(
                    action("closed kan", "kan", framed = true),
                    action("pon", "pon"),
                    action("chi", "chi"),
                    action("added kan", "kan", framed = true),
                    action("open kan", "kan", framed = true),
                    TSUMO,
                    SETTLEMENT,
                ),
            ),
        ),
        HistoryFixtures.RIICHI_DOUBLE_RON_PAO_KYUUSHU to listOf(
            RoundTour(name = "double-ron", round = 1, targets = listOf(ReplayTarget("double ron") { it.typeKey == WIN_SETTLED }, SETTLEMENT)),
            RoundTour(name = "kyuushu", round = 2, targets = listOf(SETTLEMENT)),
            RoundTour(
                name = "pao",
                round = 3,
                targets = listOf(action("white pon", "pon"), action("green pon", "pon"), action("red pon", "pon"), TSUMO, SETTLEMENT),
            ),
        ),
        HistoryFixtures.THREE_PLAYER_RIICHI_PULL_NORTH_TSUMO to listOf(
            element = RoundTour(
                name = "pull-north",
                round = 1,
                targets = listOf(
                    ReplayTarget("pull north") { it is HistoryReplayFactDto.KnownAction && it.extensionTypeId.orEmpty().contains("pull_north") },
                    TSUMO,
                    SETTLEMENT,
                ),
            ),
        ),
        HistoryFixtures.TAIWAN_FLOWERS_TSUMO_RON_DRAW to listOf(
            RoundTour(
                name = "taiwan-flowers",
                round = 1,
                targets = listOf(
                    ReplayTarget("dealt flower") { it.typeKey == FLOWER_REPLACEMENT },
                    ReplayTarget("drawn flower", voice = TaiwanGameActionVoiceSoundIds.FLOWER) { it is HistoryReplayFactDto.KnownAction && it.extensionTypeId.orEmpty().contains("reveal_flower") },
                    TSUMO,
                    SETTLEMENT,
                ),
            ),
            RoundTour(name = "taiwan-ron", round = 2, targets = listOf(ReplayTarget("ron") { it.typeKey == WIN_SETTLED }, SETTLEMENT)),
            RoundTour(name = "taiwan-draw", round = 3, targets = listOf(SETTLEMENT)),
        ),
        HistoryFixtures.TAIWAN_EIGHT_FLOWERS_AND_ROBBING to listOf(
            RoundTour(name = "eight-flowers", round = 1, targets = listOf(FLOWER_WIN)),
            RoundTour(name = "seven-rob-one", round = 2, targets = listOf(FLOWER_WIN)),
        ),
        HistoryFixtures.SICHUAN_KANS_CONTINUING_WIN_AND_CHECKS to listOf(
            element = RoundTour(
                name = "sichuan",
                round = 1,
                targets = listOf(action("open kan", "kan", framed = true), CONTINUING_TSUMO, HAND_PUT_AWAY, action("closed kan", "kan", framed = true), SETTLEMENT),
            ),
        ),
        HistoryFixtures.SICHUAN_BLOOD_FLOW_WIN to listOf(
            element = RoundTour(name = "sichuan-blood-flow", round = 1, targets = listOf(EXCHANGE_LAID, EXCHANGED, CONTINUING_TSUMO, HAND_PUT_AWAY)),
        ),
    )

    /** 一局結束的事件種類。 */
    private const val ROUND_COMPLETED = "round_completed"

    /** 和牌結算的事件種類。 */
    private const val WIN_SETTLED = "win_settled"

    /** 檢查場景轉動時往右拖曳的距離。 */
    private const val SCENE_DRAG_PIXELS = 60.0

    /** 某一家的視角中滾輪縮小的格數。 */
    private const val SCENE_ZOOM_NOTCHES = 3.0

    /** 沒有縮小時各家資訊的最小寬度。 */
    private const val FULL_PANEL_MINIMUM_WIDTH = 96

    /** 測試牌譜的座位數。 */
    private const val SEAT_COUNT = 4

    /** 滾輪縮小後鏡頭至少要多遠離的距離。 */
    private const val SCENE_ZOOM_DISTANCE = 0.1

    /** 檢查捲軸拖曳時往下拖曳的距離。 */
    private const val SCROLLBAR_DRAG_PIXELS = 30.0

    /** 分段計時：產生測試牌譜並等它封存。 */
    private const val GENERATE = "generate"

    /** 分段計時：打開牌譜列表、切換成所有人的對局，等列表就緒後檢查測試牌譜都在。 */
    private const val LIST = "list"

    /** 分段計時：切換頁面後等新頁面載入完成（畫面切到該頁，且不在載入中或已失敗）。實際名稱後面接頁面種類。 */
    private const val PAGE = "page"

    /** 分段計時：回放頁面就緒後，等事件列表出現。 */
    private const val REPLAY_LOAD = "replayLoad"

    /** 分段計時：要求跳到回放的某一步，等畫面停在那一步而且 `replayStepReady`。 */
    private const val REPLAY_STEP = "replayStep"

    /** 分段計時：等回放停在一步而且動畫播完。 */
    private const val ANIMATION = "animation"

    /** 分段計時：等某一家的視角中鏡頭與手牌停下。 */
    private const val SEAT_VIEW = "seatView"

    /** 分段計時：等畫出的牌符合條件。 */
    private const val DRAWN = "drawn"

    /** 分段計時：截圖。 */
    private const val SCREENSHOT = "screenshot"
}
