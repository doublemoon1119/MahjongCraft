package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.checkHandOrderAtRest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.tableScreenshots
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.riichiFamilyScenarioModule

/**
 * 壓力重播實體牌牆開局的情境三次：每一次都換上新的一場、整批重建桌面，三次都成功。
 *
 * - 需要前面步驟開好的牌局。
 * - 情境把牌桌換成日麻的實體牌牆開局，排在台灣麻將的情境之前。
 * - 每一次重建都換上新的一場，所以結束後牌桌上是另一場，開局世代為 0。
 */
internal object AutotestScenarioStressStep : AutotestStep {
    override val id: String = "scenario-stress"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        if (!context.check("A game is ready before the scenario stress replay", context.ensureGameRunning())) return
        val tableId = checkNotNull(AutotestTable.tableId)
        val repository = AutotestWorldServices.services().gameRepository
        val current = repository.getGame(tableId)
        if (!context.check("The table has a game before the stress replay", current != null)) return
        checkNotNull(current)
        val buildsWall = riichiFamilyScenarioModule(current).config.buildsWall
        if (!context.check("The table builds a physical wall before the stress replay", buildsWall)) return
        val before = current.matchId
        val feedback = context.runCommand("mahjongcraft debug scenario stress $SCENARIO_ID $PRESENTATION_COUNT")
        // 指令只排程載入，結果在每一批重建都結束後才以回饋送回。
        val answered = context.waitUntil { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" }
        if (!context.check("The scenario is rebuilt $PRESENTATION_COUNT times", answered && feedback.succeeded, detail)) return
        val after = repository.getGame(tableId)
        val renewed = after != null && after.matchId != before && after.openingGeneration == 0L
        context.check("The rebuilds leave a new match at the table", renewed, "before=$before after=${after?.matchId}/${after?.openingGeneration}")
        if (context.checkHandOrderAtRest(label = "after the scenario stress replay", requireTimeline = true) == null) return
        context.tableScreenshots("scenario-stress")
    }

    /** 實體牌牆開局的情境。 */
    private const val SCENARIO_ID = "mahjongcraft:riichi/debug/wall_opening"

    /** 重建的次數，包括第一次載入。 */
    private const val PRESENTATION_COUNT = 3
}
