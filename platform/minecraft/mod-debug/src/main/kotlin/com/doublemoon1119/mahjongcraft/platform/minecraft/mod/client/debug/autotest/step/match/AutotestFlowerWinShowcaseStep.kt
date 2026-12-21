package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.event.PublicGameActionIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameCommandResult
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runAdmitted
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.seatedScreenshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationShowcaseEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanTableComponents
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.flower.TaiwanSpecialFlowerWin
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tai.TaiwanTaiType
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 規則判定的和牌也播大牌展示：台灣麻將的花胡不攤牌，展示改讓贏家亮出的花牌飛起來。
 *
 * - 先把房間的決策時限改成最長，讓等待選擇的期間不會因為時限到了而自動放棄。
 * - 八仙過海：本人起手八張花，局首補花後等本人選擇。本人選擇胡牌。飛起來的是本人的另外七張花；摸到的第八張花是和牌張，另外飛。
 * - 七搶一：本人起手七張花，下家起手一張花；依莊家起的補花順序，兩家都亮出花時等本人選擇，先亮花的可以是任一家。
 *   本人選擇胡牌。飛起來的是本人的七張花；搶來的花是和牌張，另外飛。
 * - 和牌張由規則在選擇之前的桌況判定，不看展示自己回報的。
 * - 每種花胡都開新的一局再載入場景，展示舞台要在結算面板之前出現，展示理由是那種花胡。
 * - 在花牌飛行中與標題亮出後各從坐著的高度截一張圖。
 * - 步驟結束時（包括提早結束）中止對局讓牌桌回到房間，再把房間改回原本的設定。
 */
