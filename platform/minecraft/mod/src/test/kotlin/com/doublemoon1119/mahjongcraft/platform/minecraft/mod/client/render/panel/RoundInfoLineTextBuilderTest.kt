package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileTypeId
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoArgument
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineProviderDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoMessageDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MinecraftTileAssetDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileEmojiDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.ExtensionCallFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.literalText
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineDisplayRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileEmojiRegistryImpl
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** 驗證局況資料列及新參數能組成可本地化 Minecraft 文字。 */
class RoundInfoLineTextBuilderTest {
    /** 第三方 provider 的牌與規則文字經編碼往返後仍能正確組字。 */
    @Test
    fun `third party provider parameters survive codec round trip and display`() {
        val tileTypeId = TileTypeId.parse("thirdparty:flower")
        val tile = Tile.Extension(tileTypeId)
        val displayNames = TileDisplayNameRegistryImpl().apply {
            register(TileDisplayNameDefinition(tileTypeId, "thirdparty.tile.flower"))
        }
        val assets = MinecraftTileAssetRegistryImpl().apply {
            register(MinecraftTileAssetDefinition(tileTypeId, "thirdparty_flower"))
        }
        val emojis = TileEmojiRegistryImpl().apply {
            register(TileEmojiDefinition("thirdparty_flower", "🀫"))
        }
        val displays = RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply {
            register(RoundInfoLineDisplayDefinition("thirdparty:round_info", RoundInfoLineDisplay("thirdparty.round_info.line")))
            register(RoundInfoMessageDefinition("thirdparty:exchange_enabled", "thirdparty.round_info.exchange_enabled"))
            register(
                definition = RoundInfoLineProviderDefinition(
                    ruleModuleId = "thirdparty:rule",
                    provider = RoundInfoLineProvider {
                        listOf(
                            element = RoundInfoLine(
                                key = "thirdparty:round_info",
                                args = listOf(RoundInfoArgument.TileValue(tile), RoundInfoArgument.Message("thirdparty:exchange_enabled")),
                            ),
                        )
                    },
                ),
            )
        }
        val warnings = mutableListOf<String>()
        val builder = RoundInfoLineTextBuilder(displays, displayNames, assets, emojis) { warnings.add(it) }
        val providerLines = displays.buildLines("thirdparty:rule", FakeTableStateFactory.create())
        val decodedLines = RoundInfoLineCodec.decode(RoundInfoLineCodec.encode(providerLines))

        val text = builder.buildLineText(decodedLines.single())
        val content = assertIs<TranslatableContents>(text.contents)
        assertEquals("thirdparty.round_info.line", content.key)
        val tileText = assertIs<Component>(content.args[0])
        assertEquals("🀫 ", literalText(tileText.contents))
        assertEquals("thirdparty.tile.flower", assertIs<TranslatableContents>(tileText.siblings.single().contents).key)
        val messageText = assertIs<Component>(content.args[1])
        assertEquals("thirdparty.round_info.exchange_enabled", assertIs<TranslatableContents>(messageText.contents).key)
        assertEquals(emptyList(), warnings)
    }

    /** 擴充牌沒有登記名稱與 emoji 時，顯示完整牌種 ID。 */
    @Test
    fun `an unnamed extension tile displays its full type id`() {
        val registry = RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply {
            register(RoundInfoLineDisplayDefinition("example:line", RoundInfoLineDisplay("example.line")))
        }
        val builder = RoundInfoLineTextBuilder(
            roundInfoLineDisplayRegistry = registry,
            tileDisplayNameRegistry = TileDisplayNameRegistryImpl(),
            tileAssetRegistry = MinecraftTileAssetRegistryImpl(),
            tileEmojiRegistry = TileEmojiRegistryImpl(),
        ) { }
        val line = RoundInfoLine(
            key = "example:line",
            args = listOf(RoundInfoArgument.TileValue(Tile.Extension(TileTypeId.parse("thirdparty:unnamed")))),
        )

        val content = assertIs<TranslatableContents>(builder.buildLineText(line).contents)

        assertEquals("thirdparty:unnamed", literalText(assertIs<Component>(content.args.single()).contents))
    }

    /** 數字、風位與已登記的訊息參數依各自種類組成文字。 */
    @Test
    fun `built in argument types retain their text forms`() {
        val registry = RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply {
            register(RoundInfoLineDisplayDefinition("example:line", RoundInfoLineDisplay("example.line")))
            register(RoundInfoMessageDefinition("example:enabled", "example.enabled"))
        }
        val builder = RoundInfoLineTextBuilder(
            roundInfoLineDisplayRegistry = registry,
            tileDisplayNameRegistry = TileDisplayNameRegistryImpl(),
            tileAssetRegistry = MinecraftTileAssetRegistryImpl(),
            tileEmojiRegistry = TileEmojiRegistryImpl(),
        ) { }

        val content = assertIs<TranslatableContents>(
            value = builder.buildLineText(
                line = RoundInfoLine(
                    key = "example:line",
                    args = listOf(
                        RoundInfoArgument.Number(3),
                        RoundInfoArgument.WindValue(Wind.SOUTH),
                        RoundInfoArgument.Message("example:enabled"),
                    ),
                ),
            ).contents,
        )

        assertEquals(3, content.args[0])
        assertEquals("mahjongcraft.message.tile_honor_south", assertIs<TranslatableContents>(assertIs<Component>(content.args[1]).contents).key)
        assertEquals("example.enabled", assertIs<TranslatableContents>(assertIs<Component>(content.args[2]).contents).key)
    }

    /** 未登記訊息 ID 與無法辨識參數各依契約退回，並且只警告一次。 */
    @Test
    fun `missing messages and unknown arguments warn once`() {
        val registry = RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply {
            register(RoundInfoLineDisplayDefinition("example:line", RoundInfoLineDisplay("example.line")))
        }
        val warnings = mutableListOf<String>()
        val builder = RoundInfoLineTextBuilder(
            roundInfoLineDisplayRegistry = registry,
            tileDisplayNameRegistry = TileDisplayNameRegistryImpl(),
            tileAssetRegistry = MinecraftTileAssetRegistryImpl(),
            tileEmojiRegistry = TileEmojiRegistryImpl(),
        ) { warnings += it }
        val line = RoundInfoLine(
            key = "example:line",
            args = listOf(
                RoundInfoArgument.Message("thirdparty:missing"),
                RoundInfoArgument.Message("thirdparty:missing"),
                RoundInfoArgument.Unrecognized,
                RoundInfoArgument.Unrecognized,
            ),
        )

        val content = assertIs<TranslatableContents>(builder.buildLineText(line).contents)
        assertEquals("thirdparty:missing", literalText(assertIs<Component>(content.args[0]).contents))
        assertEquals("?", literalText(assertIs<Component>(content.args[2]).contents))
        builder.buildLineText(line)
        builder.buildLineText(RoundInfoLine("example:line", listOf(RoundInfoArgument.Message("thirdparty:another_missing"))))

        assertEquals(3, warnings.size)
        assertEquals(true, warnings.any { "thirdparty:missing" in it })
        assertEquals(true, warnings.any { "thirdparty:another_missing" in it })
        assertEquals(true, warnings.any { "unrecognized" in it })
    }
}
