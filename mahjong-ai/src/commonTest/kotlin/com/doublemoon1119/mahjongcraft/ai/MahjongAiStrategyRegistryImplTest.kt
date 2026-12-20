package com.doublemoon1119.mahjongcraft.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
/**
 * [MahjongAiStrategyRegistryImpl] 的單元測試類別。
 */
class MahjongAiStrategyRegistryImplTest {
    /** 不登記額外動作的明確測試 registry。 */
    private val extensionActionRegistry = ExtensionGameActionAiRegistry(MahjongModuleRegistryImpl())

    /** 策略工廠收到的執行期服務。 */
    private val services = RegisteredAiStrategyServices(
        moduleRegistry = MahjongModuleRegistryImpl(),
        extensionActionRegistry = extensionActionRegistry,
        opponentModelRegistry = OpponentModelRegistry(),
        ruleDecisionAiRegistry = RuleDecisionAiRegistry(),
    )

    /**
     * 驗證 [MahjongAiStrategyRegistryImpl.register] 後，[MahjongAiStrategyRegistryImpl.resolve]
     * 能拿到對應的策略實例。
     */
    @Test
    fun `test resolve returns strategy registered for key`() {
        val strategy = RandomAiStrategy(services)
        val registry = MahjongAiStrategyRegistryImpl(defaultKey = "test:default", services = services).apply {
            register(MahjongAiStrategyDefinition("test:custom") { strategy })
        }

        assertSame(strategy, registry.resolve("test:custom"))
    }

    /**
     * 驗證 [MahjongAiStrategyRegistryImpl.resolve] 對 null key 優雅退回 `defaultKey` 對應的策略。
     */
    @Test
    fun `test resolve with null key falls back to default`() {
        val defaultStrategy = RandomAiStrategy(services)
        val registry = MahjongAiStrategyRegistryImpl(defaultKey = "test:default", services = services).apply {
            register(MahjongAiStrategyDefinition("test:default") { defaultStrategy })
        }

        assertSame(defaultStrategy, registry.resolve(null))
    }

    /**
     * 驗證 [MahjongAiStrategyRegistryImpl.resolve] 對未知 key 優雅退回 `defaultKey` 對應的策略，
     * 而不是拋出例外——避免在對局進行中因為 key 對應的策略消失（例如來源 mod 被移除）而中斷遊戲。
     */
    @Test
    fun `test resolve with unknown key falls back to default`() {
        val defaultStrategy = RandomAiStrategy(services)
        val registry = MahjongAiStrategyRegistryImpl(defaultKey = "test:default", services = services).apply {
            register(MahjongAiStrategyDefinition("test:default") { defaultStrategy })
        }

        assertSame(defaultStrategy, registry.resolve("unknown"))
    }

    /** 驗證 [MahjongAiStrategyRegistryImpl.getAllStrategyKeys] 依註冊順序列出所有 key。 */
    @Test
    fun `test getAllStrategyKeys lists keys in registration order`() {
        val registry = MahjongAiStrategyRegistryImpl(defaultKey = "test:b", services = services).apply {
            register(MahjongAiStrategyDefinition("test:b") { RandomAiStrategy(services) })
            register(MahjongAiStrategyDefinition("test:a") { RandomAiStrategy(services) })
        }

        assertEquals(listOf("test:b", "test:a"), registry.getAllStrategyKeys().toList())
    }

    /** 驗證同一個 key 不能註冊兩次，原本註冊的策略仍可解析。 */
    @Test
    fun `test register rejects a duplicate key`() {
        val original = RandomAiStrategy(services)
        val registry = MahjongAiStrategyRegistryImpl(defaultKey = "test:default", services = services).apply {
            register(MahjongAiStrategyDefinition("test:custom") { original })
        }

        assertFailsWith<IllegalArgumentException> { registry.register(MahjongAiStrategyDefinition("test:custom") { RandomAiStrategy(services) }) }
        assertSame(original, registry.resolve("test:custom"))
    }

    /** 驗證凍結後不能再註冊策略，已註冊的策略仍可解析。 */
    @Test
    fun `test register after freeze throws`() {
        val strategy = RandomAiStrategy(services)
        val registry = MahjongAiStrategyRegistryImpl(defaultKey = "test:default", services = services).apply {
            register(MahjongAiStrategyDefinition("test:default") { strategy })
            freeze()
        }

        assertFailsWith<IllegalStateException> { registry.register(MahjongAiStrategyDefinition("test:late") { strategy }) }
        assertSame(strategy, registry.resolve("test:default"))
    }

    /** 解析策略時，工廠收到建立登記表時提供的執行期服務。 */
    @Test
    fun `test factories receive the services given to the registry`() {
        val received = mutableListOf<AiStrategyServices>()
        val registry = MahjongAiStrategyRegistryImpl(defaultKey = "test:default", services = services).apply {
            register(MahjongAiStrategyDefinition("test:default") { given -> RandomAiStrategy(given).also { received += given } })
        }

        registry.resolve("test:default")

        assertSame(services, received.single())
    }
}
