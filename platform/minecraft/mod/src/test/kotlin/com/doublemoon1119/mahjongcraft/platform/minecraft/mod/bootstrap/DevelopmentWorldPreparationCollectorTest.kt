@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundContinuationContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.WinRoundContinuationResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.WinRoundContinuationResolution
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.provide
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldScopeSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

/** 驗證開發工具準備存檔的入口：提供的物件寫進來源物件、每個型別只寫一次，準備結束後一律拒絕。 */
class DevelopmentWorldPreparationCollectorTest {
    /** 這次開啟的來源物件。 */
    private val source = WorldScopeSource(WorldRuntimeTestSupport.server())

    /** 受測的準備入口。 */
    private val preparation = DevelopmentWorldPreparationCollector(source)

    /** 不判定任何情況的解析器。 */
    private val resolver = object : WinRoundContinuationResolver {
        override val ruleModuleId: String = "mahjongcraft:test"
        override val id: String = "mahjongcraft:test_resolver"
        override val priority: Int = 0

        override fun resolve(context: WinRoundContinuationContext, ruleModule: MahjongRuleModule<*>): WinRoundDirective? = null
    }

    /** 準備中提供的物件可從來源物件以型別讀回；解析器依登記順序收集。 */
    @Test
    fun `provided objects and resolvers are collected during preparation`() {
        val state = StringBuilder("state")

        preparation.provide(state)
        preparation.addWinRoundContinuation(resolver)

        assertSame(state, source.prepared(StringBuilder::class))
        assertEquals(listOf(resolver), preparation.collected)
    }

    /** 同一個型別只能提供一次；沒有提供的型別讀取時立即拋出例外。 */
    @Test
    fun `each type is provided once and missing types fail`() {
        preparation.provide(StringBuilder())

        assertFailsWith<IllegalStateException> { preparation.provide(StringBuilder()) }
        assertFailsWith<IllegalStateException> { source.prepared(Any::class) }
    }

    /** 準備結束後的登記與提供都拋出例外。 */
    @Test
    fun `nothing is accepted after preparation ends`() {
        preparation.close()

        assertFailsWith<IllegalStateException> { preparation.provide(StringBuilder()) }
        assertFailsWith<IllegalStateException> { preparation.addWinRoundContinuation(resolver) }
    }

    /** 胡牌後續判定只能寫入一次，寫入前讀取立即拋出例外。 */
    @Test
    fun `the win round continuation is written once`() {
        val resolution = object : WinRoundContinuationResolution {
            override fun resolve(context: WinRoundContinuationContext, ruleModule: MahjongRuleModule<*>): WinRoundDirective = error("unused")
        }

        assertFailsWith<IllegalStateException> { source.winRoundContinuation() }
        source.completeWinRoundContinuation(resolution)

        assertSame(resolution, source.winRoundContinuation())
        assertFailsWith<IllegalStateException> { source.completeWinRoundContinuation(resolution) }
    }

    /** 組裝結束時依登記順序執行延後的動作，只能結束一次；結束後才登記的動作立即執行。 */
    @Test
    fun `assembly actions run once when the assembly completes`() {
        val log = mutableListOf<String>()
        source.afterAssembly { log += "first" }
        source.afterAssembly { log += "second" }

        assertEquals(emptyList(), log)
        source.completeAssembly()
        source.afterAssembly { log += "late" }

        assertEquals(listOf("first", "second", "late"), log)
        assertFailsWith<IllegalStateException> { source.completeAssembly() }
    }
}
