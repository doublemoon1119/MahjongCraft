package com.doublemoon1119.mahjongcraft.platform.minecraft.table.info

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.BuiltInRoundInfoLineKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoArgument
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineProviderDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoMessageDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.ExtensionCallFailureReporter
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiTableComponents
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
/** 驗證局況顯示行的翻譯資訊註冊流程。 */
class RoundInfoLineDisplayRegistryTest {
    /** 驗證內建日麻與第三方 key 都透過同一個 registry 解析。 */
    @Test
    fun `built-in and third-party keys resolve registered displays`() {
        val registry = RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply {
            RiichiMinecraftMahjongExtension.registerRoundInfoPresentations(this)
            register(RoundInfoLineDisplayDefinition("example:custom", RoundInfoLineDisplay("example.message.custom")))
            register(RoundInfoMessageDefinition("example:rule_text", "example.round_info.rule_text"))
        }

        val title = registry.find("mahjongcraft:riichi/round_title")
        assertEquals(true, title != null)
        assertEquals("example.message.custom", registry.find("example:custom")?.translationKey)
        assertEquals("example.round_info.rule_text", registry.findMessage("example:rule_text")?.translationKey)
        assertNull(registry.find("example:unknown"))
        assertNull(registry.findMessage("example:unknown"))
    }

