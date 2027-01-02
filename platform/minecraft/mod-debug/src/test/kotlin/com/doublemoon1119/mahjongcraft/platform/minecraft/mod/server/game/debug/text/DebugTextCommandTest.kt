package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.text

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.testDebugWorldCommands
import com.mojang.brigadier.tree.CommandNode
import net.minecraft.commands.CommandSourceStack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** 驗證訊息排版預覽子指令樹的 literal 與參數結構。 */
class DebugTextCommandTest {
    init {
        MinecraftTestBootstrap.ensure()
    }

    /** `hovered_text` 保留六個訊息排版預覽節點。 */
    @Test
    fun `hovered text keeps every preview literal`() {
        val node = DebugTextCommand.buildHoveredTextCommand(testDebugWorldCommands()).build()

        assertEquals("hovered_text", node.name)
        assertEquals(
            expected = setOf(
                "exhaustive_draw_settlement",
                "win_settlement",
                "match_settlement",
                "game_created_location",
                "game_config",
                "server_config",
            ),
            actual = node.children.map(CommandNode<CommandSourceStack>::getName).toSet(),
        )
    }

    /** `game_config` 以外的節點都直接執行，沒有額外子節點。 */
    @Test
    fun `leaf previews execute without further arguments`() {
        val children = DebugTextCommand.buildHoveredTextCommand(testDebugWorldCommands()).build().children.associateBy { it.name }

        listOf(
            "exhaustive_draw_settlement",
            "win_settlement",
            "match_settlement",
            "game_created_location",
            "server_config",
        ).forEach { name ->
            val child = children.getValue(name)
            assertNotNull(child.command, "$name executes directly")
            assertEquals(emptySet(), child.children.map(CommandNode<CommandSourceStack>::getName).toSet(), "$name has no child node")
        }
    }

    /** `game_config` 需要指定變體，本身不可直接執行。 */
    @Test
    fun `game config requires an explicit variant`() {
        val gameConfig = DebugTextCommand.buildHoveredTextCommand(testDebugWorldCommands()).build().children.single { it.name == "game_config" }

        assertNull(gameConfig.command, "game_config is not executable on its own")
        assertEquals(
            expected = setOf("show", "changed", "unchanged"),
            actual = gameConfig.children.map(CommandNode<CommandSourceStack>::getName).toSet(),
        )
        gameConfig.children.forEach { variant ->
            assertNotNull(variant.command, "${variant.name} executes directly")
        }
    }
}
