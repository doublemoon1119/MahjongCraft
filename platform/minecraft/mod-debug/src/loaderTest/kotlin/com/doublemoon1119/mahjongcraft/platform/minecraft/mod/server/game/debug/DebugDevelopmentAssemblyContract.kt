package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug

import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.extension.ExtensionRegistrationSource
import com.doublemoon1119.mahjongcraft.extension.MahjongExtensionBootstrap
import com.doublemoon1119.mahjongcraft.extension.platform.CoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundContinuationContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolution
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.action.GameActionVocabularyRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.debug.StressDebugKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.di.WorldScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.environment.MinecraftEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.MinecraftMahjongExtensionBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.MinecraftPresentationRegistries
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap.WorldRuntimeLifecycle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.assignOperatorLevel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TableEndListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinCelebrationRequestAdjusters
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.world.MahjongCraftDevelopmentEntrypoint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.BundledMahjongExtensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.BundledMinecraftMahjongExtensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.LinkageIsolatingExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTableTickRecorder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.result.DebugResultMarkers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress.StressTestController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugPreviewEntityLifecycle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEventRouter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.decision.DebugDecisionActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.HistoryGenerationRuntimeFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.RegisteredHistoryGenerationRuntimeFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.presentation.DebugWinRoundContinuationMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.presentation.DebugWinRoundContinuationState
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.presentation.DebugWinShowcaseOverride
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugScriptedAiStrategy
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.tree.CommandNode
import net.minecraft.SharedConstants
import net.minecraft.commands.CommandSource
import net.minecraft.commands.CommandSourceStack
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.server.Bootstrap
import net.minecraft.server.MinecraftServer
import net.minecraft.server.dedicated.DedicatedServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import org.koin.core.Koin
import org.koin.core.KoinApplication
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.instance.ResolutionContext
import org.koin.core.parameter.emptyParametersHolder
import org.koin.core.qualifier.TypeQualifier
import org.koin.core.scope.Scope
import org.koin.dsl.module
import sun.misc.Unsafe
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * 驗證 debug 服務接上本體的 Koin、擴充登記與開發用接口。各載入器的 debug 模組以自己的服務組合繼承並執行。
 *
 * 這份測試只由載入器的 debug 模組編譯：服務組合包含載入器的服務，不使用載入器的模組無法提供。
 */
abstract class DebugDevelopmentAssemblyContract {
    /**
     * 建立與客戶端開發執行相同、尚未啟動的服務組合。
     *
     * @return 包含本體與 debug 服務的 Koin 應用程式。
     */
    protected abstract fun debugServices(): KoinApplication

    /**
     * 讀取 debug 模組打包的模組資訊中，宣告給本體的開發工具類別。
     *
     * @return 依宣告順序的類別名稱。
     */
    protected abstract fun declaredDevelopmentEntrypoints(): List<String>

    /**
     * 打包的模組資訊宣告了 debug 的開發工具，而且本體能建立它。
     *
     * 本體只透過這份宣告找到開發工具；漏宣告時開存檔不會附加 debug 服務，也不會登記 debug 的 tick 工作。
     */
    @Test
    fun `packaged metadata declares the debug development entrypoint`() {
        val declared = declaredDevelopmentEntrypoints()

        assertEquals(listOf(DebugDevelopmentEntrypoint::class.java.name), declared)
        assertIs<MahjongCraftDevelopmentEntrypoint>(Class.forName(declared.single()).getDeclaredConstructor().newInstance())
    }

    /** 每個測試結束後清除全域 Koin 容器。 */
    @AfterTest
    fun tearDown() {
        stopKoin()
    }

    /** 每個測試前安裝不送出封包的收送方式：開存檔時登記封包處理會宣告頻道。 */
    @BeforeTest
    fun installTransport() {
        ModPackets.install(SilentPacketTransport)
    }

