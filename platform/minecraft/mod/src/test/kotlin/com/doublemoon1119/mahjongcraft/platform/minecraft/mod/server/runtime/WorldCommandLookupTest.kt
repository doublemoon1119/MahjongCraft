package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.RegisteredAiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.ai.AiStrategyDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config.ServerConfigCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action.InGameCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.RoomCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.RoomConfigCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.admin.TableAdminCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.operatorPermissions
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import net.minecraft.commands.CommandSource
import net.minecraft.commands.CommandSourceStack
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.phys.Vec2
import net.minecraft.world.phys.Vec3
import java.util.concurrent.CompletableFuture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證程序常駐的指令樹在每次建立的分派器上都可執行，沒有開啟中的存檔時回覆不可用。 */
class WorldCommandLookupTest {
    /** 沒有開啟中的存檔時，執行回覆不可用並回傳失敗碼，補全回傳空清單。 */
    @Test
    fun `commands report the world as not ready when none is open`() {
        val lookup = WorldCommandLookup(WorldRuntimeHolder())
        val messages = mutableListOf<Component>()
        val source = source(WorldRuntimeTestSupport.server(), messages)

        val result = lookup.execute(source) { error("No world should be used") }
        val suggestions = lookup.suggest(source, SuggestionsBuilder("", 0)) { error("No world should be used") }.join()

        assertEquals(0, result)
        assertEquals(listOf(MinecraftMessageKeys.WORLD_NOT_READY), messages.flatMap(::translationKeys))
        assertTrue(suggestions.isEmpty)
    }

    /** 指令樹在每次觸發登記時都建立在新的分派器上（例如 `/reload`），兩個分派器都能執行。 */
    @Test
    fun `the command tree is rebuilt for every dispatcher`() {
        val events = RecordingServerEvents()
        val lookup = WorldCommandLookup(WorldRuntimeHolder())
        ServerConfigCommand.register(events, lookup.select { it.services.configCommand })
        HistoryCommand.register(events, lookup.select { it.services.historyCommand })
        val first = CommandDispatcher<CommandSourceStack>()
        val second = CommandDispatcher<CommandSourceStack>()

        events.commands.forEach { it(first) }
        events.commands.forEach { it(second) }

        listOf(first, second).forEach { dispatcher ->
            val messages = mutableListOf<Component>()
            val source = source(WorldRuntimeTestSupport.server(), messages)
            assertEquals(0, dispatcher.execute("mahjongcraft config show", source))
            assertEquals(0, dispatcher.execute("mahjongcraft history status", source))
            assertEquals(
                expected = listOf(MinecraftMessageKeys.WORLD_NOT_READY, MinecraftMessageKeys.WORLD_NOT_READY),
                actual = messages.flatMap(::translationKeys),
            )
        }
    }

    /** 正式的六棵指令樹共用 `/mahjongcraft` 根節點，只有設定、牌譜、房間、牌桌管理與對局五個子指令，沒有 debug 子指令。 */
    @Test
    fun `production command trees mount only their own subcommands`() {
        val events = RecordingServerEvents()
        val lookup = WorldCommandLookup(WorldRuntimeHolder())
        ServerConfigCommand.register(events, lookup.select { it.services.configCommand })
        HistoryCommand.register(events, lookup.select { it.services.historyCommand })
        RoomCommand.register(events, lookup.select { it.services.roomCommand })
        RoomConfigCommand.register(events, lookup.select { it.services.roomConfigCommand })
        InGameCommand.register(events, lookup.select { it.services.inGameCommand })
        TableAdminCommand.register(events, lookup.select { it.services.tableAdminCommand })
        val dispatcher = CommandDispatcher<CommandSourceStack>()

        events.commands.forEach { it(dispatcher) }

        assertEquals(listOf("mahjongcraft"), dispatcher.root.children.map { it.name })
        assertEquals(setOf("config", "history", "room", "game", "table"), dispatcher.root.getChild("mahjongcraft").children.map { it.name }.toSet())
        assertEquals(
            expected = setOf("join", "leave", "ready", "start", "ai", "kick", "invite", "accept", "allow", "config"),
            actual = dispatcher.root.getChild("mahjongcraft").getChild("room").children.map { it.name }.toSet(),
        )
    }

    /** 牌桌管理指令只有管理員等級的來源能用。 */
    @Test
    fun `table administration needs the operator permission level`() {
        val events = RecordingServerEvents()
        TableAdminCommand.register(events, WorldCommandLookup(WorldRuntimeHolder()).select { it.services.tableAdminCommand })
        val dispatcher = CommandDispatcher<CommandSourceStack>()
        events.commands.forEach { it(dispatcher) }
        val admin = source(WorldRuntimeTestSupport.server(), mutableListOf())
        val table = dispatcher.root.getChild("mahjongcraft").getChild("table")

        assertTrue(table.canUse(admin.withPermission(operatorPermissions(2))))
        assertFalse(table.canUse(admin.withPermission(operatorPermissions(1))))
    }

