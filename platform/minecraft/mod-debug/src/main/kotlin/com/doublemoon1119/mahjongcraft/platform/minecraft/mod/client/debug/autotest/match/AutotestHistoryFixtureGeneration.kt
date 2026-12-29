package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestHistoryFixturesStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.history.HistoryGenerationController
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.HistoryGenerationStartResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture.HistoryFixture
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture.HistoryFixtures
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import kotlin.coroutines.CoroutineContext

/**
 * 在背景依序產生全部測試牌譜（[HistoryFixtures.ALL]），讓產生與其他步驟同時進行，`replay` 步驟最後才讀結果。
 *
 * - 由 [AutotestHistoryFixturesStep] 開始；沒有開始過時 `replay` 自己開始，見 [start]。
 * - 產生器一次只產生一份，所以一份完成才開始下一份。每一份的結果（封存的對局識別碼或失敗原因）分開記下，一份失敗不影響其他份。
 * - 工作屬於那個世界的程式範圍，世界關閉時一起取消。換了世界或伺服器時重新開始。
 * - 等待產生完成以產生器的進度改變為訊號，不輪詢。
 */
internal object AutotestHistoryFixtureGeneration {
    /**
     * 一份測試牌譜的結果。
     *
     * @property matchId 封存的對局識別碼；失敗時為 null。
     * @property failure 失敗原因；成功時為 null。
     */
    data class Outcome(val matchId: String?, val failure: String?)

    /**
     * 一次背景產生。
     *
     * @property server 產生時的整合伺服器。
     * @property outcomes 全部測試牌譜的結果，依 [HistoryFixtures.ALL] 的順序。
     */
    private class Generation(val server: MinecraftServer, val outcomes: Deferred<Map<HistoryFixture, Outcome>>)

    /** 目前這次背景產生。只在用戶端主執行緒讀寫。 */
    private var current: Generation? = null

    /**
     * 在 [server] 上開始背景產生；同一個伺服器已經開始過時沿用。
     *
     * @param server 整合伺服器。
     * @return 全部測試牌譜的結果。
     */
    fun start(server: MinecraftServer): Deferred<Map<HistoryFixture, Outcome>> {
        current?.takeIf { it.server === server && !it.outcomes.isCancelled }?.let { return it.outcomes }
        val runtime = AutotestWorldServices.runtime(server)
        val services = runtime.services
        val generation = AutotestWorldServices.debug(server).historyGeneration
        val outcomes = services.appScope.async(services.dispatchers.default) {
            HistoryFixtures.ALL.associateWith { fixture -> generate(generation, fixture, services.dispatchers.main) }
        }
        current = Generation(server, outcomes)
        return outcomes
    }

    /**
     * 查詢開始過的背景產生是否因為離開世界而中斷，不能再用在 [server] 上。
     *
     * @param server 整合伺服器。
     * @return 開始過，但 [start] 必須在 [server] 上重新開始時為 true。沒有開始過時為 false。
     */
    fun isInterrupted(server: MinecraftServer): Boolean = current?.let { it.server !== server || it.outcomes.isCancelled } == true

    /**
     * 在 [server] 上只產生一份測試牌譜。不可與 [start] 同時進行：產生器一次只產生一份。
     *
     * @param server 整合伺服器。
     * @param fixture 測試牌譜。
     * @return 結果。
     */
    fun startSingle(server: MinecraftServer, fixture: HistoryFixture): Deferred<Outcome> {
        val services = AutotestWorldServices.runtime(server).services
        val generation = AutotestWorldServices.debug(server).historyGeneration
        return services.appScope.async(services.dispatchers.default) { generate(generation, fixture, services.dispatchers.main) }
    }

    /**
     * 產生一份測試牌譜，等它結束。
     *
     * @param generation 產生器。
     * @param fixture 測試牌譜。
     * @param main 伺服器主執行緒，在這裡要求開始。
     * @return 結果。
     */
    private suspend fun generate(generation: HistoryGenerationController, fixture: HistoryFixture, main: CoroutineContext): Outcome {
        val batchId = when (val result = withContext(main) { generation.startFixture(fixture.id) }) {
            is HistoryGenerationStartResult.Started -> result.batchId
            else -> return Outcome(matchId = null, failure = "The generation refused to start: $result")
        }
        val progress = generation.awaitBatchFinished(batchId)
        return when {
            progress == null -> Outcome(matchId = null, failure = "The history generation no longer belongs to this save")
            progress.batchId != batchId -> Outcome(matchId = null, failure = "Another generation batch replaced this one: $progress")
            progress.failure != null -> Outcome(matchId = null, failure = "The history generation stopped: ${progress.failure}")
            progress.running -> Outcome(matchId = null, failure = "The finished generation still reports running: $progress")
            else -> progress.archivedMatchIds.singleOrNull()?.let { Outcome(matchId = it, failure = null) }
                ?: Outcome(matchId = null, failure = "progress $progress")
        }
    }
}