    /** debug 擴充以獨立來源登記 debug 情境使用的腳本 AI 與文字卡用語。 */
    @Test
    fun `debug extension registers scripted ai and text card vocabulary`() {
        val koin = startKoin(debugServices()).koin

        val sources = registerExtensions(koin, DebugMahjongExtension())

        assertTrue(DebugScriptedAiStrategy.TSUMOGIRI_KEY in koin.get<MahjongAiStrategyRegistry>().getAllStrategyKeys())
        assertNotNull(koin.get<GameActionVocabularyRegistry>().find(null, DebugDecisionActionIds.TEXT_CARD))
        val debugSource = sources.single { it.extensionId == "mahjongcraft:debug" }
        assertTrue(debugSource.categories.any { it.id == "mahjongcraft:ai_strategy" && DebugScriptedAiStrategy.TSUMOGIRI_KEY in it.registrationIds })
        assertTrue(sources.first().categories.none { category -> DebugScriptedAiStrategy.TSUMOGIRI_KEY in category.registrationIds })
    }

    /**
     * 每次開啟存檔，胡牌後續判定使用這次存檔的 debug 狀態：設定這次存檔的牌桌模式後判定改為繼續；下一次開啟撤除它之後，舊判定仍只讀
     * 舊狀態，新存檔同一張牌桌維持預設；根層的登記表不受影響。
     */
    @Test
    fun `each world resolves win round continuation with its own debug state`() {
        val koin = startDevelopment(isDevelopment = false)
        registerExtensions(koin, DebugMahjongExtension())
        val lifecycle = WorldRuntimeLifecycle(koin = koin, developmentTools = listOf(DebugDevelopmentEntrypoint()))
        val table = FakeRiichiTableStateFactory.create(players = List(4) { FakeMahjongPlayerFactory.create() }, config = RiichiRuleConfig())
        val context = WinRoundContinuationContext(
            previousTableState = table,
            settledTableState = table,
            winnerPlayerIds = setOf(table.players.first().id),
            ronDiscarderId = null,
            winningTileId = Uuid.random(),
        )
        val ruleModule = koin.get<MahjongModuleRegistry>().getModule(table.config)

        val firstScope = worldScope(koin, open(koin, lifecycle))
        val firstResolution = firstScope.get<WinRoundContinuationResolution>()
        firstScope.get<DebugWinRoundContinuationState>().setMode(table.id, DebugWinRoundContinuationMode.FULL)
        assertIs<WinRoundDirective.ContinueRound>(firstResolution.resolve(context, ruleModule).directive)
        val secondScope = worldScope(koin, open(koin, lifecycle))

        assertEquals(WinRoundDirective.EndRound, secondScope.get<WinRoundContinuationResolution>().resolve(context, ruleModule).directive)
        assertIs<WinRoundDirective.ContinueRound>(firstResolution.resolve(context, ruleModule).directive)
        assertEquals(WinRoundDirective.EndRound, koin.get<WinRoundContinuationResolverRegistry>().resolve(context, ruleModule).directive)
    }