    /** 日麻呈現端依桌況建立完整三行，不再要求 logic 模組組裝面板內容。 */
    @Test
    fun `riichi provider builds ordered lines from table state`() {
        val state = FakeRiichiTableStateFactory.create(
            tileWall = TileWall(List(50) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 5)) }),
            prevalentWind = Wind.SOUTH,
            roundNumber = 2,
            comboCount = 1,
            components = riichiTableComponents(potPoints = 2000),
        )
        val registry = RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply { RiichiMinecraftMahjongExtension.registerRoundInfoPresentations(this) }

        assertEquals(
            expected = listOf(
                RoundInfoLine(
                    key = "mahjongcraft:riichi/round_title",
                    args = listOf(
                        RoundInfoArgument.WindValue(Wind.SOUTH),
                        RoundInfoArgument.Number(state.localRoundNumber),
                        RoundInfoArgument.Number(1),
                    ),
                ),
                RoundInfoLine("mahjongcraft:riichi/stick_pot", listOf(RoundInfoArgument.Number(2))),
                RoundInfoLine(BuiltInRoundInfoLineKeys.WALL_REMAINING, listOf(RoundInfoArgument.Number(50))),
            ),
            actual = registry.buildLines(RiichiRuleModuleIds.RIICHI, state),
        )
        assertEquals(
            expected = listOf(
                RoundInfoLine("mahjongcraft:riichi/table_round", listOf(RoundInfoArgument.WindValue(Wind.SOUTH), RoundInfoArgument.Number(state.localRoundNumber))),
                RoundInfoLine("mahjongcraft:riichi/table_repeat", listOf(RoundInfoArgument.Number(1))),
                RoundInfoLine("mahjongcraft:riichi/stick_pot", listOf(RoundInfoArgument.Number(2))),
                RoundInfoLine(BuiltInRoundInfoLineKeys.WALL_REMAINING, listOf(RoundInfoArgument.Number(50))),
            ),
            actual = registry.buildTableLines(RiichiRuleModuleIds.RIICHI, state),
        )
    }

    /** 未註冊的規則沒有局況行。第三方 provider 可自行決定行與順序。 */
    @Test
    fun `custom and missing providers are independent of riichi`() {
        val state = FakeRiichiTableStateFactory.create()
        val registry = RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply {
            register(RoundInfoLineDisplayDefinition("example:custom", RoundInfoLineDisplay("example.message.custom")))
            register(RoundInfoLineProviderDefinition("example:rule", RoundInfoLineProvider { listOf(RoundInfoLine("example:custom", listOf(RoundInfoArgument.Number(it.comboCount)))) }))
        }

        assertEquals(listOf(RoundInfoLine("example:custom", listOf(RoundInfoArgument.Number(state.comboCount)))), registry.buildLines("example:rule", state))
        assertEquals(registry.buildLines("example:rule", state), registry.buildTableLines("example:rule", state))
        assertEquals(emptyList(), registry.buildLines("example:missing", state))
    }

    /** 日麻最多翻開五張指示牌。沒有覆寫或沒有註冊的規則不預留，負數視為 0。 */
    @Test
    fun `only rules that reveal wall tiles reserve room for them`() {
        val state = FakeRiichiTableStateFactory.create()
        val registry = RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply {
            RiichiMinecraftMahjongExtension.registerRoundInfoPresentations(this)
            register(RoundInfoLineProviderDefinition("example:rule", RoundInfoLineProvider { emptyList() }))
            register(
                definition = RoundInfoLineProviderDefinition(
                    ruleModuleId = "example:negative",
                    provider = object : RoundInfoLineProvider {
                        override fun buildLines(tableState: TableState): List<RoundInfoLine> = emptyList()

                        override fun maximumFaceUpWallTiles(tableState: TableState): Int = -1
                    },
                ),
            )
        }

        assertEquals(5, registry.maximumFaceUpWallTiles(RiichiRuleModuleIds.RIICHI, state))
        assertEquals(0, registry.maximumFaceUpWallTiles("example:rule", state))
        assertEquals(0, registry.maximumFaceUpWallTiles("example:negative", state))
        assertEquals(0, registry.maximumFaceUpWallTiles("example:missing", state))
    }

    /** 驗證 registry 凍結後禁止第三方延遲修改。 */
    @Test
    fun `frozen registry rejects late registration`() {
        val registry = RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply { freeze() }

        assertFailsWith<IllegalStateException> {
            registry.register(RoundInfoLineDisplayDefinition("example:late", RoundInfoLineDisplay("example.message.late")))
        }
        assertFailsWith<IllegalStateException> {
            registry.register(RoundInfoMessageDefinition("example:late_message", "example.message.late"))
        }
    }

    /** 驗證重複登記同一個 key 會被拒絕，避免第三方無意間覆蓋內建顯示。 */
    @Test
    fun `duplicate key registration is rejected`() {
        val registry = RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply {
            register(RoundInfoLineDisplayDefinition("example:duplicate", RoundInfoLineDisplay("example.message.a")))
        }

        assertFailsWith<IllegalArgumentException> {
            registry.register(RoundInfoLineDisplayDefinition("example:duplicate", RoundInfoLineDisplay("example.message.b")))
        }
        registry.register(RoundInfoMessageDefinition("example:duplicate", "example.message.a"))
        assertFailsWith<IllegalArgumentException> {
            registry.register(RoundInfoMessageDefinition("example:duplicate", "example.message.b"))
        }
    }

    /** 顯示行與 provider 使用同一 ID 時仍保留可辨識的診斷前綴。 */
    @Test
    fun `registration keys distinguish display and provider entries`() {
        val registry = RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply {
            register(RoundInfoLineDisplayDefinition("example:same", RoundInfoLineDisplay("example.message.same")))
            register(RoundInfoMessageDefinition("example:same", "example.message.same"))
            register(RoundInfoLineProviderDefinition("example:same", RoundInfoLineProvider { emptyList() }))
        }

        assertEquals(setOf("line:example:same", "message:example:same", "provider:example:same"), registry.registrationKeys)
    }

    /** 顯示行 key 與規則模組 ID 都必須是完整 namespaced ID。 */
    @Test
    fun `registration rejects ids without namespace`() {
        val registry = RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE)

        assertFailsWith<IllegalArgumentException> {
            registry.register(RoundInfoLineDisplayDefinition("missing_namespace", RoundInfoLineDisplay("example.message")))
        }
        assertFailsWith<IllegalArgumentException> {
            registry.register(RoundInfoLineProviderDefinition("missing_namespace", RoundInfoLineProvider { emptyList() }))
        }
        assertFailsWith<IllegalArgumentException> {
            registry.register(RoundInfoMessageDefinition("missing_namespace", "example.message"))
        }
    }

    /** 不同 namespace 可以使用相同 path，彼此不會覆蓋。 */
    @Test
    fun `different namespaces can reuse the same path`() {
        val registry = RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply {
            register(RoundInfoLineDisplayDefinition("first:round", RoundInfoLineDisplay("first.message")))
            register(RoundInfoLineDisplayDefinition("second:round", RoundInfoLineDisplay("second.message")))
            register(RoundInfoMessageDefinition("first:notice", "first.notice"))
            register(RoundInfoMessageDefinition("second:notice", "second.notice"))
            register(RoundInfoLineProviderDefinition("first:rule", RoundInfoLineProvider { emptyList() }))
            register(RoundInfoLineProviderDefinition("second:rule", RoundInfoLineProvider { emptyList() }))
        }

        assertEquals("first.message", registry.find("first:round")?.translationKey)
        assertEquals("second.message", registry.find("second:round")?.translationKey)
        assertEquals("first.notice", registry.findMessage("first:notice")?.translationKey)
        assertEquals("second.notice", registry.findMessage("second:notice")?.translationKey)
        assertEquals(
            expected = setOf(
                "line:first:round",
                "line:second:round",
                "message:first:notice",
                "message:second:notice",
                "provider:first:rule",
                "provider:second:rule",
            ),
            actual = registry.registrationKeys,
        )
    }

    /** Provider 失敗時沒有局況行，失敗交給回報器記錄；失敗判斷不隔離的錯誤照樣往外丟。 */
    @Test
    fun `a failing provider builds no lines and is reported`() {
        val state = FakeRiichiTableStateFactory.create()
        val reported = mutableListOf<Pair<String, String>>()
        val registry = RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default) { extensionPoint, registrationId, _ -> reported += extensionPoint to registrationId }
        registry.register(RoundInfoLineProviderDefinition("example:rule", RoundInfoLineProvider { error("broken provider") }))

        assertEquals(emptyList(), registry.buildLines("example:rule", state))
        assertEquals(listOf("round info line provider" to "example:rule"), reported)

        val strict = RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy { false }, ExtensionCallFailureReporter.NONE)
        strict.register(RoundInfoLineProviderDefinition("example:rule", RoundInfoLineProvider { error("broken provider") }))
        assertFailsWith<IllegalStateException> { strict.buildLines("example:rule", state) }
    }
}
