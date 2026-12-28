package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.arguments
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.hasKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.checkHandOrderAtRest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentMatchTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentPrompt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.dispatchAsLocalPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.handScreenshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.setAutoSort
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.tableScreenshots
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.PlayerDecisionHudController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handorder.ClientAutoSortHandPreferenceService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientDecisionPromptStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileSelectionConfirmEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server.SichuanRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanRuleModule
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPublicIndicatorIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.world.InteractionResult
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 載入四川麻將的開局，本人當莊家，依序完成換三張與定缺，截圖看選擇時的牌桌與手牌，以及定缺後的牌桌；再載入一次，讓換三張逾時。
 *
 * - 需要前面步驟開好的牌局。場景把牌桌換成四川麻將，之後回到房間也沿用，所以排在其他使用這張牌桌的規則步驟之後。
 * - 換三張以玩家的方式操作：開始選牌、右鍵手牌、右鍵確認面板。選了一張萬子之後別的花色不能再選，選滿三張同花色後送出。
 * - 第二次載入時開始選牌但不送出，等換三張逾時：伺服器代為選擇之後，確認面板移除，換牌照常完成。
 * - 換三張時以指令查詢手牌，聊天列出要選的張數。
 * - 定缺送出與電腦玩家逾時時的預設選擇相同；第一次改以 `game decide` 指令選另一個花色。其他座位由電腦玩家自己選。
 * - 換三張時開啟自動理牌：換完牌之後手牌已經理好，收到的牌不留在最右邊等下次理牌。
 */