    /** debug 指令都掛在 `/mahjongcraft debug` 底下，各子指令保留原有的參數；指令樹是根層的定義，不需要開啟的存檔。 */
    @Test
    fun `debug command tree mounts every family under the debug root`() {
        val koin = startKoin(debugServices()).koin
        assertSame(koin.get<RegisteredHistoryGenerationRuntimeFactory>(), koin.get<HistoryGenerationRuntimeFactory>())
        val debugRoot = koin.get<DebugCommand>().build().build()
        assertEquals("mahjongcraft", debugRoot.name)
        assertEquals(setOf("debug"), debugRoot.children.map { it.name }.toSet())
        val debugNode = debugRoot.children.single()
        assertEquals(
            expected = setOf(
                "seated_participant",
                "scenario",
                "history",
                "stress",
                "win",
                "showcase",
                "dice",
                "deal",
                "draw",
                "discard",
                "exhaustive_draw_settlement",
                "hovered_text",
                "win_settlement",
                "match_settlement",
                "match_progression",
                "decision_hud",
                "meld",
                "continuing_win",
                "win_showcase_override",
                "rule_decision",
                "round",
                "room",
            ),
            actual = debugNode.children.map { it.name }.toSet(),
            message = "every family subcommand is mounted under the debug root, and nothing else is",
        )

        /** @return 子節點名稱。 */
        fun CommandNode<CommandSourceStack>.childNames(): Set<String> = children.map { it.name }.toSet()

        assertEquals(setOf("list", "load", "stress"), debugNode.getChild("scenario").childNames())
        assertEquals(setOf("end"), debugNode.getChild("round").childNames())
        assertEquals(setOf("options"), debugNode.getChild("round").getChild("end").childNames())
        assertEquals(setOf("start", "watch"), debugNode.getChild("room").childNames())
        assertEquals(setOf("melds", "tsumo", "ron", "multi_ron", "phase"), debugNode.getChild("showcase").childNames())
        val exhaustiveDrawSettlementNode = debugNode.getChild("exhaustive_draw_settlement")
        assertEquals(setOf("riichi", "sichuan", "abortive"), exhaustiveDrawSettlementNode.childNames())
        assertEquals(setOf("kyuushu", "options"), exhaustiveDrawSettlementNode.getChild("riichi").childNames())
        val winSettlementNode = debugNode.getChild("win_settlement")
        assertEquals(setOf("riichi", "taiwan", "sichuan"), winSettlementNode.childNames())
        assertEquals(setOf("tsumo", "ron", "yakuman", "pao", "nagashi"), winSettlementNode.getChild("riichi").childNames())
        assertEquals(setOf("tsumo", "ron", "eight_flowers", "seven_flowers"), winSettlementNode.getChild("taiwan").childNames())
        assertEquals(setOf("tsumo", "ron", "continuing", "round_end"), winSettlementNode.getChild("sichuan").childNames())
        assertEquals(
            expected = setOf("winner_count"),
            actual = winSettlementNode.getChild("riichi").getChild("ron").childNames(),
            message = "ron keeps its optional winner count argument",
        )
        assertEquals(setOf("clear", "cue"), debugNode.getChild("win_showcase_override").childNames())
        val decisionHudNode = debugNode.getChild("decision_hud")
        assertEquals(setOf("clear", "riichi", "riichi_three_player", "taiwan"), decisionHudNode.childNames())
        assertTrue(
            actual = decisionHudNode.getChild("riichi").childNames().containsAll(listOf("timer", "chi", "pon", "kan", "ron", "text_card", "mixed", "transparent_calls")),
            message = "decision_hud riichi keeps its preview literals",
        )
        assertEquals(setOf("pull_north"), decisionHudNode.getChild("riichi_three_player").childNames())
        assertEquals(
            expected = setOf(
                "discard_analysis",
                "discard_passed_win",
                "discard_tsumo_only",
                "discard_below_minimum",
                "discard_unavailable",
                "discard_mixed",
            ),
            actual = decisionHudNode.getChild("taiwan").childNames(),
        )
        assertEquals(setOf("start", "submit", "timeout", "cancel"), debugNode.getChild("rule_decision").childNames())
    }

    /** 每次開啟存檔時，進入點把這次存檔建立的 debug 服務組附加到該次的執行環境，不同存檔各自一組。 */
    @Test
    fun `development entrypoint attaches debug services to each world`() {
        val koin = startDevelopment(isDevelopment = false)
        registerExtensions(koin, DebugMahjongExtension())
        val lifecycle = WorldRuntimeLifecycle(koin = koin, developmentTools = listOf(DebugDevelopmentEntrypoint()))

        val first = open(koin, lifecycle)
        val second = open(koin, lifecycle)

        val firstServices = assertNotNull(first.attachment(DebugWorldServices.KEY))
        val secondServices = assertNotNull(second.attachment(DebugWorldServices.KEY))
        assertNotSame(firstServices, secondServices)
        assertNotSame(firstServices.stressController, secondServices.stressController)
    }

