package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.animation

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.testDebugWorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugTilePreviewSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistryImpl
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.tree.CommandNode
import net.minecraft.commands.CommandSourceStack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 驗證自由動畫子指令樹的 literal、參數結構與 tile 補全候選。 */
class DebugAnimationCommandTest {
    init {
        MinecraftTestBootstrap.ensure()
    }

    /** 使用記憶體資產登記表的牌面補全支援。 */
    private val tilePreview = DebugTilePreviewSupport(MinecraftTileAssetRegistryImpl())

    /** 沒有開啟存檔的指令查找；只檢查指令樹結構。 */
    private val commands = testDebugWorldCommands<DebugAnimationCommand>()

    /** `dice` 保留預設執行路徑與兩個固定骰數子節點。 */
    @Test
    fun `dice keeps the default and fixed count literals`() {
        val dice = DebugAnimationCommand.buildDiceCommand(commands).build()

        assertEquals(DebugAnimationCommand.DICE_SUBCOMMAND, dice.name)
        assertNotNull(dice.command, "runs without an explicit dice count")
        assertEquals(setOf("2", "3", "multi"), dice.children.map(CommandNode<CommandSourceStack>::getName).toSet())
    }

    /** 單張牌動畫子指令都同時提供「不帶 tile」與「帶 tile」兩種路徑。 */
    @Test
    fun `single tile animations expose an optional tile argument`() {
        val nodes = mapOf(
            DebugAnimationCommand.DEAL_SUBCOMMAND to DebugAnimationCommand.buildDealCommand(commands, tilePreview),
            DebugAnimationCommand.DRAW_SUBCOMMAND to DebugAnimationCommand.buildDrawCommand(commands, tilePreview),
            DebugAnimationCommand.DISCARD_SUBCOMMAND to DebugAnimationCommand.buildDiscardCommand(commands, tilePreview),
        )

        nodes.forEach { (name, builder) ->
            assertOptionalTileArgument(name, builder)
        }
    }

    /** `meld` 保留四種鳴牌 literal，且每個 literal 各自帶可選 tile 引數。 */
    @Test
    fun `meld keeps every claim literal with its own tile argument`() {
        val meld = DebugAnimationCommand.buildMeldCommand(commands, tilePreview).build()

        assertEquals(DebugAnimationCommand.MELD_SUBCOMMAND, meld.name)
        assertEquals(
            expected = setOf(
                DebugAnimationCommand.CHI_ARGUMENT,
                DebugAnimationCommand.PON_ARGUMENT,
                DebugAnimationCommand.KAN_ARGUMENT,
                DebugAnimationCommand.ADDED_KAN_ARGUMENT,
            ),
            actual = meld.children.map(CommandNode<CommandSourceStack>::getName).toSet(),
        )
        meld.children.forEach { claim ->
            assertNotNull(claim.command, "${claim.name} runs without a tile argument")
            assertEquals(
                expected = setOf(DebugTilePreviewSupport.TILE_ARGUMENT),
                actual = claim.children.map(CommandNode<CommandSourceStack>::getName).toSet(),
                message = "${claim.name} exposes exactly one tile argument",
            )
        }
    }

    /** 動畫子指令不共用同一個 Brigadier 節點實例，避免掛載後互相污染。 */
    @Test
    fun `builds independent nodes on every call`() {
        assertTrue(DebugAnimationCommand.buildDealCommand(commands, tilePreview) !== DebugAnimationCommand.buildDealCommand(commands, tilePreview))
    }

    /**
     * 檢查固定字詞節點同時具備直接執行路徑與單一牌引數子節點。
     *
     * @param name 預期的節點名稱。
     * @param builder 要檢查的指令節點建構器。
     */
    private fun assertOptionalTileArgument(
        name: String,
        builder: LiteralArgumentBuilder<CommandSourceStack>,
    ) {
        val node = builder.build()

        assertEquals(name, node.name)
        assertNotNull(node.command, "$name runs without a tile argument")
        assertEquals(
            expected = setOf(DebugTilePreviewSupport.TILE_ARGUMENT),
            actual = node.children.map(CommandNode<CommandSourceStack>::getName).toSet(),
            message = "$name exposes exactly one tile argument",
        )
    }
}
