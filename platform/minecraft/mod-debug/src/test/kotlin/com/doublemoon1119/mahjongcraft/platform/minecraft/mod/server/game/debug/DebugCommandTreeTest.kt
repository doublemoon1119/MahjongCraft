@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.environment.MinecraftEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugGameScenarioRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugTilePreviewSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.showcase.WinCelebrationShowcaseRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MinecraftTileAssetRegistryImpl
import com.mojang.brigadier.CommandDispatcher
import net.minecraft.SharedConstants
import net.minecraft.commands.CommandSource
import net.minecraft.commands.CommandSourceStack
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.server.Bootstrap
import net.minecraft.server.dedicated.DedicatedServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.phys.Vec2
import net.minecraft.world.phys.Vec3
import sun.misc.Unsafe
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證根層的 debug 指令樹在沒有開啟存檔時的執行與補全。 */
class DebugCommandTreeTest {
    /** 情境登錄；補全的固定目錄來自它。 */
    private val scenarios = DebugGameScenarioRegistry()

    /** 掛上 debug 指令樹的分派器。發布槽保持為空，代表沒有開啟中的存檔。 */
    private val dispatcher = CommandDispatcher<CommandSourceStack>().apply {
        register(
            DebugCommand(
                minecraftEnvironment = object : MinecraftEnvironment {
                    override val isDevelopment: Boolean = true
                },
                holder = WorldRuntimeHolder(),
                scenarioRegistry = scenarios,
                showcaseRegistry = WinCelebrationShowcaseRegistryImpl(),
                exhaustiveDrawReasonDisplayNameRegistry = ExhaustiveDrawReasonDisplayNameRegistryImpl(),
                tilePreviewSupport = DebugTilePreviewSupport(MinecraftTileAssetRegistryImpl()),
            ).build(),
        )
    }

    /** 收到的訊息。 */
    private val messages = mutableListOf<Component>()

    /** 具管理員權限的指令來源，屬於一個沒有開啟存檔的伺服器。 */
    private val source = source()

    /** 需要存檔的子指令回覆存檔尚未就緒並回傳失敗碼；只讀凍結目錄的情境列表照常執行。 */
    @Test
    fun `world commands report the world as not ready while the catalogue still works`() {
        val roundResult = dispatcher.execute("mahjongcraft debug round next", source)
        val historyResult = dispatcher.execute("mahjongcraft debug history status", source)
        val listResult = dispatcher.execute("mahjongcraft debug scenario list", source)

        assertEquals(listOf(0, 0, 1), listOf(roundResult, historyResult, listResult))
        assertEquals(listOf(MinecraftMessageKeys.WORLD_NOT_READY, MinecraftMessageKeys.WORLD_NOT_READY), messages.flatMap(::translationKeys))
    }

    /** 固定目錄的補全沒有存檔時也可用；依存檔狀態的補全不加入候選。 */
    @Test
    fun `fixed catalogues complete without a world and world state does not`() {
        val scenarioIds = suggestions("mahjongcraft debug scenario load ")
        val meldCounts = suggestions("mahjongcraft debug exhaustive_draw_settlement riichi melds ")
        val options = suggestions("mahjongcraft debug rule_decision submit choice ")

        assertEquals(scenarios.getAll().map { it.id }.toSet(), scenarioIds.toSet())
        assertTrue(meldCounts.isNotEmpty())
        assertEquals(emptyList(), options)
    }

    /**
     * 補全指令。
     *
     * @param input 輸入到游標為止的指令。
     * @return 候選文字。
     */
    private fun suggestions(input: String): List<String> = dispatcher.getCompletionSuggestions(dispatcher.parse(input, source)).join().list.map { it.text }

    /**
     * 取出訊息中的翻譯鍵。
     *
     * @param component 訊息。
     * @return 依出現順序的翻譯鍵。
     */
    private fun translationKeys(component: Component): List<String> = listOfNotNull((component.contents as? TranslatableContents)?.key) + component.siblings.flatMap(::translationKeys)

    /** @return 具管理員權限、記錄訊息的指令來源。 */
    private fun source(): CommandSourceStack {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
        val unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as Unsafe
        val recording = object : CommandSource {
            override fun sendSystemMessage(component: Component) {
                messages += component
            }

            override fun acceptsSuccess(): Boolean = true

            override fun acceptsFailure(): Boolean = true

            override fun shouldInformAdmins(): Boolean = false
        }
        return CommandSourceStack(
            recording,
            Vec3.ZERO,
            Vec2.ZERO,
            unsafe.allocateInstance(ServerLevel::class.java) as ServerLevel,
            ADMIN_PERMISSION_LEVEL,
            "test",
            Component.literal("test"),
            unsafe.allocateInstance(DedicatedServer::class.java) as DedicatedServer,
            null,
        )
    }

    /** 指令來源的權限等級。 */
    private companion object {
        /** 管理員權限等級，足以使用 debug 指令。 */
        const val ADMIN_PERMISSION_LEVEL: Int = 4
    }
}
