package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestClientRunner.Companion.withStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endRoundByCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.holdLocalTurn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.offeredActions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.submit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitForAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.MatchSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugReturnToRoomGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.TablePresentationCleaner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.state.TableSource
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import net.minecraft.server.MinecraftServer
import net.minecraft.world.phys.AABB
import java.util.UUID
import kotlin.uuid.Uuid

/**
 * 整場結束後、回到房間之前存檔離開再重新進入：整場結算面板讀檔後仍會播完，播完才回房。
 *
 * - 每個案例把房間改成一局戰開一場，載入情境並宣告立直。一局戰打完一局就結束。
 * - 接手：本機玩家自摸，立直棒由和牌者收下，終局不改變桌況，桌子在面板播放中寫入桌面紀錄。存檔前把控制方塊的整桌期限
 *   收回到現在，回房由回房等待點擋住。重新進入後同一個面板還在、沒有另外生成，面板結束之後才回房。
 * - 重建：等輪到本機玩家時以 `/mahjongcraft debug round end` 結束這一局，留在桌上的立直棒在終局分給第一名，終局的桌況與
 *   桌上呈現的不同，桌子不寫入紀錄。重新進入後重建桌面並重新生成一個面板，面板從存檔之後才開始，面板結束之後才回房。
 * - 沒有面板：本機玩家自摸，並在呈現等待點擋住面板的呈現工作。工作還沒完成時桌子不寫入紀錄，存檔時面板還沒生成。
 *   重新進入後重建桌面並生成面板，面板結束之後才回房。
 * - 面板已播完：本機玩家自摸，面板播完、回房被回房等待點擋住時存檔，桌子寫入紀錄但沒有還在播的面板。重新進入後接手桌面，
 *   重新生成面板，面板從存檔之後才開始，面板結束之後才回房。
 * - 存檔前的回房一律由回房等待點擋住。回房以回房等待點觀察：停住當下記下的遊戲時間不早於面板結束。
 * - 每個案例都先在呈現等待點擋住面板，之後才以原速放行或存檔，所以面板從出現到存檔的時機不受加速影響。
 * - 加速的一輪中，打到面板被擋住為止，以及面板出現後等它播完、等回房，在刻速租約下執行；面板出現、存檔離開與重新進入一律以原速
 *   進行，因為重新進入會換掉整合伺服器。
 * - 步驟結束時（包括檢查失敗而提早結束時）中止牌桌上的對局，並還原房間原本的設定。程式例外中斷時不做這個收尾。
 */
