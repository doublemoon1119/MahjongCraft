package com.doublemoon1119.mahjongcraft.flow.common.game.service

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolver
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandValueResult
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiPointResult
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** [WinCelebrationCueResolverRegistryImpl] 解析失敗時的隔離。 */
class WinCelebrationCueResolverRegistryImplTest {
    /** 交給解析器的手牌結果。解析器不讀取內容。 */
    private val result = RiichiHandValueResult(
        yakuResults = emptyList(),
        totalHan = 0,
        totalFu = 0,
        pointResult = RiichiPointResult.Ron(1_000),
    )

    /** 依序記下回報的失敗。 */
    private val reported = mutableListOf<Pair<String, Throwable>>()

    /**
     * 建立只登記日麻解析器的 registry。
     *
     * @param resolver 要登記的解析器。
     * @return 已凍結的 registry，失敗回報到 [reported]。
     */
    private fun registryWith(resolver: WinCelebrationCueResolver) = WinCelebrationCueResolverRegistryImpl(
        failurePolicy = ExtensionFailurePolicy.Default,
        failureReporter = { ruleModuleId, cause -> reported += ruleModuleId to cause },
    ).apply {
        register(WinCelebrationCueResolverDefinition(ruleModuleId = RiichiRuleModuleIds.RIICHI, resolver = resolver))
        freeze()
    }

    /** 解析器丟出一般例外時回傳空清單，並回報失敗。 */
    @Test
    fun `a failing resolver yields no cues and is reported`() {
        val failure = IllegalStateException("resolver failed")
        val registry = registryWith { throw failure }

        assertTrue(registry.resolve(RiichiRuleModuleIds.RIICHI, result).isEmpty())
        assertEquals(listOf(RiichiRuleModuleIds.RIICHI to failure), reported.map { (id, cause) -> id to cause })
    }

    /** 解析器丟出取消例外時回傳空清單，並回報失敗。 */
    @Test
    fun `a cancellation thrown by the resolver yields no cues`() {
        val cancellation = CancellationException("resolver cancelled")
        val registry = registryWith { throw cancellation }

        assertTrue(registry.resolve(RiichiRuleModuleIds.RIICHI, result).isEmpty())
        assertEquals<List<Pair<String, Throwable>>>(listOf(RiichiRuleModuleIds.RIICHI to cancellation), reported.toList())
    }

    /** 回傳的清單在複製時丟錯，也在隔離範圍內，結果為空清單。 */
    @Test
    fun `a returned list that fails while being copied yields no cues`() {
        val failure = IllegalStateException("list failed")
        val failingList = object : AbstractList<String>() {
            override val size: Int get() = throw failure

            override fun get(index: Int): String = throw failure
        }
        val registry = registryWith { failingList }

        assertTrue(registry.resolve(RiichiRuleModuleIds.RIICHI, result).isEmpty())
        assertSame(failure, reported.single().second)
    }

    /** 回傳的是複本，解析器之後改動自己的清單不影響結果。 */
    @Test
    fun `the returned cues are a copy`() {
        val cues = mutableListOf("test:first")
        val registry = registryWith { cues }

        val resolved = registry.resolve(RiichiRuleModuleIds.RIICHI, result)
        cues += "test:second"

        assertEquals(listOf("test:first"), resolved)
    }

    /** 回傳格式錯誤或重複的理由 ID 算解析器失敗：回傳空清單並回報。 */
    @Test
    fun `malformed cues are reported as a resolver failure`() {
        listOf(listOf("big_four_winds"), listOf("test:cue", "test:cue")).forEach { cues ->
            reported.clear()
            val registry = registryWith { cues }

            assertTrue(registry.resolve(RiichiRuleModuleIds.RIICHI, result).isEmpty())
            assertIs<IllegalArgumentException>(reported.single().second)
        }
    }

    /** 失敗政策不隔離的錯誤原樣往外丟，不回報。 */
    @Test
    fun `an error the policy does not isolate is rethrown`() {
        val registry = registryWith { throw AssertionError("fatal") }

        assertFailsWith<AssertionError> { registry.resolve(RiichiRuleModuleIds.RIICHI, result) }
        assertTrue(reported.isEmpty())
    }

    /** 回報本身丟出一般例外時仍回傳空清單。 */
    @Test
    fun `a failing reporter does not stop the fallback`() {
        val registry = WinCelebrationCueResolverRegistryImpl(
            failurePolicy = ExtensionFailurePolicy.Default,
            failureReporter = { _, _ -> throw IllegalStateException("reporter failed") },
        ).apply {
            register(WinCelebrationCueResolverDefinition(ruleModuleId = RiichiRuleModuleIds.RIICHI, resolver = { throw IllegalStateException("resolver failed") }))
            freeze()
        }

        assertTrue(registry.resolve(RiichiRuleModuleIds.RIICHI, result).isEmpty())
    }
}
