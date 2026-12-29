package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext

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