internal object AutotestMatchSettlementReloadStep : AutotestStep {
    override val id: String = "match-settlement-reload"

    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.SELF

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        if (!context.check("The table is a room before the step", context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for a one-hand match"))) return
        val original = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig
        if (!context.check("The room has settings", original != null)) return
        checkNotNull(original)
        try {
            for (case in Case.entries) {
                if (!context.checkCase(tableId, original, case)) break
            }
        } finally {
            // 提早結束時兩個等待點可能都還擋著，收尾要等牌桌回房，所以都放開。刻速改不回來時可能已離開世界，沒有等待點可放。
            context.client.singleplayerServer?.let { server ->
                AutotestWorldServices.debug(server).presentationGate.open(tableId)
                AutotestWorldServices.debug(server).returnGate.release(tableId)
            }
        }
        if (!context.check("The world is open at the end of the step", context.client.singleplayerServer != null)) return
        val inRoom = context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the match settlement reload step")
        if (!context.check("The table is a room at the end of the step", inRoom)) return
        if (AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig != original) {
            context.applyRoomSettings(tableId, original, "The room uses its original settings")
        }
    }

    /** 案例：存檔時面板與桌面紀錄的狀態。 */
    private enum class Case(val label: String) {
        /** 自摸終局，面板播放中桌子寫入紀錄，讀檔後接手。 */
        ADOPT("adopt"),

        /** 以指令結束這一局，終局分了立直棒，桌子不寫入紀錄，讀檔後重建。 */
        REBUILD("rebuild"),

        /** 自摸終局，面板的呈現工作被擋住，存檔時面板還沒生成，桌子不寫入紀錄。 */
        NO_PANEL("no panel"),

        /** 自摸終局，面板播完、回房被擋住時存檔，桌子寫入紀錄但保存名單中沒有還在播的面板。 */
        ENDED_PANEL("ended panel"),
    }

    /**
     * 執行一個案例。
     *
     * @param tableId 牌桌。
     * @param original 房間原本的設定。
     * @param case 案例。
     * @return 每一項都成立時為 true。
     */
    private suspend fun AutotestContext.checkCase(tableId: Uuid, original: GameConfig, case: Case): Boolean {
        val name = case.label
        var played: Game? = null
        val restored = withStepTickLease(client.singleplayerServer) { played = playUntilPanelHeld(tableId, original, case) }
        val started = played?.takeIf { restored } ?: return false
        val gate = AutotestWorldServices.debug().presentationGate
        val savingGate = AutotestWorldServices.debug().returnGate
        val before = when (case) {
            Case.NO_PANEL -> {
                if (!check("[$name] The waiting panel keeps the table from being recorded", !recorded(tableId) && onServer { panels(it, tableId).isEmpty() })) return false
                emptyMap<UUID, Long>()
            }
            Case.ENDED_PANEL -> {
                gate.open(tableId)
                val shown = waitUntil { onServer { server -> panels(server, tableId).isNotEmpty() } }
                if (!check("[$name] The panel is shown", shown)) return false
                val held = awaitHeldReturn(savingGate, tableId, started.matchId)
                if (!check("[$name] The panel ends and the return waits", held && onServer { panels(it, tableId).isEmpty() })) return false
                if (!check("[$name] The table is recorded without a live panel", recorded(tableId))) return false
                emptyMap<UUID, Long>()
            }
            Case.ADOPT, Case.REBUILD -> {
                gate.open(tableId)
                val shown = waitUntil { onServer { server -> panels(server, tableId).isNotEmpty() } }
                if (!check("[$name] The panel is shown", shown)) return false
                val expectRecord = case == Case.ADOPT
                val settled = if (expectRecord) waitUntil { recorded(tableId) || !stillEnded(tableId, started.matchId) } && recorded(tableId) else !recorded(tableId)
                if (!check("[$name] The table record matches the final state", settled, "expected a record: $expectRecord")) return false
                onServer { server -> panels(server, tableId).associate { it.uuid to it.endGameTime } }
            }
        }
        val savedAt = onServer { server ->
            val now = server.overworld().gameTime
            // 接手時把控制方塊的整桌期限收回到現在，確認讀檔後由接手的面板延長，而不是靠存下的期限。
            if (case == Case.ADOPT) (server.overworld().getBlockEntity(AutotestTable.POSITION) as? MahjongTableController)?.mahjongTableState?.endPresentations(now)
            now.takeIf { before.values.all { end -> end > now } }
        }
        if (!check("[$name] The panel still plays when saving", savedAt != null, before.toString()) || savedAt == null) return false
        AutotestWorld.saveAndQuit(client)
        savingGate.release(tableId)
        if (!waitToLeaveWorld("[$name] Saved and left the world")) return false
        if (!waitToEnterWorld("[$name] Entered the world again", AutotestWorld.reenter(client))) return false
        val returnGate = AutotestWorldServices.debug().returnGate
        returnGate.arm(tableId)
        try {
            val ready = waitUntil { onServer { server -> AutotestWorldServices.services(server).tableSourceRegistry.get(tableId) is TableSource.Ready } }
            if (!check("[$name] The table is available again", ready)) return false
            val shown = waitUntil { onServer { server -> panels(server, tableId).isNotEmpty() } }
            val starts = onServer { server -> panels(server, tableId).map { it.startGameTime } }
            val after = onServer { server -> panels(server, tableId).associate { it.uuid to it.endGameTime } }
            if (!check("[$name] A panel is shown after entering again", shown, after.toString())) return false
            val expected = when (case) {
                Case.ADOPT -> after == before
                Case.REBUILD, Case.NO_PANEL, Case.ENDED_PANEL -> after.size == 1 && after.keys.none { it in before } && starts.all { it >= savedAt }
            }
            if (!check("[$name] The panel is ${if (case == Case.ADOPT) "taken over" else "shown again from the start"}", expected, "before=$before after=$after starts=$starts saved=$savedAt")) return false
            val end = after.values.single()
            val held = awaitHeldReturn(returnGate, tableId, started.matchId)
            if (!check("[$name] The table returns to the room", held, "held ${returnGate.heldMatch(tableId)}")) return false
            val heldAt = returnGate.heldAtGameTime(tableId)
            return check("[$name] The table returns to the room only after the panel ends", heldAt != null && heldAt >= end, "end $end, held at $heldAt")
        } finally {
            returnGate.release(tableId)
        }
    }

    /**
     * 開一場一局戰並打到結束，停在整場結算面板的呈現工作被等待點擋住時。存檔前的回房也已由回房等待點擋住。
     *
     * @param tableId 牌桌。
     * @param original 房間原本的設定。
     * @param case 案例，決定這一局怎麼結束。
     * @return 開局時的牌局。有檢查沒通過時為 null。
     */
    private suspend fun AutotestContext.playUntilPanelHeld(tableId: Uuid, original: GameConfig, case: Case): Game? {
        val name = case.label
        if (!check("[$name] The table is a room", endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for the next case"))) return null
        val rule = original.ruleConfig
        if (!check("[$name] The table plays riichi", rule is RiichiRuleConfig, rule::class.simpleName)) return null
        val oneHand = original.copy(ruleConfig = (rule as RiichiRuleConfig).copy(gameLength = RiichiGameLength.OneGame))
        if (!applyRoomSettings(tableId, oneHand, "[$name] The room plays a one-hand match")) return null
        if (!check("[$name] A one-hand match is ready at the table", ensureGameRunning())) return null
        if (!declareRiichi(name)) return null
        val started = checkNotNull(AutotestWorldServices.services().gameRepository.getGame(tableId))
        val gate = AutotestWorldServices.debug().presentationGate
        gate.close(tableId, setOf(PUBLISH_OPERATION))
        // 存檔前的回房一律由這個等待點擋住；停住的工作隨伺服器停止取消，對局仍是結束、還沒回房。
        val savingGate = AutotestWorldServices.debug().returnGate
        savingGate.arm(tableId)
        val handEnded = when (case) {
            Case.REBUILD -> holdLocalTurn(sameRoundAs = started)?.use { endRoundByCommand() } == true
            Case.ADOPT, Case.NO_PANEL, Case.ENDED_PANEL -> {
                val tsumo = waitForAction(BuiltInGameActionIds.TSUMO)
                check("[$name] Tsumo is offered", tsumo != null, offeredActions()) && tsumo != null && check("[$name] Tsumo is accepted", submit(tsumo))
            }
        }
        if (!handEnded) return null
        val ended = waitUntil { AutotestWorldServices.services().gameRepository.getGame(tableId)?.let { it.matchId == started.matchId && it.isMatchOver } == true }
        if (!check("[$name] The match ends with the hand", ended)) return null
        val held = waitUntil { gate.held(tableId).any { it.operation == PUBLISH_OPERATION } }
        return started.takeIf { check("[$name] The panel waits at the gate", held, gate.held(tableId).toString()) }
    }

    /**
     * 等面板播完、這一場的回房被等待點擋住。加速的一輪中在刻速租約下等。
     *
     * @param gate 回房等待點。
     * @param tableId 牌桌。
     * @param matchId 場次。
     * @return 等到，而且刻速已回到原速時為 true。
     */
    private suspend fun AutotestContext.awaitHeldReturn(gate: DebugReturnToRoomGate, tableId: Uuid, matchId: Uuid): Boolean {
        var held = false
        val restored = withStepTickLease(client.singleplayerServer) { held = waitUntil { gate.heldMatch(tableId) == matchId } }
        return held && restored
    }

    /**
     * 載入可以立直的情境並宣告立直，讓一根立直棒留在桌上。
     *
     * @param name 案例名稱。
     * @return 立直被接受時為 true。
     */
    private suspend fun AutotestContext.declareRiichi(name: String): Boolean {
        val feedback = runCommand("mahjongcraft debug scenario load $RIICHI_SCENARIO_ID")
        val answered = waitUntil { feedback.answered }
        if (!check("[$name] The scenario loads", answered && feedback.succeeded, feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" })) return false
        if (!check("[$name] The scenario presentation finishes", waitUntilTableIdle())) return false
        val riichi = waitForAction(RiichiGameAction.Riichi.id)
        if (!check("[$name] Riichi is offered", riichi != null, offeredActions()) || riichi == null) return false
        return check("[$name] Riichi is accepted", submit(riichi))
    }

    /**
     * 桌子目前會寫入含呈現內容的桌面紀錄。
     *
     * @param tableId 牌桌。
     * @return 會寫入時為 true。
     */
    private suspend fun AutotestContext.recorded(tableId: Uuid): Boolean = onServer { server ->
        AutotestWorldServices.services(server).tableAdoptionCapture.capture(server).any { it.entry.tableId == tableId && it.presented != null }
    }

    /**
     * 場地仍是已結束、還沒回房的 [matchId]。
     *
     * @param tableId 牌桌。
     * @param matchId 場次。
     * @return 仍是時為 true。
     */
    private suspend fun stillEnded(tableId: Uuid, matchId: Uuid): Boolean = AutotestWorldServices.services().gameRepository.getGame(tableId)?.let { it.matchId == matchId && it.isMatchOver } == true

    /**
     * 桌子附近屬於 [tableId] 的整場結算面板。
     *
     * @param server 整合伺服器。
     * @param tableId 牌桌。
     * @return 面板。
     */
    private fun panels(server: MinecraftServer, tableId: Uuid): List<MatchSettlementPresentationEntity> = server.overworld().getEntitiesOfClass(
        MatchSettlementPresentationEntity::class.java,
        AABB(AutotestTable.POSITION).inflate(TablePresentationCleaner.SEARCH_RADIUS),
    ) { !it.isRemoved && it.managedTableId == tableId }

    /** 這一步中止對局時使用的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_match_settlement_reload"

    /** 終局時排出整場結算面板的呈現工作名稱。 */
    private const val PUBLISH_OPERATION = "publishMatchSettlement"

    /** 本機玩家可以立直的情境。 */
    private const val RIICHI_SCENARIO_ID = "mahjongcraft:riichi/debug/ippatsu_tsumo"
}
