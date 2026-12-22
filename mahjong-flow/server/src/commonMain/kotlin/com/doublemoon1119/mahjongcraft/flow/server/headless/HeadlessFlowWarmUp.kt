package com.doublemoon1119.mahjongcraft.flow.server.headless

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore

/**
 * 在隔離的權威狀態裡跑一場全 AI 對局的開局與前幾步，讓伺服器第一次真正開局前，開局會用到的程式已經載入並執行過。
 *
 * - 每次呼叫都用新的 [AuthoritativeStateStore]，不碰正式的對局、房間或存檔，也不發出任何呈現通知。
 * - 對局走正式的建立房間、加入 AI、開局與自動推進用例，所以規則、AI 與可見範圍的程式都會實際執行。
 * - 每場最多推進 [maxSteps] 步；對局提早停下時就結束。
 * - 適合第一次執行程式時才載入或最佳化的執行環境，例如 JVM。是否呼叫由平台決定。
 *
 * @property registries 執行環境已完成登記並凍結的規則整合。
 * @property decisionExecutor 呼叫 AI 策略的執行器。
 * @property maxSteps 開局後最多推進的自動步驟數。
 * @property matchSeed 每場使用的對局種子，null 時每場以安全亂數產生。
 * @property ids 每場產生識別碼的來源。種子相同，而且開始時來源的狀態也相同，才會得到同樣的對局。
 */
class HeadlessFlowWarmUp(
    private val registries: HeadlessFlowRegistries,
    private val decisionExecutor: AiDecisionExecutor,
    private val maxSteps: Int = DEFAULT_MAX_STEPS,
    private val matchSeed: MatchSeed? = null,
    private val ids: IdSource = IdSource.RANDOM,
) {
    init {
        require(maxSteps >= 0) { "maxSteps must not be negative: $maxSteps" }
    }

    /**
     * 以 [config] 跑一場開局與前幾步，結果直接丟棄。
     *
     * @param config 這一場的設定，例如某條規則的預設設定。
     * @return 實際推進的自動步驟數。
     * @throws IllegalStateException 房間、AI 座位或開局被拒絕時拋出。
     */
    suspend fun run(config: GameConfig): Int {
        val session = HeadlessFlowSession(
            registries = registries,
            store = AuthoritativeStateStore(),
            decisionExecutor = decisionExecutor,
            ids = ids,
        )
        val venueId = ids.next()
        val host = ids.next()
        val ruleModuleId = registries.moduleRegistry.getModule(config.ruleConfig).id
        val created = session.createRoom(venueId, host, config, hostAiStrategyKey = registries.aiStrategyRegistry.defaultKeyFor(ruleModuleId))
        check(created is Outcome.Success) { "Warm-up room was rejected: $created" }
        repeat(config.ruleConfig.maxPlayers - 1) {
            val added = session.addAiPlayer(venueId, host)
            check(added is Outcome.Success) { "Warm-up AI seat was rejected: $added" }
        }
        val started = session.startGame(roomId = venueId, operatorId = host, matchSeed = matchSeed)
        check(started is Outcome.Success) { "Warm-up opening was rejected: $started" }
        var steps = 0
        while (steps < maxSteps && session.step(started.value)) steps++
        return steps
    }

    private companion object {
        /** 開局後預設推進的步數：涵蓋開局的規則選擇與前幾次摸打。 */
        const val DEFAULT_MAX_STEPS = 16
    }
}