internal object AutotestFlowerWinShowcaseStep : AutotestStep {
    override val id: String = "flower-win-showcase"

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        val freed = context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for the flower win")
        if (!context.check("The table is a room before the step", freed)) return
        val original = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig
        if (!context.check("The room has settings", original != null)) return
        checkNotNull(original)
        try {
            val long = original.copy(flowConfig = original.flowConfig.copy(timeControl = ActionTimeControl.VeryLong))
            if (!context.applyRoomSettings(tableId, long, "The room waits long for decisions")) return
            for (case in FlowerWinCase.entries) {
                if (!context.winWithFlowers(tableId, case)) return
            }
        } finally {
            withContext(NonCancellable) { context.restoreRoom(tableId, original) }
        }
    }

    /**
     * 開新的一局、載入花胡場景並選擇胡牌，檢查展示內容並截圖。
     *
     * @param tableId 牌桌。
     * @param case 要驗收的花胡。
     * @return 這種花胡的檢查都做完時為 true。結果已記為檢查。
     */
    private suspend fun AutotestContext.winWithFlowers(tableId: Uuid, case: FlowerWinCase): Boolean {
        val name = case.label
        val freed = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest starts a fresh game for $name")
        if (!check("The table is a room before $name", freed)) return false
        if (!check("A game is ready before $name", ensureGameRunning())) return false
        val feedback = runCommand("mahjongcraft debug scenario load ${case.scenarioId}")
        // 指令只排程載入，結果之後才以回饋送回。
        val answered = waitUntil { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" }
        if (!check("The $name scenario loads", answered && feedback.succeeded, detail)) return false

        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val repository = AutotestWorldServices.services().gameRepository
        val window = awaitCheck("The $name choice waits for the local player", "the $name choice") {
            val decision = repository.getGame(tableId)?.pendingRuleDecision
            when {
                decision == null -> AutotestWaitOutcome.Pending("No rule decision yet")
                decision.timing != RuleDecisionTiming.ROUND_START -> AutotestWaitOutcome.Failed("Another rule decision opened: ${decision.timing}")
                decision.step.inputSpecsByPlayerId.keys == setOf(playerId) -> AutotestWaitOutcome.Ready(decision.id)
                else -> AutotestWaitOutcome.Pending("The round start decision does not wait for the local player yet")
            }
        } ?: return false
        val table = repository.getGame(tableId)?.tableState
        val flowers = table?.shownFlowerAssets(playerId).orEmpty()
        val winningFlower = table?.winningFlowerAsset()
        if (!check("The rule names the flower that completes $name", winningFlower != null) || winningFlower == null) return false
        // 局首補花的演出播完才接受選擇。
        if (!check("The table is idle before choosing $name", waitUntilTableIdle())) return false
        val won = dispatch(tableId, playerId, GameCommand.SubmitRuleDecision(window, RuleDecisionSubmission.Choice(case.actionId)))
        if (!check("Winning with $name is accepted", won.accepted, won.outcome.toString())) return false

        val showcase = awaitCheck("The $name showcase stage spawns before the settlement panel", "the $name showcase stage") {
            val entities = client.level?.entitiesForRendering()?.filter { it.belongsTo(tableId) }.orEmpty()
            val stage = entities.filterIsInstance<WinCelebrationShowcaseEntity>().firstOrNull()
            when {
                stage != null -> AutotestWaitOutcome.Ready(stage)
                entities.any { it is WinSettlementPresentationEntity } -> AutotestWaitOutcome.Failed("The settlement panel spawned without a showcase")
                else -> AutotestWaitOutcome.Pending("No showcase stage yet")
            }
        } ?: return false
        val wing = showcase.wings.singleOrNull()
        check(
            name = "The showcase plays the $name title",
            passed = wing?.cueKey == TaiwanWinCelebrationCueIds.bigHand(case.type),
            detail = showcase.wings.toString(),
        )
        val cards = wing?.cards.orEmpty().map { it.assetKey }
        check(
            name = "The winner's other seven flowers fly in the $name showcase, and the winning flower flies on its own",
            passed = cards.size == FLYING_FLOWERS &&
                showcase.winningTileAssetKey == winningFlower &&
                cards.sorted() == (allFlowerAssets() - winningFlower).sorted() &&
                cards.sorted() == (flowers - winningFlower).sorted(),
            detail = "cards $cards, winning flower ${showcase.winningTileAssetKey}, expected $winningFlower, flowers in front of the winner $flowers",
        )

        val stage = Vec3(showcase.x, showcase.y, showcase.z)
        if (!awaitShowcaseTick(showcase, FLIGHT_CAPTURE_TICK)) return false
        seatedScreenshot("${case.screenshotPrefix}-flight", stage)
        if (!awaitShowcaseTick(showcase, TITLE_CAPTURE_TICK)) return false
        seatedScreenshot("${case.screenshotPrefix}-title", stage)
        return true
    }

    /**
     * 玩家面前的花牌，不含其他移出手牌的牌。
     *
     * @param playerId 玩家。
     * @return 花牌的素材 key。
     */
    private fun TableState.shownFlowerAssets(playerId: Uuid): List<String> = players.first { it.id == playerId }.setAsideTiles
        .filter { TaiwanTileTypes.isFlower(it.tile) }
        .map { it.tile.toAssetKey(tileAssets()) }

    /**
     * 等玩家決定的花胡的和牌張。七搶一是被搶的那張花，不一定是最後亮出的花；八仙過海是最後亮出的花。
     *
     * @return 花牌的素材 key。沒有等待決定的花胡時為 null。
     */
    private fun TableState.winningFlowerAsset(): String? {
        val pending = components[TaiwanTableComponents.PENDING_FLOWER_FOLLOW_UP] ?: return null
        val revealed = players.first { it.id == pending.playerId }.setAsideTiles.single { it.id == pending.tileId }
        val opportunity = TaiwanSpecialFlowerWin.findOpportunity(this, pending.playerId, revealed) ?: return null
        return (opportunity.claimedFlower ?: revealed).tile.toAssetKey(tileAssets())
    }

    /**
     * 全部八張花牌。
     *
     * @return 花牌的素材 key。
     */
    private fun allFlowerAssets(): List<String> = TaiwanTileTypes.ALL.map { Tile.Extension(it).toAssetKey(tileAssets()) }

    /**
     * 牌面素材登記。
     *
     * @return 目前遊戲使用的登記。
     */
    private fun tileAssets(): MinecraftTileAssetRegistry = GlobalContext.get().get()

    /**
     * 要驗收的花胡。
     *
     * @property label 檢查名稱裡的稱呼。
     * @property scenarioId 讓本人能選擇這種花胡的場景。
     * @property actionId 本人選擇胡牌時送出的選項。
     * @property type 這種花胡的台型。
     * @property screenshotPrefix 截圖名稱的開頭。
     */
    private enum class FlowerWinCase(
        val label: String,
        val scenarioId: String,
        val actionId: String,
        val type: TaiwanTaiType,
        val screenshotPrefix: String,
    ) {
        /** 八仙過海：自己湊齊八張花，算自摸。 */
        EightFlowers(
            label = "eight flowers",
            scenarioId = "mahjongcraft:taiwan/debug/eight_flowers",
            actionId = PublicGameActionIds.TSUMO,
            type = TaiwanTaiType.EightFlowers,
            screenshotPrefix = "eight-flowers",
        ),

        /** 七搶一：搶別家亮出的第八張花，算榮和。 */
        SevenFlowers(
            label = "seven-flower claim",
            scenarioId = "mahjongcraft:taiwan/debug/seven_flowers",
            actionId = PublicGameActionIds.RON,
            type = TaiwanTaiType.SevenFlowers,
            screenshotPrefix = "seven-flowers",
        ),
    }

    /**
     * 等展示演到指定的刻數。展示舞台提早消失時以失敗結束。
     *
     * @param showcase 展示舞台。
     * @param tick 從展示開始算起的刻數。
     * @return 演到時為 true。結果已記為一項檢查。
     */
    private suspend fun AutotestContext.awaitShowcaseTick(showcase: WinCelebrationShowcaseEntity, tick: Long): Boolean = awaitCheck(
        name = "The showcase reaches tick $tick",
        operation = "showcase tick $tick",
    ) {
        when {
            showcase.isRemoved -> AutotestWaitOutcome.Failed("The showcase stage disappeared")
            showcase.elapsedTicks(0f) >= tick -> AutotestWaitOutcome.Ready(Unit)
            else -> AutotestWaitOutcome.Pending("At tick ${showcase.elapsedTicks(0f)}")
        }
    } != null

    /**
     * 中止牌桌上的對局讓共用牌桌回到房間，房間設定已改變時改回原本的設定。
     *
     * @param tableId 牌桌識別碼。
     * @param original 房間原本的設定。
     */
    private suspend fun AutotestContext.restoreRoom(tableId: Uuid, original: GameConfig) {
        val inRoom = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the flower win showcase step")
        if (!check("The table is a room at the end of the step", inRoom)) return
        if (AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig != original) {
            applyRoomSettings(tableId, original, "The room uses its original settings")
        }
    }

    /**
     * 以本機玩家的身分在伺服器送出命令。等到准許遊戲推進才送出，被擋下時等到再次准許後重送。
     *
     * @param tableId 牌桌。
     * @param playerId 本機玩家。
     * @param command 命令。
     * @return 伺服器的處理結果。
     */
    private suspend fun dispatch(tableId: Uuid, playerId: Uuid, command: GameCommand): GameCommandResult {
        val services = AutotestWorldServices.services()
        val debug = AutotestWorldServices.debug()
        return debug.gameplayAdmission.runAdmitted {
            withContext(services.dispatchers.main) { debug.gameFlowCoordinator.dispatch(tableId, playerId, command) }
        }
    }

    /** 實體是否屬於這張牌桌的演出。 */
    private fun Entity.belongsTo(tableId: Uuid): Boolean = when (this) {
        is WinCelebrationShowcaseEntity -> managedTableId == tableId
        is WinSettlementPresentationEntity -> managedTableId == tableId
        else -> false
    }

    /** 步驟中止對局時的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_flower_win_showcase"

    /** 和牌張之外、跟著展示飛起來的花牌張數：八仙過海是另外七張，七搶一是自己的七張。 */
    private const val FLYING_FLOWERS = 7

    /** 花牌已經飛起、繞著舞台轉的時候。 */
    private const val FLIGHT_CAPTURE_TICK = 120L

    /** 標題亮出之後。 */
    private const val TITLE_CAPTURE_TICK = WinCelebrationShowcaseEntity.SHOWCASE_CONTENT_START_TICK + 48L
}