    /**
     * 正式的 debug 指令經由所屬存檔執行：存檔就緒時用到它（回覆還沒有壓力測試報告），開始停止後回覆存檔不可用並回傳失敗碼，不再用到存檔。
     */
    @Test
    fun `debug commands are refused once the world starts stopping`() {
        val koin = startDevelopment(isDevelopment = false)
        registerExtensions(koin, DebugMahjongExtension())
        val runtime = open(koin, WorldRuntimeLifecycle(koin = koin, developmentTools = listOf(DebugDevelopmentEntrypoint())))
        advance(runtime, WorldAdmission.READY)
        val dispatcher = CommandDispatcher<CommandSourceStack>().apply { register(koin.get<DebugCommand>().build()) }

        val ready = mutableListOf<Component>()
        assertEquals(0, dispatcher.execute(STRESS_STATUS, commandSource(runtime.server, ready)), "the idle stress status did not return its failure code")
        assertEquals(listOf(StressDebugKeys.NO_REPORT), ready.flatMap(::translationKeys), "the ready world did not answer with its idle stress status")

        advance(runtime, WorldAdmission.STOPPING)
        val stopping = mutableListOf<Component>()
        assertEquals(0, dispatcher.execute(STRESS_STATUS, commandSource(runtime.server, stopping)))
        assertEquals(listOf(MinecraftMessageKeys.WORLD_NOT_READY), stopping.flatMap(::translationKeys))
    }

    /**
     * 推進執行環境的准入階段。推進方法只在主模組內可見，以反射呼叫。
     *
     * @param runtime 執行環境。
     * @param next 要推進到的階段。
     */
    private fun advance(runtime: WorldRuntime, next: WorldAdmission) {
        WorldRuntime::class.java.declaredMethods.single { it.name.startsWith("advanceAdmission") }.apply { isAccessible = true }.invoke(runtime, next)
    }

    /**
     * 建立一個具管理員權限、會記錄訊息的控制台指令來源。
     *
     * 只設定指令與回覆會讀的欄位（訊息接收者、伺服器、權限等級）。不經建構子：建構子需要世界物件，Forge 的測試環境無法載入世界類別。
     *
     * @param server 指令來源的伺服器。
     * @param messages 收到的訊息。
     * @return 指令來源。
     */
    @Suppress("DEPRECATION") // 測試以 JDK 內部工具寫入略過建構子的物件，沒有其他方式。
    private fun commandSource(server: MinecraftServer, messages: MutableList<Component>): CommandSourceStack {
        val recipient = object : CommandSource {
            override fun sendSystemMessage(component: Component) {
                messages += component
            }

            override fun acceptsSuccess(): Boolean = true

            override fun acceptsFailure(): Boolean = true

            override fun shouldInformAdmins(): Boolean = false
        }
        val unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as Unsafe
        val source = allocate(CommandSourceStack::class.java)
        fun field(name: String) = unsafe.objectFieldOffset(CommandSourceStack::class.java.getDeclaredField(name))
        unsafe.putObject(source, field("source"), recipient)
        unsafe.putObject(source, field("server"), server)
        source.assignOperatorLevel(ADMIN_PERMISSION_LEVEL)
        return source
    }

    /**
     * 取出訊息中出現的翻譯鍵，包含外層元件裡的。
     *
     * @param component 訊息。
     * @return 依出現順序的翻譯鍵。
     */
    private fun translationKeys(component: Component): List<String> = listOfNotNull((component.contents as? TranslatableContents)?.key) + component.siblings.flatMap(::translationKeys)

