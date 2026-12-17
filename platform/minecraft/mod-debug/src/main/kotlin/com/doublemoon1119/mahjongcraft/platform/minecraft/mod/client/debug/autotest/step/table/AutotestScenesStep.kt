package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.SCREEN_SETTLE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.observeWhen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.waitForScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentMatchTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentPrompt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.offeredActions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.submit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.tableScreenshots
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitForAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.PlayerDecisionHudController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiGameActionVoiceSoundIds
import kotlinx.coroutines.withContext
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 在開局的牌桌上依序載入日麻的 debug 場景，以玩家的身分做出場景預期的操作，檢查結果並截圖。
 *
 * - 每個場景都等伺服器的對局可以接受操作後才載入，只載入一次。載入被拒即失敗。
 * - 對局在載入前結束時由伺服器以本機玩家記下的起家座位重開再載入（`recover`），見 [AutotestTable.lastSeat]。
 * - 需要前一個步驟開好的牌局。
 */
internal object AutotestScenesStep : AutotestStep {
    override val id: String = "scenes"

    override suspend fun run(context: AutotestContext) {
        SCENARIOS.forEach { scenario ->
            if (!context.check("A game is ready before scenario ${scenario.name}", context.ensureGameRunning())) return
            if (!loadScenario(context, scenario.name)) return
            scenario.play(context)
        }
    }

