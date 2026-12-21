package com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropDescriber
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropDescriberDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropTileFaces
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TableSeatAnchor
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.ExtensionCallFailureReporter
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiTableProps
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
/** 驗證規則桌面物件描述的登記流程。 */
class TablePropDescriberRegistryTest {
    /** 驗證內建日麻與第三方規則的描述都透過同一個 registry 查到。 */
    @Test
    fun `built-in and third-party describers resolve by rule module id`() {
        val state = FakeRiichiTableStateFactory.create()
        val custom = TablePropDescriber { _, _ -> listOf(CUSTOM_PLACEMENT) }
        val registry = TablePropDescriberRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply {
            RiichiMinecraftMahjongExtension.registerTablePropDescribers(this)
            register(TablePropDescriberDefinition("example:custom", custom))
        }

        assertEquals(RiichiTableProps.describe(state, NO_FACES), assertNotNull(registry.find(RiichiRuleModuleIds.RIICHI)).describe(state, NO_FACES))
        assertEquals(listOf(CUSTOM_PLACEMENT), assertNotNull(registry.find("example:custom")).describe(state, NO_FACES))
        assertNull(registry.find(TaiwanRuleModuleIds.TAIWAN))
        assertEquals(setOf(RiichiRuleModuleIds.RIICHI, RiichiRuleModuleIds.THREE_PLAYER, "example:custom"), registry.registrationKeys)
    }

    /** 驗證 registry 凍結後禁止延遲登記。 */
    @Test
    fun `frozen registry rejects late registration`() {
        val registry = TablePropDescriberRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply { freeze() }

        assertFailsWith<IllegalStateException> {
            registry.register(TablePropDescriberDefinition("example:late", TablePropDescriber { _, _ -> emptyList() }))
        }
    }

    /** 驗證同一個規則模組重複登記會被拒絕，避免第三方無意間覆蓋內建描述。 */
    @Test
    fun `duplicate rule module registration is rejected`() {
        val registry = TablePropDescriberRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply { RiichiMinecraftMahjongExtension.registerTablePropDescribers(this) }

        assertFailsWith<IllegalArgumentException> {
            registry.register(TablePropDescriberDefinition(RiichiRuleModuleIds.RIICHI, TablePropDescriber { _, _ -> emptyList() }))
        }
    }

    /** 驗證物件種類必須是命名空間識別碼。 */
    @Test
    fun `placement rejects a kind without namespace`() {
        assertFailsWith<IllegalArgumentException> {
            TablePropPlacement(
                id = "example:registry-prop",
                kind = "scoring_stick",
                content = TablePropContent.CustomVariant("1000"),
                location = TablePropLocation.Seat(seatIndex = 0, anchor = TableSeatAnchor.MELD_CORNER),
            )
        }
    }

    /** 描述失敗時桌上沒有由規則描述的物件，失敗交給回報器記錄；失敗判斷不隔離的錯誤照樣往外丟。 */
    @Test
    fun `a failing describer places nothing and is reported`() {
        val state = FakeRiichiTableStateFactory.create()
        val reported = mutableListOf<Pair<String, String>>()
        val registry = TablePropDescriberRegistryImpl(ExtensionFailurePolicy.Default) { extensionPoint, registrationId, _ -> reported += extensionPoint to registrationId }
        registry.register(TablePropDescriberDefinition("example:broken", TablePropDescriber { _, _ -> error("broken describer") }))

        assertEquals(emptyList(), assertNotNull(registry.find("example:broken")).describe(state, NO_FACES))
        assertEquals(listOf("table prop describer" to "example:broken"), reported)

        val strict = TablePropDescriberRegistryImpl(ExtensionFailurePolicy { false }, ExtensionCallFailureReporter.NONE)
        strict.register(TablePropDescriberDefinition("example:broken", TablePropDescriber { _, _ -> error("broken describer") }))
        assertFailsWith<IllegalStateException> { assertNotNull(strict.find("example:broken")).describe(state, NO_FACES) }
    }

    private companion object {
        /** 沒有任何公開牌面的查詢。 */
        val NO_FACES = TablePropTileFaces { null }

        /** 第三方描述回傳的物件。 */
        val CUSTOM_PLACEMENT = TablePropPlacement(
            id = "example:registry-prop",
            kind = "example:scoring_stick",
            content = TablePropContent.CustomVariant("1000"),
            location = TablePropLocation.Seat(seatIndex = 0, anchor = TableSeatAnchor.MELD_CORNER),
        )
    }
}
