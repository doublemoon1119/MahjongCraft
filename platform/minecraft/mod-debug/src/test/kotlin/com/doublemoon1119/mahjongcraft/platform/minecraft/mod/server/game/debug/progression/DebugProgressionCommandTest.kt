package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.testDebugWorldCommands
import com.mojang.brigadier.tree.CommandNode
import net.minecraft.commands.CommandSourceStack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** 驗證終局推進預覽子指令樹的情境 literal 結構。 */
class DebugProgressionCommandTest {
    init {
        MinecraftTestBootstrap.ensure()
    }

    /** `match_progression` 本身不可執行，必須指定一個情境。 */
    @Test
    fun `match progression requires an explicit scenario`() {
        val node = DebugProgressionCommand.buildMatchProgressionCommand(testDebugWorldCommands()).build()

        assertEquals("match_progression", node.name)
        assertNull(node.command, "match_progression is not executable on its own")
    }

    /** 八個內建日麻情境各自在 `riichi` 底下掛一個可直接執行的 literal，且沒有更深的子節點。 */
    @Test
    fun `match progression keeps every built-in scenario literal`() {
        val node = DebugProgressionCommand.buildMatchProgressionCommand(testDebugWorldCommands()).build()
        assertEquals(setOf("riichi"), node.children.map(CommandNode<CommandSourceStack>::getName).toSet())
        val riichi = node.getChild("riichi")
        assertNull(riichi.command, "match_progression riichi is not executable on its own")
        val children = riichi.children

        assertEquals(
            expected = setOf(
                "east_overtime",
                "east_end",
                "west_overtime",
                "extra_sudden_death",
                "extra_limit",
                "dealer_agari_yame",
                "dealer_tenpai_yame",
                "bust",
            ),
            actual = children.map(CommandNode<CommandSourceStack>::getName).toSet(),
        )
        children.forEach { scenario ->
            assertNotNull(scenario.command, "${scenario.name} executes directly")
            assertEquals(
                expected = emptySet(),
                actual = scenario.children.map(CommandNode<CommandSourceStack>::getName).toSet(),
                message = "${scenario.name} takes no argument",
            )
        }
    }
}
