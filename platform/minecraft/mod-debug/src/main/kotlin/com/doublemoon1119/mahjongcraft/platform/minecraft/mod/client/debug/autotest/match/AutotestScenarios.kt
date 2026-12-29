package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioLoadResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid

/**
 * 載入固定牌面的情境。
 *
 * @param scenarioId 情境識別碼。
 * @param name 檢查名稱。
 * @param seat 本人坐的座位。null 時由指令決定。
 * @return 載入成功時為 true。結果已記為檢查。
 */
internal suspend fun AutotestContext.loadScenario(scenarioId: String, name: String = "The scenario $scenarioId loads", seat: Int? = null): Boolean {
    val feedback = runCommand("mahjongcraft debug scenario load $scenarioId" + seat?.let { " recover $it" }.orEmpty())
    // 指令只排程載入，結果之後才以回饋送回。
    val answered = waitUntil { feedback.answered }
    return check(name, answered && feedback.succeeded, feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" })
}

/**
 * 替機器人載入固定牌面的情境，與機器人自己下載入指令相同。
 *
 * @param bot 坐在牌桌的機器人玩家。
 * @param scenarioId 情境識別碼。
 * @return 載入成功時為 true。結果已記為檢查。
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun AutotestContext.loadBotScenario(bot: ServerPlayer, scenarioId: String): Boolean {
    val load = onServer { server -> AutotestWorldServices.debug(server).scenario.load(bot, scenarioId) }
    // 載入工作完成（含失敗或取消）時一定會結束等待。
    if (!check("The load of the scenario $scenarioId finishes", waitUntil { load.isCompleted })) return false
    val result = runCatching { load.getCompleted() }
    val loaded = result.getOrNull()
    val detail = (loaded as? DebugGameScenarioLoadResult.Rejected)?.reason ?: result.exceptionOrNull()?.message
    return check("The scenario $scenarioId loads", loaded is DebugGameScenarioLoadResult.Success, detail)
}

/**
 * 等到一張牌桌沒有在播演出。
 *
 * @param tableId 牌桌識別碼。
 * @return 在時限內停下時為 true。
 */
internal suspend fun AutotestContext.waitUntilIdle(tableId: Uuid): Boolean = waitUntil {
    !onServer { server -> AutotestWorldServices.services(server).presentationBusyTracker.isBusy(tableId) }
}