internal object AutotestSichuanOpeningStep : AutotestStep {
    override val id: String = "sichuan-opening"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        if (!context.check("A game is ready before the Sichuan opening scenario", context.ensureGameRunning())) return
        val preferences = GlobalContext.get().get<ClientAutoSortHandPreferenceService>()
        val originalAutoSort = preferences.current()
        try {
            if (!context.setAutoSort(preferences, enabled = true)) return
            playOpenings(context)
        } finally {
            withContext(NonCancellable) { context.setAutoSort(preferences, enabled = originalAutoSort) }
        }
    }

    /**
     * 以玩家的方式完成一次換三張與定缺，再載入一次讓換三張逾時。
     *
     * @param context 測試情境。
     */
    private suspend fun playOpenings(context: AutotestContext) {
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
        context.checkOthersLayDownBeforeTheLocalPlayer(tableId, playerId)
        context.tableScreenshots("sichuan-exchange")
        context.handScreenshot("sichuan-exchange-hand")
        val logStart = context.handOrderLogEnd(tableId, playerId)
        context.checkHandListsExchange()
        val given = context.clickExchange(tableId, playerId, exchange) ?: return

        val voidSuit = context.awaitStep(tableId, playerId, SichuanRuleDecisionResolver.VOID_SUIT_STEP) ?: return
        val handAfter = voidSuit.game.localHandIds(playerId)
        context.checkReceivedTilesLandRightThenSort(tableId, playerId, logStart, received = handAfter - (handBefore - given))
        context.check(
            name = "The three given tiles left the local hand and three received tiles replaced them",
            passed = given.none { it in handAfter } && handAfter.size == handBefore.size,
            detail = "given $given, before $handBefore, after $handAfter",
        )
        val sorted = context.checkHandOrderAtRest(label = "after the exchange", requireTimeline = false) { frame ->
            frame.player.hand.standingTiles.mapTo(mutableSetOf()) { it.id } == handAfter
        }
        context.check("The received tiles are sorted into the hand right after the exchange", sorted?.sample?.order?.unsortedIds?.isEmpty() == true, sorted?.sample?.order.toString())
        context.tableScreenshots("sichuan-void-suit")
        context.handScreenshot("sichuan-void-suit-hand")
        if (!context.finishOpening(tableId, playerId, voidSuit, byCommand = true)) return
        context.tableScreenshots("sichuan-void-suit-chosen")

        if (!context.loadOpening()) return
        context.letExchangeTimeOut(tableId, playerId)
    }

    /**
     * 電腦玩家選好換牌就把三張放到自己面前的走道上，不等本人選完。放牌的動畫不讓整桌忙碌，本人的選擇提示一直留著。
     *
     * @param tableId 牌桌。
     * @param playerId 還沒選的本人。
     */
    private suspend fun AutotestContext.checkOthersLayDownBeforeTheLocalPlayer(tableId: Uuid, playerId: Uuid) {
        val repository = AutotestWorldServices.services().gameRepository
        var game: Game? = null
        val othersSubmitted = waitUntil {
            game = repository.getGame(tableId)
            val decision = game?.pendingRuleDecision?.takeIf { it.stepId == SichuanRuleDecisionResolver.EXCHANGE_STEP }
            decision == null || decision.completedPlayerIds == decision.participantPlayerIds - playerId
        }
        val decision = game?.pendingRuleDecision?.takeIf { it.stepId == SichuanRuleDecisionResolver.EXCHANGE_STEP }
        if (!check("The other players submit the exchange while the local player is still choosing", othersSubmitted && decision != null)) return
        val busy = onServer { server -> AutotestWorldServices.services(server).presentationBusyTracker.isBusy(tableId) }
        check("Laying the exchange tiles down does not hold up the table", !busy)
        val prompt = currentPrompt?.ruleDecision as? RuleDecisionPromptDto.TileSelection
        check("The local exchange prompt stays open while the others lay their tiles down", prompt?.stepId == SichuanRuleDecisionResolver.EXCHANGE_STEP, currentPrompt.toString())
        val players = checkNotNull(game).tableState.players
        check(
            name = "Each player who submitted the exchange already has the three tiles in the lane",
            passed = players.all { player ->
                val laid = player.tileAreas[SichuanPlayerTileAreaIds.EXCHANGE]?.tiles.orEmpty()
                if (player.id == playerId) laid.isEmpty() else laid.size == SELECTION_COUNT && laid.none { it in player.hand.standingTiles }
            },
            detail = players.joinToString { player -> "${player.id}: ${player.tileAreas[SichuanPlayerTileAreaIds.EXCHANGE]?.tiles?.size ?: 0}" },
        )
    }

    /**
     * 取得伺服器這張桌子的手牌排列紀錄與本人下一個項目的序號。
     *
     * @param tableId 牌桌。
     * @param playerId 本人。
     * @return 紀錄與序號。沒有紀錄時為 null。
     */
    private suspend fun AutotestContext.handOrderLogEnd(tableId: Uuid, playerId: Uuid): Pair<Uuid, Long>? = onServer { server ->
        AutotestWorldServices.debug(server).handOrderLogs[tableId]?.let { it.logId to it.endSequence(playerId) }
    }

    /**
     * 換牌時本人的手牌排列：收到的牌先以還沒理過的牌接在立牌最右邊，之後的項目才把它們理進手牌，不再算還沒理過的牌。
     *
     * @param tableId 牌桌。
     * @param playerId 本人。
     * @param start 送出換牌前的紀錄與序號。
     * @param received 收到的牌。
     */
    private suspend fun AutotestContext.checkReceivedTilesLandRightThenSort(tableId: Uuid, playerId: Uuid, start: Pair<Uuid, Long>?, received: Set<Uuid>) {
        if (!check("The hand order log exists before the exchange", start != null) || start == null) return
        if (!check("The table is idle after the exchange animation", waitUntilTableIdle())) return
        val entries = onServer { server ->
            val log = AutotestWorldServices.debug(server).handOrderLogs[tableId]?.takeIf { it.logId == start.first }
            log?.let { (start.second until it.endSequence(playerId)).mapNotNull { sequence -> it.entry(playerId, sequence) } }.orEmpty()
        }
        val landed = entries.indexOfFirst { entry ->
            val standing = entry.order.standing
            standing.none { it == null } && standing.takeLast(received.size).toSet() == received && entry.order.unsortedIds.toSet() == received
        }
        val sortedLater = landed >= 0 &&
            entries.drop(landed + 1).any { entry ->
                // 理好的牌可能剛好仍在最右邊，所以只看它們是否已不算還沒理過的牌。
                entry.effectiveAt > entries[landed].effectiveAt && entry.order.unsortedIds.none { it in received }
            }
        check(
            name = "The received tiles land at the right end of the hand before they are sorted in",
            passed = landed >= 0 && sortedLater,
            detail = "received $received, entries ${entries.joinToString { "${it.effectiveAt}: ${it.order}" }}",
        )
    }

    /**
     * 載入四川麻將開局場景。
     *
     * @return 載入成功時為 true。
     */
    private suspend fun AutotestContext.loadOpening(): Boolean {
        val feedback = runCommand("mahjongcraft debug scenario load $SCENARIO_ID")
        // 指令只排程載入，結果之後才以回饋送回。
        val answered = waitUntil { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" }
        return check("The Sichuan opening scenario loads again", answered && feedback.succeeded, detail)
    }

    /**
     * 等換牌的動畫播完，送出與逾時預設相同的定缺，等局首選擇結束、牌桌靜止。動畫播放中伺服器不接受操作。
     *
     * @param tableId 牌桌。
     * @param playerId 本人。
     * @param voidSuit 等待中的定缺。
     * @param byCommand 以玩家指令送出，而不是直接送出命令。
     * @return 局首選擇結束而且牌桌靜止時為 true。
     */
    private suspend fun AutotestContext.finishOpening(tableId: Uuid, playerId: Uuid, voidSuit: OpenStep, byCommand: Boolean = false): Boolean {
        if (!check("The table is idle after the exchange", waitUntilTableIdle())) return false
        val submitted = if (byCommand) decideVoidSuitByCommand(tableId, playerId, voidSuit) else submitDefault(tableId, playerId, voidSuit) != null
        if (!submitted) return false
        val finished = waitUntil { AutotestWorldServices.services().gameRepository.getGame(tableId)?.pendingRuleDecision == null }
        if (!check("The opening decisions finish after the void suit choice", finished)) return false
        return check("The table is idle after the opening decisions", waitUntilTableIdle())
    }

    /** 換三張時以指令查詢手牌，聊天列出要選三張牌。 */
    private suspend fun AutotestContext.checkHandListsExchange() {
        AutotestRuntime.clearChat()
        runCommand("mahjongcraft game hand")
        val listed = waitUntil { AutotestRuntime.peekChat().any { it.hasKey(MinecraftMessageKeys.HAND_DECISION_TILES) } }
        val counts = AutotestRuntime.peekChat().flatMap { it.arguments(MinecraftMessageKeys.HAND_DECISION_TILES) }.map { it.first() }
        check("The hand command lists the exchange and its tile count", listed && counts == listOf(SELECTION_COUNT.toString()), counts.toString())
    }

    /**
     * 以 `game decide` 指令選與逾時預設不同的花色。操作期間擋住逾時，選擇一定由指令送出。
     *
     * @param tableId 牌桌。
     * @param playerId 本人。
     * @param open 等待中的定缺。
     * @return 伺服器套用指令指定的花色時為 true。
     */
    private suspend fun AutotestContext.decideVoidSuitByCommand(tableId: Uuid, playerId: Uuid, open: OpenStep): Boolean {
        val hold = AutotestWorldServices.debug().decisionTimeoutHold.open(tableId)
        decisionTimeoutHolds += hold
        try {
            val prefix = "mahjongcraft game decide "
            val suggested = commandSuggestions(prefix)
            val optionId = (defaultSubmission(playerId, open) as RuleDecisionSubmission.Choice).optionId
            val command = suggested.firstOrNull { !optionId.endsWith(it.removePrefix(prefix)) }
            if (!check("The void suits are suggested", suggested.size == SUIT_COUNT && command != null, suggested.toString()) || command == null) return false
            runCommand(command)
            val repository = AutotestWorldServices.services().gameRepository
            var chosen: Tile.Suit? = null
            waitUntil {
                chosen = repository.getGame(tableId)?.tableState?.players?.first { it.id == playerId }?.components?.get(SichuanPlayerComponents.VOID_SUIT)
                chosen != null
            }
            val requested = command.removePrefix(prefix)
            return check("The command sets the void suit", chosen?.let(SichuanPublicIndicatorIds::voidSuitOption)?.endsWith(requested) == true, "requested $requested, chosen $chosen")
        } finally {
            hold.close()
            decisionTimeoutHolds -= hold
        }
    }

    /**
     * 以玩家的方式換三張：開始選牌，右鍵一張牌之後別的花色不能再選，再右鍵同花色的兩張牌與確認面板。
     *
     * - 操作期間擋住逾時，選擇一定由本人送出。
     * - 另一個花色的牌也右鍵一次，最後送出的三張仍然同花色，伺服器才會接受。
     *
     * @param tableId 牌桌。
     * @param playerId 本人。
     * @param open 等待中的換三張。
     * @return 送出的三張牌。失敗時已記為檢查並回傳 null。
     */
    private suspend fun AutotestContext.clickExchange(tableId: Uuid, playerId: Uuid, open: OpenStep): Set<Uuid>? {
        val hold = AutotestWorldServices.debug().decisionTimeoutHold.open(tableId)
        decisionTimeoutHolds += hold
        try {
            val prompt = beginExchangeSelection(tableId, playerId) ?: return null
            val standing = open.game.tableState.players.first { it.id == playerId }.hand.standingTiles
            val bySuit = standing.groupBy(::suitOf)
            val suit = bySuit.entries.firstOrNull { it.value.size >= SELECTION_COUNT }?.key
            val otherSuit = standing.firstOrNull { suitOf(it) != suit }
            if (!check("The local hand has three tiles of one suit and a tile of another", suit != null && otherSuit != null) || suit == null || otherSuit == null) return null
            val chosen = bySuit.getValue(suit).take(SELECTION_COUNT).map(IdentifiedTile::id)

            if (!clickTile(tableId, chosen.first())) return null
            val sameSuit = bySuit.getValue(suit).mapTo(mutableSetOf()) { it.id.toString() }
            val narrowed = waitUntil { GlobalContext.get().get<ClientDecisionPromptStore>().selectableTileIds == sameSuit }
            if (!check("After one tile only tiles of its suit stay selectable", narrowed, "selectable ${GlobalContext.get().get<ClientDecisionPromptStore>().selectableTileIds}")) return null
            if (!clickTile(tableId, otherSuit.id)) return null
            chosen.drop(1).forEach { if (!clickTile(tableId, it)) return null }
            val controller = GlobalContext.get().get<PlayerDecisionHudController>()
            if (!check("Three tiles of one suit can be confirmed", controller.currentTileSelectionConfirmable() == true)) return null

            val panel = confirmPanels(playerId, prompt.decisionKey).firstOrNull { it.isPrimary }
            if (!check("The confirm panel is on the client", panel != null) || panel == null) return null
            GlobalContext.get().get<PlayerDecisionHudController>().useEntity(panel)
            val submitted = waitUntil {
                AutotestWorldServices.services().gameRepository.getGame(tableId)?.pendingRuleDecision
                    ?.let { it.id != open.decision.id || playerId in it.submissionsByPlayerId } != false
            }
            if (!check("Confirming submits the exchange", submitted)) return null
            val cleared = waitUntil { confirmPanels(playerId, prompt.decisionKey).isEmpty() }
            check("The confirm panel goes away after the exchange is submitted", cleared)
            return chosen.toSet()
        } finally {
            hold.close()
            decisionTimeoutHolds -= hold
        }
    }

    /**
     * 開始換三張的選牌，但不送出，等逾時由伺服器代為選擇：確認面板移除，換牌照常完成，接著完成定缺。
     *
     * @param tableId 牌桌。
     * @param playerId 本人。
     */
    private suspend fun AutotestContext.letExchangeTimeOut(tableId: Uuid, playerId: Uuid) {
        val exchange = awaitStep(tableId, playerId, SichuanRuleDecisionResolver.EXCHANGE_STEP) ?: return
        val prompt = beginExchangeSelection(tableId, playerId) ?: return
        val timedOut = waitUntil {
            AutotestWorldServices.services().gameRepository.getGame(tableId)?.pendingRuleDecision
                ?.let { it.id != exchange.decision.id || playerId in it.submissionsByPlayerId } != false
        }
        if (!check("The exchange times out and the server chooses for the local player", timedOut)) return
        val cleared = waitUntil { confirmPanels(playerId, prompt.decisionKey).isEmpty() }
        check("The confirm panel goes away after the exchange times out", cleared)
        val voidSuit = awaitStep(tableId, playerId, SichuanRuleDecisionResolver.VOID_SUIT_STEP) ?: return
        val handAfter = voidSuit.game.localHandIds(playerId)
        check(
            name = "The timed out exchange still swaps three tiles",
            passed = handAfter.size == exchange.game.localHandIds(playerId).size && handAfter != exchange.game.localHandIds(playerId),
            detail = "before ${exchange.game.localHandIds(playerId)}, after $handAfter",
        )
        finishOpening(tableId, playerId, voidSuit)
    }

    /**
     * 等本機收到與伺服器相同的換三張提示，再以玩家點下選牌的方式開始選牌，等確認面板出現。
     *
     * @param tableId 牌桌。
     * @param playerId 本人。
     * @return 開始選牌時的提示。失敗時已記為檢查並回傳 null。
     */
    private suspend fun AutotestContext.beginExchangeSelection(tableId: Uuid, playerId: Uuid): PlayerDecisionPromptDto? {
        val services = AutotestWorldServices.services()
        val received = waitUntil {
            val key = currentPrompt?.takeIf { (it.ruleDecision as? RuleDecisionPromptDto.TileSelection)?.stepId == SichuanRuleDecisionResolver.EXCHANGE_STEP }?.decisionKey
            val serverKey = services.gameRepository.getGame(tableId)?.let { services.decisionPromptFactory.create(it, playerId, PlayerDecisionPhase.RULE_DECISION)?.decisionKey }
            key != null && key == serverKey
        }
        val prompt = currentPrompt
        if (!check("The client holds the server's exchange prompt", received && prompt != null) || prompt == null) return null
        val grouped = (prompt.ruleDecision as? RuleDecisionPromptDto.TileSelection)?.groupByTileId?.isNotEmpty() == true
        if (!check("The exchange prompt groups the tiles by suit", grouped)) return null
        GlobalContext.get().get<PlayerDecisionHudController>().beginRuleDecisionTileSelection(prompt)
        val shown = waitUntil { confirmPanels(playerId, prompt.decisionKey).isNotEmpty() }
        return prompt.takeIf { check("The confirm panel appears when the exchange selection begins", shown) }
    }

    /**
     * 以玩家右鍵的方式點一張手牌：交給載入器的右鍵事件所呼叫的同一個處理。以準星選到手牌的部分由手牌排列的步驟檢查。
     *
     * @param tableId 牌桌。
     * @param tileId 牌。
     * @return 牌在用戶端而且右鍵被處理時為 true。
     */
    private fun AutotestContext.clickTile(tableId: Uuid, tileId: Uuid): Boolean {
        val tile = currentMatchTiles(client, tableId)[tileId]
        if (!check("Tile $tileId is on the client", tile != null) || tile == null) return false
        val result = GlobalContext.get().get<PlayerDecisionHudController>().useEntity(tile)
        return check("Right-clicking tile $tileId is handled on the client", result != InteractionResult.PASS, result.toString())
    }

    /**
     * 用戶端看得到的、屬於本人這個決策的確認面板。
     *
     * @param playerId 本人。
     * @param decisionKey 決策鍵。
     * @return 面板的各個片段。
     */
    private fun AutotestContext.confirmPanels(playerId: Uuid, decisionKey: String): List<MahjongTileSelectionConfirmEntity> = client.level?.entitiesForRendering()?.filterIsInstance<MahjongTileSelectionConfirmEntity>()
        ?.filter { it.holderId == playerId && it.decisionKey == decisionKey }
        .orEmpty()

    /**
     * 牌的花色。
     *
     * @param tile 數牌。
     * @return 花色。
     */
    private fun suitOf(tile: IdentifiedTile): Tile.Suit = (tile.tile as Tile.Numeric).suit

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
        val submission = defaultSubmission(playerId, open)
        val result = dispatchAsLocalPlayer(tableId, playerId, GameCommand.SubmitRuleDecision(open.decision.id, submission))
        return submission.takeIf { check("The local ${open.decision.stepId} choice is accepted", result.accepted, "$submission: $result") }
    }

    /**
     * 逾時時伺服器替本人做的選擇。
     *
     * @param playerId 本人。
     * @param open 等待中的選擇。
     * @return 預設的選擇。
     */
    private fun defaultSubmission(playerId: Uuid, open: OpenStep): RuleDecisionSubmission {
        val config = open.game.tableState.config as SichuanRuleConfig
        val module = SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, config)
        return SichuanRuleDecisionResolver.fallbackSubmission(open.game.tableState, open.decision, playerId, module)
    }

    /**
     * 本人目前手上的牌。
     *
     * @param playerId 本人。
     * @return 手牌識別碼。
     */
    private fun Game.localHandIds(playerId: Uuid): Set<Uuid> = tableState.players.first { it.id == playerId }.hand.allTiles.mapTo(mutableSetOf()) { it.id }

    /** 四川麻將開局場景。 */
    private const val SCENARIO_ID = "mahjongcraft:sichuan/debug/opening"

    /** 換三張選的張數。 */
    private const val SELECTION_COUNT = 3

    /** 定缺可以選的花色數。 */
    private const val SUIT_COUNT = 3
}