    /**
     * 根層的 debug 組合不開存檔就能建立指令樹與事件路由，存檔的 debug 服務在根層無法解析；開啟存檔後，scope 內的每一個定義
     * （含 debug 的定義）都能建立。
     */
    @Test
    fun `the debug graph builds every world definition through the real opening`() {
        val koin = startDevelopment(isDevelopment = false)
        registerExtensions(koin, DebugMahjongExtension())

        koin.get<DebugCommand>()
        koin.get<WorldEventRouter>()
        assertNull(koin.getOrNull<DebugWorldServices>())
        assertNull(koin.getOrNull<WorldEntryServices>())
        val runtime = open(koin, WorldRuntimeLifecycle(koin = koin, developmentTools = listOf(DebugDevelopmentEntrypoint())))

        assertEquals(emptyMap(), scopeDefinitionFailures(koin, worldScope(koin, runtime)))
    }

    /**
     * 開發環境開啟存檔時，進入點在這一次的存檔登記 debug 的 tick 工作，排在本體的登記之後：tick 結束時先清理到期的預覽，再更新壓力測試，
     * 再記錄自動測試觀察的牌桌，最後處理結果標記（排在正式的結果交付之後）。
     *
     * 這些工作執行時都要用到真實的世界，測試無法觀察它們的效果，所以以監聽器所屬的類別辨認是哪一項工作。
     */
    @Test
    fun `development entrypoint registers debug tick work on each world in order`() {
        val koin = startDevelopment(isDevelopment = true)
        registerExtensions(koin, DebugMahjongExtension())
        val lifecycle = WorldRuntimeLifecycle(koin = koin, developmentTools = listOf(DebugDevelopmentEntrypoint()))

        listOf(open(koin, lifecycle), open(koin, lifecycle)).forEach { runtime ->
            assertEquals(
                expected = listOf(
                    DebugPreviewEntityLifecycle::class.java.simpleName,
                    StressTestController::class.java.simpleName,
                    DebugTableTickRecorder::class.java.simpleName,
                    DebugResultMarkers::class.java.simpleName,
                ),
                actual = tickEndOwners(runtime).takeLast(4),
            )
        }
    }

    /**
     * 列出執行環境 tick 結束監聽器所屬的類別，依登記順序。
     *
     * @param runtime 執行環境。
     * @return 類別的簡單名稱。
     */
    private fun tickEndOwners(runtime: WorldRuntime): List<String> {
        val listeners = WorldServerEvents::class.java.getDeclaredField("listeners").apply { isAccessible = true }.get(runtime.events)
        val entries = listeners.javaClass.getDeclaredField("tickEnd").apply { isAccessible = true }.get(listeners) as List<*>
        return entries.map { entry ->
            // 一般事件的監聽器包在帶種類的項目裡。
            val listener = checkNotNull(entry).javaClass.getDeclaredField("listener").apply { isAccessible = true }.get(entry)
            checkNotNull(listener).javaClass.name.substringAfterLast('.').substringBefore('$')
        }
    }

    /** 進入點在這次存檔接上和牌展示調整與牌桌結束通知：沒有覆寫時請求不變，牌桌結束後清掉這桌的 debug 設定。 */
    @Test
    fun `development entrypoint connects showcase override and table end cleanup`() {
        val koin = startDevelopment(isDevelopment = false)
        registerExtensions(koin, DebugMahjongExtension())
        val scope = worldScope(koin, open(koin, WorldRuntimeLifecycle(koin = koin, developmentTools = listOf(DebugDevelopmentEntrypoint()))))
        val tableId = Uuid.random()
        val showcaseOverride = scope.get<DebugWinShowcaseOverride>()
        val continuationState = scope.get<DebugWinRoundContinuationState>()
        val request = WinCelebrationRequest(winningTileId = Uuid.random(), isTsumo = true, winners = emptyList(), revealsWinnerHands = false)

        assertSame(request, scope.get<WinCelebrationRequestAdjusters>().adjust(tableId, request))
        continuationState.setMode(tableId, DebugWinRoundContinuationMode.FULL)
        scope.get<TableEndListeners>().notifyTableEnded(tableId)

        assertEquals(DebugWinRoundContinuationMode.OFF, continuationState.modeFor(tableId))
        assertTrue(tableId !in showcaseOverride.armedTableIds())
    }

