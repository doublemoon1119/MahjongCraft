@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.riichiFamilyScenarioModule
import kotlin.time.Duration.Companion.minutes

/**
 * 壓力重播實體牌牆開局的情境三次：每一次都換上新的開局、整批重建桌面，三次都成功。
 *
 * - 需要前面步驟開好的牌局。
 * - 情境把牌桌換成日麻的實體牌牆開局，排在台灣麻將的情境之前。
 * - 每一次重建都把開局世代加一，所以結束後的開局世代比載入前多三。
 */
internal object AutotestScenarioStressStep : AutotestStep {
    override val id: String = "scenario-stress"

    override suspend fun run(context: AutotestContext) {
        if (!context.check("A game is ready before the scenario stress replay", context.ensureGameRunning())) return
        val tableId = checkNotNull(AutotestTable.tableId)
        val repository = AutotestWorldServices.services().gameRepository
        val current = repository.getGame(tableId)
        if (!context.check("The table has a game before the stress replay", current != null)) return
        checkNotNull(current)
        val buildsWall = riichiFamilyScenarioModule(current).config.buildsWall
        if (!context.check("The table builds a physical wall before the stress replay", buildsWall)) return
        val before = current.openingGeneration
        val feedback = context.runCommand("mahjongcraft debug scenario stress $SCENARIO_ID $PRESENTATION_COUNT")
        // 指令只排程載入，結果在每一批重建都結束後才以回饋送回。
        val answered = context.waitUntil(STRESS_TIMEOUT) { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result within $STRESS_TIMEOUT" }
        if (!context.check("The scenario is rebuilt $PRESENTATION_COUNT times", answered && feedback.succeeded, detail)) return
        val after = repository.getGame(tableId)?.openingGeneration
        context.check("Every rebuild starts a new opening", after == before + PRESENTATION_COUNT, "before=$before after=$after")
        if (context.checkHandOrderAtRest(label = "after the scenario stress replay", requireTimeline = true) == null) return
        context.tableScreenshots("scenario-stress")
    }

    /** 實體牌牆開局的情境。 */
    private const val SCENARIO_ID = "mahjongcraft:riichi/debug/wall_opening"

    /** 重建的次數，包括第一次載入。 */
    private const val PRESENTATION_COUNT = 3

    /** 等三次重建結果的最長時間。比載入指令自己等牌桌空下來的上限更長，失敗時收到的是指令回報的原因。 */
    private val STRESS_TIMEOUT = 5.minutes
}
