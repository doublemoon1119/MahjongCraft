package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension

import com.doublemoon1119.mahjongcraft.ai.AiStrategyAvailability
import com.doublemoon1119.mahjongcraft.ai.ConflictingRuleDefault
import com.doublemoon1119.mahjongcraft.ai.UnusableRuleDefault
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.extension.ExtensionRegistrationCategory
import com.doublemoon1119.mahjongcraft.extension.ExtensionRegistrationSource
import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.extension.platform.CoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.extension.platform.aiRuleDefaultRegistrationId
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.MahjongModuleRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.extension.v0.MinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameConfigPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.MinecraftTileAssetRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.MinecraftPresentationRegistries
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0.SeatProviderRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0.TablePropKindRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.di.modServerModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.testLoaderModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.MahjongStoolSeatProvider
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** 驗證 loader 組裝的跨層順序、單次 discovery 與失敗後停止契約。 */
class MahjongCraftExtensionsTest {
    /** 每個測試結束後釋放正式 Koin graph。 */
    @AfterTest
    fun tearDown() = stopKoin()

    /** 同一批 discovery 只讀一次。三層依序回呼，無新增登記的來源只合併為一筆空分類。 */
    @Test
    fun `bootstrap materializes discovery once and merges no op sources across layers`() {
        val koin = startKoin {
            allowOverride(false)
            modules(modServerModule, testLoaderModule)
        }.koin
        val calls = mutableListOf<String>()
        val extension = RecordingExtension(calls)
        var iterations = 0
        val discovered = Iterable<MahjongExtension> {
            check(iterations++ == 0) { "Discovery must only be enumerated once" }
            listOf(extension).iterator()
        }

        val result = initialize(koin, discovered)

        assertEquals(1, iterations)
        assertEquals(listOf("core", "minecraft", "native_table", "native_seat"), calls)
        assertEquals(emptyList(), result.sources.single { it.extensionId == extension.id }.categories)
        assertEquals(1, result.sources.count { it.extensionId == extension.id })
        val registries = koin.get<NativeExtensionRegistries>()
        assertTrue(registries.tablePropKindRegistry.isFrozen)
        assertTrue(registries.seatProviderRegistry.isFrozen)
    }

    /** 不能使用的規則預設策略，警告寫出指定它的擴充、規則、策略與原因。 */
    @Test
    fun `an unusable rule default names the extension that chose it`() {
        val sources = listOf(
            ExtensionRegistrationSource(null, emptyList()),
            ExtensionRegistrationSource(
                extensionId = "example:rules",
                categories = listOf(ExtensionRegistrationCategory("mahjongcraft:ai_strategy", "AI Strategy", listOf(aiRuleDefaultRegistrationId("example:rule", "example:ai")))),
            ),
        )

        val missing = MahjongCraftExtensions.unusableRuleDefaultMessage(UnusableRuleDefault("example:rule", "example:ai", AiStrategyAvailability.UNKNOWN), sources)
        val elsewhere = MahjongCraftExtensions.unusableRuleDefaultMessage(UnusableRuleDefault("example:rule", "example:ai", AiStrategyAvailability.NOT_FOR_RULE), sources)

        assertTrue(listOf("example:rules", "example:rule", "example:ai", "not registered").all { it in missing }, missing)
        assertTrue("not for this rule" in elsewhere, elsewhere)
    }

    /** 規則被指定了不同的預設策略，警告寫出規則、每個策略與第一個指定它的擴充。 */
    @Test
    fun `conflicting rule defaults name every extension`() {
        val sources = listOf("first", "second").map { name ->
            ExtensionRegistrationSource(
                extensionId = "example:$name",
                categories = listOf(ruleDefaultCategory(strategyKey = "example:${name}_ai")),
            )
        }

        val message = MahjongCraftExtensions.conflictingRuleDefaultMessage(ConflictingRuleDefault("example:rule", listOf("example:first_ai", "example:second_ai")), sources)

        val expected = listOf(
            "example:rule",
            "example:first_ai (first named by extension example:first)",
            "example:second_ai (first named by extension example:second)",
            "MahjongCraft default",
        )
        assertTrue(actual = expected.all { it in message }, message = message)
    }

    /** 散放的牌河要放進桌子中央的配置，警告寫出規則、原因與開始拒絕的版本。 */
    @Test
    fun `a deprecated discard layout names the rule and the version that rejects it`() {
        val message = MahjongCraftExtensions.centreDiscardMessage("example:rule", "no room; lower the wall yaw")

        assertTrue(listOf("example:rule", "no room; lower the wall yaw", "0.5.0").all { it in message }, message)
    }

    /**
     * 建立記錄一個規則預設策略的登記類別。
     *
     * @param strategyKey 被指定的策略。
     * @return 「example:rule」指定 [strategyKey] 的 AI 策略類別。
     */
    private fun ruleDefaultCategory(strategyKey: String): ExtensionRegistrationCategory = ExtensionRegistrationCategory("mahjongcraft:ai_strategy", "AI Strategy", listOf(aiRuleDefaultRegistrationId("example:rule", strategyKey)))

