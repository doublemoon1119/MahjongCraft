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

        assertSame(strategy, registry.resolve("test:custom", RULE))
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

        assertSame(defaultStrategy, registry.resolve(null, RULE))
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

        assertSame(defaultStrategy, registry.resolve("unknown", RULE))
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
        assertSame(original, registry.resolve("test:custom", RULE))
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
        assertSame(strategy, registry.resolve("test:default", RULE))
    }

    /** 解析策略時，工廠收到建立登記表時提供的執行期服務。 */
    @Test
    fun `test factories receive the services given to the registry`() {
        val received = mutableListOf<AiStrategyServices>()
        val registry = MahjongAiStrategyRegistryImpl(defaultKey = "test:default", services = services).apply {
            register(MahjongAiStrategyDefinition("test:default") { given -> RandomAiStrategy(given).also { received += given } })
        }

        registry.resolve("test:default", RULE)

        assertSame(services, received.single())
    }

    /** 只適用部分規則的策略只在那些規則列出與解析，其他規則改用預設策略。 */
    @Test
    fun `a rule bound strategy is only usable in its rules`() {
        val default = RandomAiStrategy(services)
        val bound = RandomAiStrategy(services)
        val registry = MahjongAiStrategyRegistryImpl(defaultKey = "test:default", services = services).apply {
            register(MahjongAiStrategyDefinition("test:bound", setOf(RULE)) { bound })
            register(MahjongAiStrategyDefinition("test:default") { default })
            freeze()
        }

        assertEquals(listOf("test:bound", "test:default"), registry.getStrategyKeysFor(RULE).toList())
        assertEquals(listOf("test:default"), registry.getStrategyKeysFor(OTHER_RULE).toList())
        assertEquals(listOf("test:bound", "test:default"), registry.getAllStrategyKeys().toList())
        assertSame(bound, registry.resolve("test:bound", RULE))
        assertSame(default, registry.resolve("test:bound", OTHER_RULE))
        assertEquals(AiStrategyAvailability.AVAILABLE, registry.availabilityOf("test:bound", RULE))
        assertEquals(AiStrategyAvailability.NOT_FOR_RULE, registry.availabilityOf("test:bound", OTHER_RULE))
        assertEquals(AiStrategyAvailability.UNKNOWN, registry.availabilityOf("test:missing", RULE))
    }

    /** 適用規則不能是空集合，識別碼也必須有 namespace。 */
    @Test
    fun `register rejects invalid rules`() {
        val registry = MahjongAiStrategyRegistryImpl(defaultKey = "test:default", services = services)

        assertFailsWith<IllegalArgumentException> { registry.register(MahjongAiStrategyDefinition("test:none", emptySet()) { RandomAiStrategy(services) }) }
        assertFailsWith<IllegalArgumentException> { registry.register(MahjongAiStrategyDefinition("test:plain", setOf("riichi")) { RandomAiStrategy(services) }) }
        assertEquals(emptySet(), registry.getAllStrategyKeys())
    }

    /** 登記後再修改原本的集合，不影響策略適用的規則。 */
    @Test
    fun `a definition keeps its own copy of the rules`() {
        val rules = mutableSetOf(RULE)
        val definition = MahjongAiStrategyDefinition("test:bound", rules) { RandomAiStrategy(services) }

        rules += OTHER_RULE

        assertEquals(setOf(RULE), definition.ruleModuleIds)
    }

    /** 預設策略沒有登記或只適用部分規則時不能完成登記。 */
    @Test
    fun `freeze requires a default strategy for every rule`() {
        assertFailsWith<IllegalStateException> { MahjongAiStrategyRegistryImpl(defaultKey = "test:default", services = services).freeze() }
        assertFailsWith<IllegalStateException> {
            MahjongAiStrategyRegistryImpl(defaultKey = "test:default", services = services).apply {
                register(MahjongAiStrategyDefinition("test:default", setOf(RULE)) { RandomAiStrategy(services) })
                freeze()
            }
        }
    }

    /** 規則指定的預設策略只用在那條規則，與登記的先後順序無關。 */
    @Test
    fun `a rule can name its own default strategy`() {
        val default = RandomAiStrategy(services)
        val ruleDefault = RandomAiStrategy(services)
        val registry = MahjongAiStrategyRegistryImpl(defaultKey = "test:default", services = services).apply {
            registerRuleDefault(RULE, "test:bound")
            register(MahjongAiStrategyDefinition("test:default") { default })
            register(MahjongAiStrategyDefinition("test:bound", setOf(RULE)) { ruleDefault })
            freeze()
        }

        assertEquals("test:bound", registry.defaultKeyFor(RULE))
        assertEquals("test:default", registry.defaultKeyFor(OTHER_RULE))
        assertSame(ruleDefault, registry.resolve(null, RULE))
        assertSame(ruleDefault, registry.resolve("test:missing", RULE))
        assertSame(default, registry.resolve("test:missing", OTHER_RULE))
        assertEquals(mapOf(RULE to listOf("test:bound")), registry.ruleDefaults)
        assertEquals(emptyList(), registry.unusableRuleDefaults())
        assertEquals(emptyList(), registry.conflictingRuleDefaults())
    }

    /**
     * 幾個擴充為同一條規則指定了不同的策略時都不採用，改用所有規則共用的預設策略，結果不受指定的先後影響。
     * 指定相同的策略不算衝突。
     */
    @Test
    fun `conflicting rule defaults fall back and are reported`() {
        val default = RandomAiStrategy(services)
        val registries = listOf(listOf("test:first", "test:second"), listOf("test:second", "test:first")).map { order ->
            MahjongAiStrategyRegistryImpl(defaultKey = "test:default", services = services).apply {
                register(MahjongAiStrategyDefinition("test:default") { default })
                register(MahjongAiStrategyDefinition("test:first") { RandomAiStrategy(services) })
                register(MahjongAiStrategyDefinition("test:second") { RandomAiStrategy(services) })
                order.forEach { registerRuleDefault(RULE, it) }
                registerRuleDefault(RULE, order.first())
                registerRuleDefault(OTHER_RULE, "test:first")
                registerRuleDefault(OTHER_RULE, "test:first")
                freeze()
            }
        }

        registries.forEach { registry ->
            assertEquals("test:default", registry.defaultKeyFor(RULE))
            assertSame(default, registry.resolve(null, RULE))
            assertEquals("test:first", registry.defaultKeyFor(OTHER_RULE))
            assertEquals(emptyList(), registry.unusableRuleDefaults())
        }
        assertEquals(listOf(ConflictingRuleDefault(RULE, listOf("test:first", "test:second"))), registries[0].conflictingRuleDefaults())
        assertEquals(listOf(ConflictingRuleDefault(RULE, listOf("test:second", "test:first"))), registries[1].conflictingRuleDefaults())
        assertEquals(mapOf(RULE to listOf("test:first", "test:second"), OTHER_RULE to listOf("test:first")), registries[0].ruleDefaults)
    }

    /** 指定的策略沒有登記或不適用規則時，仍可完成登記並使用所有規則共用的預設策略。 */
    @Test
    fun `an unusable rule default falls back and is reported`() {
        val default = RandomAiStrategy(services)
        val registry = MahjongAiStrategyRegistryImpl(defaultKey = "test:default", services = services).apply {
            register(MahjongAiStrategyDefinition("test:default") { default })
            register(MahjongAiStrategyDefinition("test:bound", setOf(RULE)) { RandomAiStrategy(services) })
            registerRuleDefault(RULE, "test:missing")
            registerRuleDefault(OTHER_RULE, "test:bound")
            freeze()
        }

        assertSame(default, registry.resolve(null, RULE))
        assertSame(default, registry.resolve(null, OTHER_RULE))
        assertEquals(
            expected = listOf(
                UnusableRuleDefault(RULE, "test:missing", AiStrategyAvailability.UNKNOWN),
                UnusableRuleDefault(OTHER_RULE, "test:bound", AiStrategyAvailability.NOT_FOR_RULE),
            ),
            actual = registry.unusableRuleDefaults(),
        )
    }

    /** 識別碼必須有 namespace，凍結後不能再指定。 */
    @Test
    fun `invalid rule defaults are refused`() {
        val registry = MahjongAiStrategyRegistryImpl(defaultKey = "test:default", services = services).apply {
            register(MahjongAiStrategyDefinition("test:default") { RandomAiStrategy(services) })
            registerRuleDefault(RULE, "test:first")
        }

        assertFailsWith<IllegalArgumentException> { registry.registerRuleDefault("plain", "test:first") }
        assertFailsWith<IllegalArgumentException> { registry.registerRuleDefault(OTHER_RULE, "plain") }
        registry.freeze()
        assertFailsWith<IllegalStateException> { registry.registerRuleDefault(OTHER_RULE, "test:first") }
        assertEquals(mapOf(RULE to listOf("test:first")), registry.ruleDefaults)
    }

    private companion object {
        /** 測試使用的規則。 */
        const val RULE = "test:rule"

        /** 策略不適用的另一條規則。 */
        const val OTHER_RULE = "test:other_rule"
    }
}
