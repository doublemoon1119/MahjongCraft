package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runAdmitted
import com.doublemoon1119.mahjongcraft.logic.base.platform.PublicHandOrder
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.checkHandOrderAtRest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentMatchTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.tableScreenshots
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handorder.ClientAutoSortHandPreferenceService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handorder.ClientAutoSortHandPreferenceUpdateResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.ObservedHandOrder
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileDisplayTransform
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.flower.TaiwanFlowerRuleDecisionIds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 補進手牌、還沒理過的牌在玩家開啟自動理牌時一起理好：
 *
 * - 先把房間的決策時限改成最長，讓等待選擇的期間不會因為時限到了而自動放棄。
 * - 關閉自動理牌，載入台灣麻將的補牌未理場景：本人不是莊家、起手八張花，局首補花後等本人選擇八仙過海，八張補牌接在立牌最右邊。
 * - 開啟前先確認補牌確實還沒理過：本人的手牌排列把它們標為還沒理過，共享牌排也依補進順序把它們接在最右邊。
 * - 等待選擇時開啟自動理牌：伺服器整理本人的手牌並重新呈現。
 *   - 本人畫面上的手牌排列與實際擺放換成伺服器整理後的順序。
 *   - 本人的手牌排列不再標記還沒理過的牌。這份排列也是重連時補送的紀錄，重送本身由手牌排列送達的單元測試涵蓋。
 *   - 其他人看到的共享牌排整排依牌張身分排列，不再把補牌接在最右邊。
 * - 之後放棄八仙過海。步驟結束時（包括提早結束）還原原本的自動理牌設定，中止對局讓牌桌回到房間，再把房間改回原本的設定。
 * - 場景把牌桌換成台灣麻將，排在莊家補花步驟之後。
 */
