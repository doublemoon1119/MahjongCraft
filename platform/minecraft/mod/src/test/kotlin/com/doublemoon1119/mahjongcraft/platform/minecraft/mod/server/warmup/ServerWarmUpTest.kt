package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.warmup

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ServerWarmUpTest {
    /** 兩份測試設定。 */
    private val configs = listOf(GameConfig(RiichiRuleConfig()), GameConfig(TaiwanRuleConfig()))

    /** 先預先載入類別，再依序跑每一份設定；完成後不再重做。 */
    @Test
    fun `warms up once in order`() = runTest {
        val calls = mutableListOf<String>()
        val warmUp = ServerWarmUp(
            preloadClasses = {
                calls += "preload"
                ReachableClassPreloader.Result(loaded = 1, failed = 0)
            },
            runMatch = { config ->
                calls += config.ruleConfig::class.simpleName!!
                0
            },
        )

        assertNotNull(warmUp.start(backgroundScope) { configs }).join()

        assertEquals(listOf("preload", "RiichiRuleConfig", "TaiwanRuleConfig"), calls)
        assertNull(warmUp.start(backgroundScope) { configs })
    }

    /** 預先載入或某一場失敗時，其餘步驟照樣進行，熱身仍算完成。 */
    @Test
    fun `failures do not stop the other steps`() = runTest {
        val ran = mutableListOf<GameConfig>()
        val warmUp = ServerWarmUp(
            preloadClasses = { error("preload failed") },
            runMatch = { config ->
                ran += config
                check(config != configs.first()) { "match failed" }
                0
            },
        )

        assertNotNull(warmUp.start(backgroundScope) { configs }).join()

        assertEquals(configs, ran)
        assertNull(warmUp.start(backgroundScope) { configs })
    }

    /** 熱身中途被取消時，下一次可以重新開始。 */
    @Test
    fun `a cancelled warm-up starts again next time`() = runTest {
        val entered = CompletableDeferred<Unit>()
        val never = CompletableDeferred<Int>()
        val warmUp = ServerWarmUp(
            preloadClasses = { ReachableClassPreloader.Result(loaded = 0, failed = 0) },
            runMatch = {
                entered.complete(Unit)
                never.await()
            },
        )
        val first = assertNotNull(warmUp.start(backgroundScope) { configs })
        entered.await()

        first.cancel()
        first.join()

        assertNotNull(warmUp.start(backgroundScope) { emptyList() }).join()
    }

    /** 熱身在開始執行前就被取消（例如剛開存檔就關閉）時，下一次也可以重新開始。 */
    @Test
    fun `a warm-up cancelled before it runs starts again next time`() = runTest {
        var preloads = 0
        val warmUp = ServerWarmUp(
            preloadClasses = {
                preloads++
                ReachableClassPreloader.Result(loaded = 0, failed = 0)
            },
            runMatch = { 0 },
        )
        // 測試排程器在測試本體讓出執行緒之前不會開始執行這個工作。
        val first = assertNotNull(warmUp.start(backgroundScope) { configs })

        first.cancel()
        first.join()

        assertEquals(0, preloads)
        assertNotNull(warmUp.start(backgroundScope) { emptyList() }).join()
        assertEquals(1, preloads)
    }
}
