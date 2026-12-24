package com.doublemoon1119.mahjongcraft.flow.server.game.round.internal

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ContinuingWinSettlementDetail
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundContinuationContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.WinRoundContinuationResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.platform.WinRoundContinuationChain
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.uuid.Uuid

/** [WinRoundContinuationChain] 以登記的 resolver 加上額外 resolver 判定，規則與登記表相同。 */
class WinRoundContinuationChainTest {
    /** 解析器所屬的立直規則模組。 */
    private val module = RiichiRuleModule("mahjongcraft:riichi", RiichiRuleConfig())

    /** 用於建立和牌後去留情境的贏家。 */
    private val winner = FakeMahjongPlayerFactory.create()

    /** 共用的結算前後狀態與和牌資訊。 */
    private val context = WinRoundContinuationContext(
        previousTableState = FakeRiichiTableStateFactory.create(players = listOf(winner), config = RiichiRuleConfig()),
        settledTableState = FakeRiichiTableStateFactory.create(players = listOf(winner), config = RiichiRuleConfig()),
        winnerPlayerIds = setOf(winner.id),
        ronDiscarderId = null,
        winningTileId = Uuid.random(),
    )

    /** 繼續本局的結果。 */
    private val continueRound = WinRoundDirective.ContinueRound(
        newlyFinishedPlayerIds = setOf(winner.id),
        nextPlayerId = winner.id,
        settlementDetail = ContinuingWinSettlementDetail.SCORE_CHANGES_ONLY,
    )

    /** 額外的 resolver 與登記的 resolver 一起依優先序、同優先序依完整登記鍵排序，只判定目前規則的項目，第一個非 null 生效。 */
    @Test
    fun `additional resolvers join the registered order`() {
        val calls = mutableListOf<String>()
        val registry = WinRoundContinuationResolverRegistry().apply {
            register(recordingResolver(id = "test:registered_high", ruleModuleId = module.id, priority = 20, calls = calls, result = null))
            register(recordingResolver(id = "test:registered_b", ruleModuleId = module.id, priority = 10, calls = calls, result = continueRound))
            freeze()
        }
        val additional = listOf(
            recordingResolver(id = "test:additional_a", ruleModuleId = module.id, priority = 10, calls = calls, result = null),
            recordingResolver(id = "test:foreign", ruleModuleId = "test:other_rule", priority = 100, calls = calls, result = continueRound),
        )

        val directive = WinRoundContinuationChain.of(registry, additional).resolve(context, module).directive

        assertEquals(listOf("test:registered_high", "test:additional_a", "test:registered_b"), calls)
        assertEquals(continueRound, directive)
    }

    /** 沒有 resolver 成立時本局結束。 */
    @Test
    fun `nothing matching ends the round`() {
        val registry = WinRoundContinuationResolverRegistry().apply { freeze() }
        val additional = listOf(recordingResolver(id = "test:none", ruleModuleId = module.id, priority = 0, calls = mutableListOf(), result = null))

        assertEquals(WinRoundDirective.EndRound, WinRoundContinuationChain.of(registry, additional).resolve(context, module).directive)
    }

    /** resolver 拋出的例外照常往外傳，不被略過。 */
    @Test
    fun `a failing resolver propagates its exception`() {
        val failure = IllegalStateException("resolver failed")
        val failing = object : WinRoundContinuationResolver {
            override val id: String = "test:failing"
            override val ruleModuleId: String = module.id
            override val priority: Int = 0

            override fun resolve(context: WinRoundContinuationContext, ruleModule: MahjongRuleModule<*>): WinRoundDirective = throw failure
        }
        val chain = WinRoundContinuationChain.of(WinRoundContinuationResolverRegistry().apply { freeze() }, listOf(failing))

        assertSame(failure, assertFailsWith<IllegalStateException> { chain.resolve(context, module) })
    }

    /** 額外的 resolver 與已登記的重複時拒絕，訊息帶完整登記鍵；彼此重複也拒絕；ID 必須是命名空間格式。 */
    @Test
    fun `duplicate or malformed additional resolvers are rejected`() {
        val registry = WinRoundContinuationResolverRegistry().apply {
            register(recordingResolver(id = "test:dup", ruleModuleId = module.id, priority = 0, calls = mutableListOf(), result = null))
            freeze()
        }
        val duplicate = recordingResolver(id = "test:dup", ruleModuleId = module.id, priority = 0, calls = mutableListOf(), result = null)
        val pair = recordingResolver(id = "test:pair", ruleModuleId = module.id, priority = 0, calls = mutableListOf(), result = null)

        val error = assertFailsWith<IllegalArgumentException> { WinRoundContinuationChain.of(registry, listOf(duplicate)) }
        assertEquals("Win round continuation resolver already registered: ${module.id}/test:dup", error.message)
        assertFailsWith<IllegalArgumentException> { WinRoundContinuationChain.of(registry, listOf(pair, pair)) }
        assertFailsWith<IllegalArgumentException> {
            WinRoundContinuationChain.of(registry, listOf(recordingResolver(id = "plain", ruleModuleId = module.id, priority = 0, calls = mutableListOf(), result = null)))
        }
    }

    /** 尚未凍結的登記表不能用來建立判定。 */
    @Test
    fun `an unfrozen registry is rejected`() {
        assertFailsWith<IllegalStateException> { WinRoundContinuationChain.of(WinRoundContinuationResolverRegistry(), emptyList()) }
    }

    /** 建立判定不改變登記表：登記表照樣只判定自己的 resolver。 */
    @Test
    fun `building a chain leaves the registry unchanged`() {
        val calls = mutableListOf<String>()
        val registry = WinRoundContinuationResolverRegistry().apply { freeze() }
        WinRoundContinuationChain.of(registry, listOf(recordingResolver(id = "test:extra", ruleModuleId = module.id, priority = 0, calls = calls, result = continueRound)))

        assertEquals(WinRoundDirective.EndRound, registry.resolve(context, module).directive)
        assertEquals(emptyList(), calls)
        assertEquals(emptySet(), registry.registrationKeys)
    }

    /**
     * 建立會記錄呼叫的測試解析器。
     *
     * @param id 解析器的註冊識別碼。
     * @param ruleModuleId 所屬規則模組的識別碼。
     * @param priority 解析器的執行優先序。
     * @param calls 依呼叫順序收集解析器識別碼的清單。
     * @param result 每次呼叫要回傳的指示。null 表示交由後續解析器判定。
     * @return 測試解析器。
     */
    private fun recordingResolver(
        id: String,
        ruleModuleId: String,
        priority: Int,
        calls: MutableList<String>,
        result: WinRoundDirective?,
    ): WinRoundContinuationResolver = object : WinRoundContinuationResolver {
        override val id: String = id
        override val ruleModuleId: String = ruleModuleId
        override val priority: Int = priority

        override fun resolve(context: WinRoundContinuationContext, ruleModule: MahjongRuleModule<*>): WinRoundDirective? {
            calls += id
            return result
        }
    }
}
