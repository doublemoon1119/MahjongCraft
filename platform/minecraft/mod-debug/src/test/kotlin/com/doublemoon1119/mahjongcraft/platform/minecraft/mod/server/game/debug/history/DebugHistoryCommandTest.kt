package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.history

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.testDebugWorldCommands
import com.mojang.brigadier.tree.CommandNode
import net.minecraft.commands.CommandSourceStack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** 驗證歷史 debug 指令樹的 literal、引數限制與查詢子指令。 */
class DebugHistoryCommandTest {
    init {
        MinecraftTestBootstrap.ensure()
    }

    /** 指令樹建構不需要開啟的存檔。 */
    @Test
    fun `history command exposes generation status and cancel`() {
        val node = DebugHistoryCommand.build(testDebugWorldCommands()).build()

        assertEquals("history", node.name)
        assertEquals(setOf("generate", "fixture", "status", "cancel"), node.children.map(CommandNode<CommandSourceStack>::getName).toSet())
        assertNotNull(node.getChild("status")?.command)
        assertNotNull(node.getChild("cancel")?.command)
        val generate = node.getChild("generate")
        assertNotNull(generate)
        assertNotNull(generate.getChild("scenario"))
        assertEquals(setOf("count"), generate.getChild("scenario")!!.children.map(CommandNode<CommandSourceStack>::getName).toSet())
    }
}