    /**
     * 同一個分派器先後用到兩次開啟的存檔：執行與補全每次都查找目前的存檔，不沿用建樹時或上一次的結果。
     *
     * - 兩次開啟的存檔登記不同的 AI 策略，補全結果可以分辨用的是哪一個。
     * - 執行只能分辨有沒有存檔：控制台不是玩家，有存檔時加入 AI 回傳 0 且不回覆，沒有存檔時回覆不可用。
     * - 撤除第一個存檔後，補全為空、執行回覆不可用，所以兩者都沒有沿用第一個存檔。
     * - 第二個存檔開啟後，原本的與重建的分派器都以它的策略補全，執行也不再回覆不可用。
     */
    @Test
    fun `commands follow the world that is open when they run`() {
        val events = RecordingServerEvents()
        val holder = WorldRuntimeHolder()
        val lookup = WorldCommandLookup(holder)
        RoomCommand.register(events, lookup.select { it.services.roomCommand })
        val dispatcher = CommandDispatcher<CommandSourceStack>()
        events.commands.forEach { it(dispatcher) }
        val server = WorldRuntimeTestSupport.server()
        val first = runtimeWithStrategies(server, FIRST_STRATEGY)
        val second = runtimeWithStrategies(server, SECOND_STRATEGY)

        holder.publish(first)
        val messages = mutableListOf<Component>()
        assertEquals(listOf(StringArgumentType.escapeIfRequired(FIRST_STRATEGY)), suggestions(dispatcher, source(server, messages), "mahjongcraft room ai add "))
        assertEquals(0, dispatcher.execute("mahjongcraft room ai add", source(server, messages)))
        assertTrue(messages.isEmpty())
        holder.clear(first)

        assertTrue(suggestions(dispatcher, source(server, messages), "mahjongcraft room ai add ").isEmpty())
        assertEquals(0, dispatcher.execute("mahjongcraft room ai add", source(server, messages)))
        assertEquals(listOf(MinecraftMessageKeys.WORLD_NOT_READY), messages.flatMap(::translationKeys))

        holder.publish(second)
        val rebuilt = CommandDispatcher<CommandSourceStack>()
        events.commands.forEach { it(rebuilt) }
        listOf(dispatcher, rebuilt).forEach { current ->
            val currentMessages = mutableListOf<Component>()
            assertEquals(listOf(StringArgumentType.escapeIfRequired(SECOND_STRATEGY)), suggestions(current, source(server, currentMessages), "mahjongcraft room ai add "))
            assertEquals(0, current.execute("mahjongcraft room ai add", source(server, currentMessages)))
            assertTrue(currentMessages.isEmpty())
        }
    }

    /**
     * 存檔開始停止後，同一棵指令樹的執行回覆不可用並回傳失敗碼、補全為空；停止前同一個指令與補全都用到這個存檔。
     */
    @Test
    fun `commands are refused once the world starts stopping`() {
        val events = RecordingServerEvents()
        val holder = WorldRuntimeHolder()
        RoomCommand.register(events, WorldCommandLookup(holder).select { it.services.roomCommand })
        val dispatcher = CommandDispatcher<CommandSourceStack>()
        events.commands.forEach { it(dispatcher) }
        val server = WorldRuntimeTestSupport.server()
        val runtime = runtimeWithStrategies(server, FIRST_STRATEGY)
        holder.publish(runtime)

        val ready = mutableListOf<Component>()
        assertEquals(listOf(StringArgumentType.escapeIfRequired(FIRST_STRATEGY)), suggestions(dispatcher, source(server, ready), "mahjongcraft room ai add "))
        assertEquals(0, dispatcher.execute("mahjongcraft room ai add", source(server, ready)))
        assertTrue(ready.isEmpty(), "the command did not reach the ready world")

        runtime.advanceAdmission(WorldAdmission.STOPPING)
        val stopping = mutableListOf<Component>()
        assertTrue(suggestions(dispatcher, source(server, stopping), "mahjongcraft room ai add ").isEmpty())
        assertEquals(0, dispatcher.execute("mahjongcraft room ai add", source(server, stopping)))
        assertEquals(listOf(MinecraftMessageKeys.WORLD_NOT_READY), stopping.flatMap(::translationKeys))
    }

