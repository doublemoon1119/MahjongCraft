package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table

import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlUpdateCoordinator
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.server.game.command.HumanCommandSource
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlStatusHudClicks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestHumanCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestMouse
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.SCREEN_SETTLE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.waitForScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentMatchTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentPrompt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.observeAfterActionVoice
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.offeredActions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.submit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.tableScreenshots
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitForAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.winSettlementScreenshots
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.PlayerDecisionHudController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiGameActionVoiceSoundIds
import net.minecraft.client.gui.screens.ChatScreen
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

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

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
        val riichiSounds = AutotestRuntime.peekSounds().size
        if (!context.check("Riichi is accepted", context.submit(riichi))) return
        context.check("The riichi call is voiced", context.waitForSound(RiichiGameActionVoiceSoundIds.RIICHI, after = riichiSounds))

        val tsumo = context.waitForAction(BuiltInGameActionIds.TSUMO)
        if (!context.check("Tsumo is offered on the ippatsu draw", tsumo != null, context.offeredActions()) || tsumo == null) return
        // 結算面板有期限，在伺服器確認它顯示、而且自摸語音已播完的那一刻停住，再推進到各階段完整顯示時截圖。
        val tableId = AutotestTable.tableId
        if (!context.check("The table is known before the tsumo", tableId != null) || tableId == null) return
        val tsumoSounds = AutotestRuntime.peekSounds().size
        context.observeAfterActionVoice(
            tableId = tableId,
            subject = "the win settlement",
            condition = { server -> server.overworld().allEntities.any { it is WinSettlementPresentationEntity && it.displayConfirmed } },
            trigger = { context.check("Tsumo is accepted", context.submit(tsumo)) },
            observe = {
                context.check("The tsumo call is voiced", heardSince(RiichiGameActionVoiceSoundIds.TSUMO, after = tsumoSounds))
                val settled = context.client.level?.entitiesForRendering()?.any(::isWinSettlement) == true
                context.check("The win settlement appears", settled) && context.winSettlementScreenshots("ippatsu-tsumo-settlement", tableId)
            },
        )
    }

    /**
     * 輪到本機玩家打牌時，以玩家右鍵的方式點剛摸到的牌，等伺服器把它打進牌河。
     *
     * - 點擊經過遊戲的實體互動，與玩家在遊戲中右鍵相同。
     * - 先等本機提示與伺服器為這位玩家建立的提示相同，點擊帶的就是伺服器會核對的決策鍵。
     * - 牌進牌河之後讀伺服器採用的真人命令，確認打出這張牌的是玩家自己，而不是逾時代打。
     * - 對局不見了、換了一局，或本機玩家的牌河在等待期間變了（這一巡已經過去），就不可能再等到，等待以失敗結束。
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
        val prompted = awaitOwnTurnPrompt(context, tableId, playerId, start)
        val promptedDetail = (prompted as? AutotestWaitResult.Failed)?.reason ?: context.offeredActions()
        if (!context.check("The local player's discard is prompted", prompted is AutotestWaitResult.Ready, promptedDetail)) return
        val game = services.gameRepository.getGame(tableId)
        val drawn = game?.tableState?.players?.firstOrNull { it.id == playerId }?.hand?.lastDrawn
        if (!context.check("The local player has a drawn tile", drawn != null) || game == null || drawn == null) return
        val tile = currentMatchTiles(context.client, tableId)[drawn.id]
        if (!context.check("The drawn tile is on the client", tile != null) || tile == null) return
        context.client.gameMode?.interact(player, tile, InteractionHand.MAIN_HAND)
        val discarded = context.waitUntil {
            services.gameRepository.getGame(tableId)?.tableState?.players?.firstOrNull { it.id == playerId }?.discardPile?.entries?.lastOrNull()?.tile?.id == drawn.id
        }
        if (!context.check("Clicking the drawn tile discards it", discarded)) return
        val commands = debug.humanCommands.commands(game.matchId).filter { it.playerId == playerId }
        val source = commands.lastOrNull { (it.command as? GameCommand.Discard)?.tileId == drawn.id }?.source
        context.check("The player's own click discards the tile", source == HumanCommandSource.PLAYER, "source $source; ${AutotestHumanCommands.summary(commands)}")
    }

    /**
     * 等本機提示與伺服器為本機玩家建立的打牌提示相同。本機玩家這一巡已經過去或換了一局（見 [turnMarker]）時以失敗結束。
     *
     * @param context 步驟環境。
     * @param tableId 牌桌。
     * @param playerId 本機玩家。
     * @param start 開始等待之前的標記。
     * @return 等待結果。
     */
    private suspend fun awaitOwnTurnPrompt(
        context: AutotestContext,
        tableId: Uuid,
        playerId: Uuid,
        start: Triple<Uuid, Int, Int?>?,
    ): AutotestWaitResult<Unit> {
        val services = AutotestWorldServices.services()
        return context.awaitOutcome("The local player's discard prompt matches the server's") {
            val key = context.currentPrompt?.decisionKey
            val game = services.gameRepository.getGame(tableId)
            val serverKey = game?.let { services.decisionPromptFactory.create(it, playerId, PlayerDecisionPhase.OWN_TURN)?.decisionKey }
            val marker = game?.turnMarker(playerId)
            when {
                key != null && key == serverKey -> AutotestWaitOutcome.Ready(Unit)
                start == null || marker != start ->
                    AutotestWaitOutcome.Failed("The local player's turn passed or the game changed while waiting: $start -> $marker, client $key")
                else -> AutotestWaitOutcome.Pending("client $key, server own turn $serverKey")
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
        if (!context.clickAutomaticStatusRows()) return
        // 與玩家右鍵自己的手牌相同，重新打開仍有效的選擇畫面。
        context.client.setScreen(null)
        GlobalContext.get().get<PlayerDecisionHudController>().reopen()
        if (!context.check("The decision screen opens for the pon", context.waitForScreen("PlayerDecisionScreen"))) return
        context.waitTicks(SCREEN_SETTLE_TICKS)
        context.screenshot("pon-decision-screen")
        val ponSounds = AutotestRuntime.peekSounds().size
        if (!context.check("Pon is accepted", context.submit(pon))) return
        context.check("The pon call is voiced", context.waitForSound(RiichiGameActionVoiceSoundIds.PON, after = ponSounds))
        if (!context.check("The pon presentation finishes", context.waitUntilTableIdle())) return
        context.tableScreenshots("before-pao-pon-called")
    }

    /**
     * 在聊天畫面點擊自動操作狀態 HUD 的「自動和牌」，等伺服器確認打開後截圖，再點一次關回去。
     *
     * 這時對局等著本機玩家決定要不要碰，沒有可以和的牌，打開自動和牌不會替玩家做出任何動作。
     *
     * @return 兩次點擊都換成伺服器確認的狀態時為 true。
     */
    private suspend fun AutotestContext.clickAutomaticStatusRows(): Boolean {
        val clicks = GlobalContext.get().get<AutomaticControlStatusHudClicks>()
        val coordinator = GlobalContext.get().get<ClientAutomaticControlUpdateCoordinator>()
        val controlId = BuiltInAutomaticControlIds.AUTO_WIN
        val initial = controlId in coordinator.snapshot()?.enabledControlIds.orEmpty()
        client.setScreen(ChatScreen(""))
        if (!check("The chat screen opens", waitUntil { client.screen is ChatScreen })) return false
        try {
            listOf(!initial, initial).forEachIndexed { index, expected ->
                val screen = checkNotNull(client.screen)
                val center = clicks.rowCenter(screen, controlId)
                if (!check("The automatic status HUD shows auto win in the chat screen", center != null)) return false
                val (x, y) = checkNotNull(center)
                if (index == 0) {
                    AutotestCursor.placeAt(client, x, y)
                    waitTicks(SCREEN_SETTLE_TICKS)
                    screenshot("automatic-status-hover")
                }
                AutotestMouse.click(client, x, y)
                val confirmed = waitUntil { (controlId in coordinator.snapshot()?.enabledControlIds.orEmpty()) == expected }
                if (!check("Clicking the auto win row turns it ${if (expected) "on" else "off"}", confirmed)) return false
                if (index == 0) {
                    waitTicks(SCREEN_SETTLE_TICKS)
                    screenshot("automatic-status-clicked")
                }
            }
        } finally {
            AutotestCursor.release()
            client.setScreen(null)
        }
        return true
    }

    /**
     * 等到指定的聲音在送出動作之後被要求播放。
     *
     * - 只看送出前已記下的 [after] 筆之後的聲音，同一步驟較早的場景留下的同一個聲音不算。
     * - 呼叫的場景裡，送出之後其他三家做不出同一個宣告：一發自摸的其他三家是只會摸切的腳本 AI，碰之後輪到本機玩家打牌，
     *   這一步不打。所以等到的就是本機玩家的宣告聲。
     *
     * @param soundId 聲音識別碼。
     * @param after 送出動作之前已記下的聲音筆數。
     * @return 等到時為 true。
     */
    private suspend fun AutotestContext.waitForSound(soundId: String, after: Int): Boolean = waitUntil { heardSince(soundId, after) }

    /**
     * 指定的聲音在送出動作之後是否已被要求播放，不等待；計算方式同 [waitForSound]。
     *
     * @param soundId 聲音識別碼。
     * @param after 送出動作之前已記下的聲音筆數。
     * @return 已記下時為 true。
     */
    private fun heardSince(soundId: String, after: Int): Boolean = AutotestRuntime.peekSounds().drop(after).any { it.soundId == soundId }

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