internal object AutotestUnsortedHandSortStep : AutotestStep {
    override val id: String = "unsorted-hand-sort"

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        val freed = context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for long decisions")
        if (!context.check("The table is a room before the step", freed)) return
        val original = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig
        if (!context.check("The room has settings", original != null)) return
        checkNotNull(original)
        val preferences = GlobalContext.get().get<ClientAutoSortHandPreferenceService>()
        val originalAutoSort = preferences.current()
        try {
            val long = original.copy(flowConfig = original.flowConfig.copy(timeControl = ActionTimeControl.VeryLong))
            if (!context.applyRoomSettings(tableId, long, "The room waits long for decisions")) return
            if (!context.check("A game is ready before the unsorted replacements scenario", context.ensureGameRunning())) return
            if (!context.setAutoSort(preferences, enabled = false)) return
            context.sortWhileWaiting(preferences)
        } finally {
            withContext(NonCancellable) {
                context.setAutoSort(preferences, enabled = originalAutoSort)
                context.restoreRoom(tableId, original)
            }
        }
    }

    /**
     * 中止牌桌上的對局讓共用牌桌回到房間，房間設定已改變時改回原本的設定。
     *
     * @param tableId 牌桌識別碼。
     * @param original 房間原本的設定。
     */
    private suspend fun AutotestContext.restoreRoom(tableId: Uuid, original: GameConfig) {
        val inRoom = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the unsorted hand sort step")
        if (!check("The table is a room at the end of the step", inRoom)) return
        if (AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig != original) {
            applyRoomSettings(tableId, original, "The room uses its original settings")
        }
    }

    /** 載入場景，在等待八仙過海的選擇時開啟自動理牌並檢查手牌，之後放棄這個選擇。 */
    private suspend fun AutotestContext.sortWhileWaiting(preferences: ClientAutoSortHandPreferenceService) {
        val tableId = checkNotNull(AutotestTable.tableId)
        val feedback = runCommand("mahjongcraft debug scenario load $SCENARIO_ID")
        // 指令只排程載入，結果之後才以回饋送回。
        val answered = waitUntil { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" }
        if (!check("The unsorted replacements scenario loads", answered && feedback.succeeded, detail)) return

        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val repository = AutotestWorldServices.services().gameRepository
        var opened: Pair<Uuid, Uuid>? = null
        waitUntil {
            val game = repository.getGame(tableId)
            val decision = game?.pendingRuleDecision?.takeIf { it.timing == RuleDecisionTiming.ROUND_START && it.step.inputSpecsByPlayerId.keys == setOf(playerId) }
            opened = decision?.let { game.matchId to it.id }
            opened != null
        }
        val choice = opened
        if (!check("The opening eight-flower choice waits for the local player", choice != null) || choice == null) return
        val (matchId, window) = choice
        val choiceWaits: suspend () -> Boolean = { repository.getGame(tableId)?.takeIf { it.matchId == matchId }?.pendingRuleDecision?.id == window }

        val before = checkHandOrderAtRest(label = "replacements before the sort", requireTimeline = true) ?: return
        if (!check("The local player has no drawn tile while choosing", before.player.hand.lastDrawn == null)) return
        val beforeStanding = before.player.hand.standingTiles.map { it.id }
        val replacements = beforeStanding.takeLast(ALL_FLOWERS)
        if (!check("The replacements wait unsorted in the hand order", before.sample.order.unsortedIds == replacements, before.sample.order.toString())) return
        val targetsBefore = sharedTargets(tableId, beforeStanding)
        val rowBefore = targetsBefore?.let(::rowOrder)
        val tailBefore = targetsBefore?.let { ObservedHandOrder.unsortedFromPositions(beforeStanding, it) }
        check(
            name = "The shared hand row ends with the replacements in the order they arrived",
            passed = rowBefore != null && rowBefore.takeLast(ALL_FLOWERS) == replacements && !tailBefore.isNullOrEmpty(),
            detail = "row $rowBefore, inferred unsorted tail $tailBefore, replacements $replacements",
        )
        tableScreenshots("unsorted-replacements")
        if (!check("The choice still waits before the sort", choiceWaits())) return

        if (!setAutoSort(preferences, enabled = true)) return
        var sorted: List<Uuid>? = null
        val serverSorted = waitUntil {
            val standing = repository.getGame(tableId)?.takeIf { it.matchId == matchId }?.tableState?.players?.firstOrNull { it.id == playerId }?.hand?.standingTiles?.map { it.id }
            sorted = standing?.takeIf { it.toSet() == beforeStanding.toSet() && it != beforeStanding }
            sorted != null || !choiceWaits()
        }
        val authoritative = sorted
        if (!check("The server sorts the local hand while the choice waits", serverSorted && authoritative != null, authoritative.toString()) || authoritative == null) return
        val after = checkHandOrderAtRest(label = "replacements after the sort", requireTimeline = true) { frame ->
            frame.player.hand.standingTiles.map { it.id } == authoritative && frame.sample.order.standing == authoritative
        } ?: return
        check(
            name = "The displayed hand follows the sorted authoritative order, replacements included",
            passed = after.sample.order.standing == authoritative,
            detail = "displayed ${after.sample.order.standing}, authoritative $authoritative",
        )
        check("The hand order marks no tile unsorted after the sort", after.sample.order.unsortedIds.isEmpty(), after.sample.order.toString())
        // 選擇結束後局首流程會替所有人理牌，所以只在選擇仍在等待時看共享牌排。
        val expectedRow = PublicHandOrder.arrange(authoritative)
        var rowAfter: List<Uuid>? = null
        var stillWaiting = true
        waitUntil {
            stillWaiting = choiceWaits()
            rowAfter = sharedTargets(tableId, authoritative)?.let(::rowOrder)
            rowAfter == expectedRow || !stillWaiting
        }
        check(
            name = "The shared hand row is fully in identity order while the choice still waits",
            passed = rowAfter == expectedRow && stillWaiting,
            detail = "row $rowAfter, expected $expectedRow, choice still waiting $stillWaiting",
        )
        tableScreenshots("unsorted-replacements-sorted")

        val passed = dispatch(tableId, playerId, GameCommand.SubmitRuleDecision(window, RuleDecisionSubmission.Choice(TaiwanFlowerRuleDecisionIds.PASS_FLOWER_WIN)))
        if (!check("Passing the eight-flower win is accepted", passed)) return
        check("The table is idle after passing", waitUntilTableIdle())
    }

    /**
     * 伺服器同步給所有人的牌張位置。
     *
     * @param tableId 牌桌。
     * @param standingIds 本人的立牌。
     * @return 各張立牌的位置。有牌不在用戶端世界中，或有牌不是直立時為 null。
     */
    private fun AutotestContext.sharedTargets(tableId: Uuid, standingIds: List<Uuid>): Map<Uuid, TileDisplayTransform>? {
        val tiles = currentMatchTiles(client, tableId)
        val targets = standingIds.associateWith { id ->
            val tile = tiles[id] ?: return null
            TileDisplayTransform(position = DiceAnimationVector(tile.x, tile.y, tile.z), yawDegrees = tile.yRot, poseDegrees = tile.tilePose.rotationDegrees)
        }
        return targets.takeIf { all -> all.values.all { it.poseDegrees == 0.0f } }
    }

    /**
     * 共享牌排上立牌由左到右的順序，與 [ObservedHandOrder.unsortedFromPositions] 用同一個方向。
     *
     * @param targets 各張立牌的位置。
     * @return 立牌順序。
     */
    private fun rowOrder(targets: Map<Uuid, TileDisplayTransform>): List<Uuid> {
        val angle = (targets.values.firstOrNull()?.yawDegrees ?: 0.0f) * PI / HALF_TURN_DEGREES
        return targets.entries.sortedBy { (_, target) -> target.position.x * cos(angle) + target.position.z * sin(angle) }.map { it.key }
    }

    /**
     * 以設定畫面相同的方式改變自動理牌設定，並送給伺服器。
     *
     * @param preferences 本機的自動理牌設定。
     * @param enabled 要改成的設定。
     * @return 設定已是這個值或已送出時為 true。失敗時已記錄。
     */
    private fun AutotestContext.setAutoSort(preferences: ClientAutoSortHandPreferenceService, enabled: Boolean): Boolean {
        val result = preferences.set(enabled)
        val sent = result is ClientAutoSortHandPreferenceUpdateResult.Unchanged || result is ClientAutoSortHandPreferenceUpdateResult.Updated
        return check("Auto sort is set to $enabled", sent && preferences.current() == enabled, result.toString())
    }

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

    /** 步驟中止對局時的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_unsorted_hand_sort"

    /** 補牌未理的場景。 */
    private const val SCENARIO_ID = "mahjongcraft:taiwan/debug/unsorted_replacements"

    /** 弧度換算用的半圈角度。 */
    private const val HALF_TURN_DEGREES = 180.0

    /** 場景中本人起手的花牌數，也就是局首補進的牌數。 */
    private const val ALL_FLOWERS = 8
}