    /**
     * 非同步補全在完成時重驗開始時的存檔：開始停止或被另一個存檔取代之後才完成的候選改為空的；沒有改變時照常交付。
     */
    @Test
    fun `asynchronous suggestions completing after the world changed are empty`() {
        val scenarios = linkedMapOf<String, (WorldRuntimeHolder, WorldRuntime) -> Unit>(
            "unchanged" to { _, _ -> },
            "stopping" to { _, runtime -> runtime.advanceAdmission(WorldAdmission.STOPPING) },
            "replaced" to { holder, runtime ->
                holder.clear(runtime)
                holder.publish(WorldRuntimeTestSupport.runtime(runtime.server))
            },
        )
        scenarios.forEach { (name, change) ->
            val holder = WorldRuntimeHolder()
            val lookup = WorldCommandLookup(holder)
            val server = WorldRuntimeTestSupport.server()
            val runtime = WorldRuntimeTestSupport.runtime(server)
            holder.publish(runtime)
            val pending = CompletableFuture<Suggestions>()

            val result = lookup.suggest(source(server, mutableListOf()), SuggestionsBuilder("", 0)) { pending }
            change(holder, runtime)
            pending.complete(SuggestionsBuilder("", 0).suggest("late").build())

            val expected = if (name == "unchanged") listOf("late") else emptyList()
            assertEquals(expected, result.get().list.map { it.text }, name)
        }
    }

    /**
     * 建立一個執行環境，它的房間指令只登記指定的 AI 策略。
     *
     * @param server 執行環境的伺服器。
     * @param strategyKey AI 策略的 key。
     * @return 執行環境。
     */
    private fun runtimeWithStrategies(server: MinecraftServer, strategyKey: String): WorldRuntime {
        val strategies = MahjongAiStrategyRegistryImpl(
            defaultKey = strategyKey,
            services = WorldRuntimeTestSupport.allocate(RegisteredAiStrategyServices::class.java),
        ).apply { register(MahjongAiStrategyDefinition(strategyKey) { error("Strategies are not created in this test") }) }
        val roomCommand = WorldRuntimeTestSupport.allocate(RoomCommand::class.java)
        WorldRuntimeTestSupport.put(roomCommand, RoomCommand::class.java, "aiStrategyRegistry", strategies)
        WorldRuntimeTestSupport.put(roomCommand, RoomCommand::class.java, "aiStrategyDisplayNames", AiStrategyDisplayNameRegistryImpl())
        val runtime = WorldRuntimeTestSupport.runtime(server)
        WorldRuntimeTestSupport.put(runtime.services, WorldEntryServices::class.java, "roomCommand", roomCommand)
        return runtime
    }

    /**
     * 取得輸入到一半的指令的補全文字。
     *
     * @param dispatcher 指令分派器。
     * @param source 指令來源。
     * @param input 輸入到一半的指令。
     * @return 補全文字。
     */
    private fun suggestions(dispatcher: CommandDispatcher<CommandSourceStack>, source: CommandSourceStack, input: String): List<String> = dispatcher.getCompletionSuggestions(dispatcher.parse(input, source)).join().list.map { it.text }

    /**
     * 取出訊息中出現的翻譯鍵。指令失敗訊息會包在加上顏色的外層元件裡。
     *
     * @param component 訊息。
     * @return 依出現順序的翻譯鍵。
     */
    private fun translationKeys(component: Component): List<String> = listOfNotNull((component.contents as? TranslatableContents)?.key) + component.siblings.flatMap(::translationKeys)

    /**
     * 建立一個具管理員權限、會記錄訊息的指令來源。
     *
     * @param server 指令來源的伺服器。
     * @param messages 收到的訊息。
     * @return 指令來源。
     */
    private fun source(server: MinecraftServer, messages: MutableList<Component>): CommandSourceStack = CommandSourceStack(
        RecordingSource(messages),
        Vec3.ZERO,
        Vec2.ZERO,
        WorldRuntimeTestSupport.allocate(ServerLevel::class.java),
        operatorPermissions(ADMIN_PERMISSION_LEVEL),
        "test",
        Component.literal("test"),
        server,
        null,
    )

    /**
     * 記錄送給指令來源的訊息。
     *
     * @property messages 收到的訊息。
     */
    private class RecordingSource(private val messages: MutableList<Component>) : CommandSource {
        override fun sendSystemMessage(component: Component) {
            messages += component
        }

        override fun acceptsSuccess(): Boolean = true

        override fun acceptsFailure(): Boolean = true

        override fun shouldInformAdmins(): Boolean = false
    }

    /** 測試用的權限等級與 AI 策略。 */
    private companion object {
        /** 管理員權限等級。 */
        const val ADMIN_PERMISSION_LEVEL: Int = 4

        /** 第一次開啟的存檔登記的 AI 策略。 */
        const val FIRST_STRATEGY: String = "example:first"

        /** 第二次開啟的存檔登記的 AI 策略。 */
        const val SECOND_STRATEGY: String = "example:second"
    }
}