    /** 原生整合回呼失敗會中止。先前層已凍結但原生整合層不凍結，不承諾回滾或重新初始化。 */
    @Test
    fun `later layer failure aborts bootstrap without rolling back earlier layers`() {
        val koin = startKoin {
            allowOverride(false)
            modules(modServerModule, testLoaderModule)
        }.koin
        val calls = mutableListOf<String>()
        val cause = IllegalStateException("Seat registration failed")
        val extension = RecordingExtension(calls, cause)

        val failure = assertFailsWith<NativeMahjongExtensionRegistrationException> {
            initialize(koin, listOf(extension))
        }

        assertSame(cause, failure.cause)
        assertTrue(failure.message.orEmpty().contains(extension.id))
        assertEquals(listOf("core", "minecraft", "native_table", "native_seat"), calls)
        val core = koin.get<CoreExtensionRegistries>()
        assertFailsWith<IllegalStateException> {
            core.aiStrategyRegistry.register(MahjongAiStrategyDefinition("example:late") { error("Factory must not run") })
        }
        assertTrue(koin.get<MinecraftPresentationRegistries>().ruleCatalogueRegistry.isFrozen)
        assertFalse(koin.get<NativeExtensionRegistries>().tablePropKindRegistry.isFrozen)
        assertFalse(koin.get<NativeExtensionRegistries>().seatProviderRegistry.isFrozen)
    }

    /** 擴充登記的可選規則無法在麻將桌上呈現時，Minecraft 呈現登記完成後中止啟動，原生整合層不再登記。 */
    @Test
    fun `selectable rule that cannot be presented aborts bootstrap`() {
        val koin = startKoin {
            allowOverride(false)
            modules(modServerModule, testLoaderModule)
        }.koin

        val failure = assertFailsWith<IllegalStateException> {
            initialize(koin, listOf(MismatchedRulePresentationExtension()))
        }

        assertTrue(failure.message.orEmpty().contains(MismatchedRulePresentationExtension.RULE_ID))
        assertFalse(koin.get<NativeExtensionRegistries>().seatProviderRegistry.isFrozen)
    }

    /**
     * 使用正式 graph 的共用相依執行 production 初始化路徑。
     *
     * @param koin 已組裝的伺服器依賴容器。
     * @param extensions 本次 discovery 的第三方擴充。
     * @return 三層合併的登記結果。
     */
    private fun initialize(koin: Koin, extensions: Iterable<MahjongExtension>): MahjongCraftExtensionRegistrationResult = MahjongCraftExtensions.initialize(
        coreRegistries = koin.get<CoreExtensionRegistries>(),
        presentationRegistries = koin.get<MinecraftPresentationRegistries>(),
        nativeRegistries = koin.get<NativeExtensionRegistries>(),
        mahjongStoolSeatProvider = koin.get<MahjongStoolSeatProvider>(),
        failurePolicy = koin.get<ExtensionFailurePolicy>(),
        extensions = extensions,
    )

    /**
     * 同時參與三層、但不新增項目的測試擴充。
     *
     * @property calls 依執行順序記錄回呼。
     * @property seatFailure 座位回呼應拋出的例外。為 null 時正常完成。
     */
    private class RecordingExtension(
        private val calls: MutableList<String>,
        private val seatFailure: Exception? = null,
    ) : MahjongExtension,
        MinecraftMahjongExtension,
        NativeMahjongExtension {
        override val id: String = "example:recording"

        override fun registerRuleModules(registry: MahjongModuleRegistrar) {
            calls += "core"
        }

        override fun registerNetworkDtos(registries: NetworkDtoRegistrars) = Unit

        override fun registerPersistenceDtos(registries: PersistenceRegistrars) = Unit

        override fun registerTileAssets(registry: MinecraftTileAssetRegistrar) {
            calls += "minecraft"
        }

        override fun registerTablePropKinds(registry: TablePropKindRegistrar) {
            calls += "native_table"
        }

        override fun registerSeatProviders(registry: SeatProviderRegistrar) {
            calls += "native_seat"
            seatFailure?.let { throw it }
        }
    }

    /** 登記一個可選設定呈現，但其預設設定建立的是另一個規則的測試擴充。 */
    private class MismatchedRulePresentationExtension :
        MahjongExtension,
        MinecraftMahjongExtension {
        override val id: String = RULE_ID

        override fun registerRuleModules(registry: MahjongModuleRegistrar) = Unit

        override fun registerNetworkDtos(registries: NetworkDtoRegistrars) = Unit

        override fun registerPersistenceDtos(registries: PersistenceRegistrars) = Unit

        override fun registerGameConfigPresentations(registry: GameConfigPresentationRegistrar) {
            registry.register(
                definition = GameConfigPresentationDefinition(
                    ruleModuleId = RULE_ID,
                    descriptionTranslationKey = "example.rule.description",
                    selectable = true,
                    defaultRuleConfig = ::TaiwanRuleConfig,
                    categories = emptyList(),
                    fields = emptyList(),
                ),
            )
        }

        companion object {
            /** 設定呈現宣稱的規則 ID。 */
            const val RULE_ID: String = "example:mismatched_rule"
        }
    }
}