    /**
     * 以 debug 服務啟動 Koin，並以指定的開發環境判斷取代載入器的判斷：測試沒有載入器的啟動器。
     *
     * @param isDevelopment 是否視為開發環境。
     * @return 已啟動的 Koin。
     */
    private fun startDevelopment(isDevelopment: Boolean): Koin {
        val koin = startKoin(debugServices()).koin
        val environment = object : MinecraftEnvironment {
            override val isDevelopment: Boolean = isDevelopment
        }
        koin.loadModules(listOf(module { single<MinecraftEnvironment> { environment } }), allowOverride = true)
        return koin
    }

    /**
     * 以實際的開存檔流程開啟一個新伺服器的存檔。上一次開啟的存檔被當成殘留撤除並清理。
     *
     * @param koin 容器。
     * @param lifecycle 開存檔流程。
     * @return 這次發布的執行環境。
     */
    private fun open(koin: Koin, lifecycle: WorldRuntimeLifecycle): WorldRuntime {
        val server = allocate(DedicatedServer::class.java)
        lifecycle.open(server)
        return assertNotNull(koin.get<WorldRuntimeHolder>().findOwnedBy(server))
    }

    /**
     * 取得開存檔流程為這次開啟建立的 scope。
     *
     * @param koin 容器。
     * @param runtime 這次開啟的執行環境。
     * @return 它的 scope。
     */
    private fun worldScope(koin: Koin, runtime: WorldRuntime): Scope = checkNotNull(koin.getScopeOrNull(checkNotNull(runtime.resources.scopeId)))

    /**
     * 逐一建立 scope 內的每一個定義，包含以介面別名登記的每一個項目；同一個定義在這個 scope 內只建立一個物件。
     *
     * 直接走 Koin 的定義表建立，不經以型別查找的入口：要逐一列出的型別只在執行時才知道。
     *
     * @param koin 容器。
     * @param scope 這次開啟的 scope。
     * @return 建立失敗或同一個定義得到不同物件的項目與原因。全部成功時為空。
     */
    @OptIn(KoinInternalApi::class)
    private fun scopeDefinitionFailures(koin: Koin, scope: Scope): Map<String, String> {
        val created = mutableMapOf<Any, Any?>()
        return koin.instanceRegistry.instances
            .filterValues { it.beanDefinition.scopeQualifier == TypeQualifier(WorldScope::class) }
            .mapNotNull { (key, factory) ->
                runCatching {
                    val definition = factory.beanDefinition
                    val instance = factory.get(ResolutionContext(koin.logger, scope, definition.primaryType, definition.qualifier, emptyParametersHolder()))
                    val earlier = created.getOrPut(definition) { instance }
                    check(earlier === instance) { "the definition built two objects in one scope" }
                }.exceptionOrNull()?.let { key to it.toString() }
            }
            .toMap()
    }

    /**
     * 以本體相同的順序登記內建、隨附與指定的擴充，並凍結核心與 Minecraft 呈現的登記表。
     *
     * @param koin 已載入 debug 服務的 Koin。
     * @param extension 額外登記的擴充。
     * @return 核心層依來源整理的登記。
     */
    private fun registerExtensions(koin: Koin, extension: DebugMahjongExtension): List<ExtensionRegistrationSource> {
        val core = koin.get<CoreExtensionRegistries>()
        val sources = MahjongExtensionBootstrap.registerAndFreeze(
            extensions = BundledMahjongExtensions.all + extension,
            registries = core,
            failurePolicy = LinkageIsolatingExtensionFailurePolicy(),
        )
        MinecraftMahjongExtensionBootstrap.registerAndFreeze(
            extensions = BundledMinecraftMahjongExtensions.all + extension,
            registries = koin.get<MinecraftPresentationRegistries>(),
            failurePolicy = LinkageIsolatingExtensionFailurePolicy(),
        )
        return sources
    }