    /**
     * 載入一個場景，等它的開局演出播完後截圖。
     *
     * @param context 步驟環境。
     * @param name 場景名稱，不含命名空間與規則前綴。
     * @return 載入成功而且演出播完時為 true。
     */
    private suspend fun loadScenario(context: AutotestContext, name: String): Boolean {
        val seat = AutotestTable.lastSeat ?: return context.check("Scenario $name has a recorded seat", passed = false)
        val feedback = context.runCommand("mahjongcraft debug scenario load mahjongcraft:riichi/debug/$name recover $seat")
        // 指令只排程載入，結果之後才以回饋送回。
        val answered = context.waitUntil { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" }
        if (!context.check("Scenario $name loads", answered && feedback.succeeded, detail)) return false
        if (!context.check("Scenario $name presentation finishes", context.waitUntilTableIdle())) return false
        context.tableScreenshots("scenario-$name")
        return true
    }

    /**
     * 立直後自摸一發：立直宣言打出西風，其他三家摸切後摸到四萬自摸。
     *
     * @param context 步驟環境。
     */
    private suspend fun playIppatsuTsumo(context: AutotestContext) {
        val riichi = context.waitForAction(RiichiGameAction.Riichi.id)
        if (!context.check("Riichi is offered", riichi != null, context.offeredActions()) || riichi == null) return
        val choices = riichi.action.tileSelection?.eligibleTileIds.orEmpty()
        if (!context.check("Riichi has a single discard choice", choices.size == 1, "${choices.size} choices")) return
        if (!context.check("Riichi is accepted", context.submit(riichi))) return
        context.check("The riichi call is voiced", context.waitForSound(RiichiGameActionVoiceSoundIds.RIICHI))

        val tsumo = context.waitForAction(BuiltInGameActionIds.TSUMO)
        if (!context.check("Tsumo is offered on the ippatsu draw", tsumo != null, context.offeredActions()) || tsumo == null) return
        // 結算面板有期限，在伺服器確認它顯示的那一刻觀察並截圖。
        context.observeWhen(
            subject = "the win settlement",
            condition = { server -> server.overworld().allEntities.any { it is WinSettlementPresentationEntity && it.displayConfirmed } },
            clientCondition = { context.client.level?.entitiesForRendering()?.any(::isWinSettlement) == true },
            trigger = {
                val accepted = context.check("Tsumo is accepted", context.submit(tsumo))
                if (accepted) context.check("The tsumo call is voiced", context.waitForSound(RiichiGameActionVoiceSoundIds.TSUMO))
                accepted
            },
            observe = {
                val settled = context.client.level?.entitiesForRendering()?.any(::isWinSettlement) == true
                context.check("The win settlement appears", settled).also { if (it) context.tableScreenshots("ippatsu-tsumo-settlement") }
            },
        )
    }

    /**
     * 輪到本機玩家打牌時，以玩家右鍵的方式點剛摸到的牌，等伺服器把它打進牌河。
     *
     * - 點擊經過遊戲的實體互動，與玩家在遊戲中右鍵相同。
     * - 先等本機提示與伺服器為這位玩家建立的提示相同，點擊帶的就是伺服器會核對的決策鍵。提示隨決策計時送出，停住計時時伺服器不建立
     *   新的計時，所以要在停住之前收到。
     * - 收到之後停住決策計時，打出的必定是點的那張，不會是逾時自動打牌；客戶端保留已收到的提示。
     * - 對局不見了、換了一局，或本機玩家的牌河在等待期間變了（這一巡已經過去），就不可能再等到，等待以失敗結束。停住計時之後
     *   本機沒有提示、伺服器也沒有這位玩家的計時時，提示不會再送來，等待同樣以失敗結束。
     *
     * @param context 步驟環境。
     */
    private suspend fun clickDrawnTile(context: AutotestContext) {
        val tableId = checkNotNull(AutotestTable.tableId)
        val player = checkNotNull(context.client.player)
        val playerId = player.uuid.toKotlinUuid()
        val services = AutotestWorldServices.services()
        val debug = AutotestWorldServices.debug()
        val start = services.gameRepository.getGame(tableId)?.turnMarker(playerId)
        val prompted = awaitOwnTurnPrompt(context, tableId, playerId, start, held = false)
        val promptedDetail = (prompted as? AutotestWaitResult.Failed)?.reason ?: context.offeredActions()
        if (!context.check("The local player's discard is prompted", prompted is AutotestWaitResult.Ready, promptedDetail)) return
        debug.decisionTimerHold.open(tableId).use {
            // 停住之後校正一次：之前讀到「沒有停住」的校正都已結束，它們建立的計時在這次校正暫停。
            withContext(services.dispatchers.main) { debug.decisionAvailability.reconcile(tableId) }
            val synced = awaitOwnTurnPrompt(context, tableId, playerId, start, held = true)
            val detail = (synced as? AutotestWaitResult.Failed)?.reason ?: context.offeredActions()
            if (!context.check("The discard prompt stays while the timer is held", synced is AutotestWaitResult.Ready, detail)) return
            val drawn = services.gameRepository.getGame(tableId)?.tableState?.players?.firstOrNull { it.id == playerId }?.hand?.lastDrawn
            if (!context.check("The local player has a drawn tile", drawn != null) || drawn == null) return
            val tile = currentMatchTiles(context.client, tableId)[drawn.id]
            if (!context.check("The drawn tile is on the client", tile != null) || tile == null) return
            context.client.gameMode?.interact(player, tile, InteractionHand.MAIN_HAND)
            val discarded = context.waitUntil {
                services.gameRepository.getGame(tableId)?.tableState?.players?.firstOrNull { it.id == playerId }?.discardPile?.entries?.lastOrNull()?.tile?.id == drawn.id
            }
            context.check("Clicking the drawn tile discards it", discarded)
        }
    }

    /**
     * 等本機提示與伺服器為本機玩家建立的打牌提示相同。
     *
     * - 本機玩家這一巡已經過去或換了一局（見 [turnMarker]）時以失敗結束。
     * - [held] 時決策計時停住，伺服器不建立新的計時，也就不會送出新的提示：本機沒有提示、伺服器也沒有這位玩家的計時時以失敗結束。
     *
     * @param context 步驟環境。
     * @param tableId 牌桌。
     * @param playerId 本機玩家。
     * @param start 開始等待之前的標記。
     * @param held 決策計時是否已停住。
     * @return 等待結果。
     */
    private suspend fun awaitOwnTurnPrompt(
        context: AutotestContext,
        tableId: Uuid,
        playerId: Uuid,
        start: Triple<Uuid, Int, Int?>?,
        held: Boolean,
    ): AutotestWaitResult<Unit> {
        val services = AutotestWorldServices.services()
        val operation = if (held) "The local player's discard prompt stays while the timer is held" else "The local player's discard prompt matches the server's"
        return context.awaitOutcome(operation) {
            val key = context.currentPrompt?.decisionKey
            val game = services.gameRepository.getGame(tableId)
            val serverKey = game?.let { services.decisionPromptFactory.create(it, playerId, PlayerDecisionPhase.OWN_TURN)?.decisionKey }
            val marker = game?.turnMarker(playerId)
            val timer = services.decisionTimerManager.getStatuses(tableId)[playerId]
            when {
                key != null && key == serverKey -> AutotestWaitOutcome.Ready(Unit)
                start == null || marker != start ->
                    AutotestWaitOutcome.Failed("The local player's turn passed or the game changed while waiting: $start -> $marker, client $key")
                held && key == null && timer == null ->
                    AutotestWaitOutcome.Failed("The timer is held with no timer for the local player, so the prompt cannot arrive; server own turn $serverKey")
                else -> AutotestWaitOutcome.Pending("client $key, server own turn $serverKey, server timers $timer")
            }
        }
    }

    /**
     * 判斷本機玩家這一巡是否已經過去用的標記：場次、局序與本機玩家牌河的張數。
     *
     * @param playerId 本機玩家。
     * @return 這一刻的標記。
     */
    private fun Game.turnMarker(playerId: Uuid): Triple<Uuid, Int, Int?> = Triple(matchId, tableState.roundSerial, tableState.players.firstOrNull { it.id == playerId }?.discardPile?.entries?.size)

    /**
     * 包牌前的碰：上家打出的牌可以碰。
     *
     * @param context 步驟環境。
     */
    private suspend fun playBeforePaoPon(context: AutotestContext) {
        val pon = context.waitForAction(BuiltInGameActionIds.PON)
        if (!context.check("Pon is offered", pon != null, context.offeredActions()) || pon == null) return
        // 與玩家右鍵自己的手牌相同，重新打開仍有效的選擇畫面。
        context.client.setScreen(null)
        GlobalContext.get().get<PlayerDecisionHudController>().reopen()
        if (!context.check("The decision screen opens for the pon", context.waitForScreen("PlayerDecisionScreen"))) return
        context.waitTicks(SCREEN_SETTLE_TICKS)
        context.screenshot("pon-decision-screen")
        if (!context.check("Pon is accepted", context.submit(pon))) return
        context.check("The pon call is voiced", context.waitForSound(RiichiGameActionVoiceSoundIds.PON))
        if (!context.check("The pon presentation finishes", context.waitUntilTableIdle())) return
        context.tableScreenshots("before-pao-pon-called")
    }

    /**
     * 等到指定的聲音被要求播放。
     *
     * @param soundId 聲音識別碼。
     * @return 在時限內被要求播放時為 true。
     */
    private suspend fun AutotestContext.waitForSound(soundId: String): Boolean = waitUntil {
        AutotestRuntime.peekSounds().any { it.soundId == soundId }
    }

    /**
     * 實體是否是和牌結算的演出。
     *
     * @param entity 用戶端的實體。
     * @return 是和牌結算演出時為 true。
     */
    private fun isWinSettlement(entity: Entity): Boolean = BuiltInRegistries.ENTITY_TYPE.getKey(entity.type).path == WIN_SETTLEMENT_ENTITY

    /**
     * 一個要載入的場景，以及載入後做的操作。
     *
     * @property name 場景名稱，不含命名空間與規則前綴。
     * @property play 載入後做的操作與檢查。
     */
    private class Scenario(val name: String, val play: suspend (AutotestContext) -> Unit)

    /** 和牌結算演出的實體類型名稱。 */
    private const val WIN_SETTLEMENT_ENTITY = "win_settlement_presentation"

    /** 依序載入的日麻場景。 */
    private val SCENARIOS = listOf(
        Scenario(name = "wall_opening") {},
        Scenario(name = "meld_showcase", play = ::clickDrawnTile),
        Scenario(name = "ippatsu_tsumo", play = ::playIppatsuTsumo),
        Scenario(name = "before_pao_pon", play = ::playBeforePaoPon),
    )
}