    /** 建立指令與伺服器物件之前先初始化。 */
    @BeforeTest
    fun bootstrapBeforeTest() = bootstrapMinecraft()

    /**
     * 讓伺服器類別可以初始化。預設執行原版的初始化。
     *
     * - Forge 的原版初始化需要載入器的事件系統，測試中無法執行；不初始化也能配置這些測試用到的伺服器物件，所以 Forge 覆寫成不做事。
     * - NeoForge 的初始化會讀取載入器的模組清單，所以 NeoForge 先放一份空的清單再初始化。
     */
    protected open fun bootstrapMinecraft() {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
    }

    /**
     * 配置一個不執行建構子的物件。這些測試只轉交它、不使用它。
     *
     * @param T 物件型別。
     * @param type 物件類別。
     * @return 空的物件。
     */
    private fun <T> allocate(type: Class<T>): T {
        bootstrapMinecraft()
        val unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as Unsafe
        return type.cast(unsafe.allocateInstance(type))
    }

    /**
     * 讀取 Forge 系列 `mods.toml` 中 debug 模組的屬性所宣告的開發工具。
     *
     * @param resource 模組資訊檔在 classpath 上的路徑。
     * @return debug 屬性段中宣告的類別名稱；屬性段存在但沒有宣告時為空清單。
     * @throws NoSuchElementException 找不到含 debug 屬性段的資源時。
     * @throws IllegalArgumentException 含 debug 屬性段的資源超過一份時。
     */
    protected fun tomlDevelopmentEntrypoints(resource: String): List<String> {
        val text = javaClass.classLoader.getResources(resource).toList()
            .map { url -> url.readText() }
            .single { "[modproperties.$DEBUG_MOD_ID]" in it }
        val properties = text.substringAfter("[modproperties.$DEBUG_MOD_ID]").substringBefore("\n[")
        return Regex("""^"${Regex.escape(DEVELOPMENT_ENTRYPOINT)}"\s*=\s*"([^"]+)"""", RegexOption.MULTILINE).findAll(properties).map { it.groupValues[1] }.toList()
    }

    /** 宣告頻道與登記接收器都不做事的收送方式；這些測試不送出封包。 */
    private object SilentPacketTransport : PacketTransport {
        override fun declareChannel(channelId: Identifier, direction: ChannelDirection) = Unit

        override fun prepare(channelId: Identifier, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, buf)

        override fun isAvailable(player: ServerPlayer, channelId: Identifier): Boolean = true

        override fun dispatch(player: ServerPlayer, packet: PreparedPacket) = record(player, packet.channelId, packet.native as FriendlyByteBuf)

        /**
         * 這個測試替身不支援送出伺服器封包，呼叫時立即丟錯。
         *
         * @param player 收件玩家。
         * @param channelId 頻道識別碼。
         * @param buf 封包內容。
         */
        private fun record(player: ServerPlayer, channelId: Identifier, buf: FriendlyByteBuf): Nothing = error("Not used in these tests")

        override fun registerServerReceiver(channelId: Identifier, receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit) = Unit
    }

    /** debug 模組的識別碼與開發工具的宣告名稱。 */
    protected companion object {
        /** debug 模組打包後的模組識別碼。 */
        const val DEBUG_MOD_ID: String = "mahjongcraft_debug"

        /** 本體尋找開發工具時讀取的宣告名稱。 */
        const val DEVELOPMENT_ENTRYPOINT: String = "mahjongcraft:development"

        /** 經由存檔執行、控制台也能用的 debug 指令。 */
        const val STRESS_STATUS: String = "mahjongcraft debug stress status"

        /** 管理員權限等級。 */
        const val ADMIN_PERMISSION_LEVEL: Int = 4
    }
}
