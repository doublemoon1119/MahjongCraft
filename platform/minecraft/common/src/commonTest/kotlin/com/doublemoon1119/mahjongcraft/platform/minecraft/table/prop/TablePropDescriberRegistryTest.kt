package com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropDescriber
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropDescriberDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TableSeatAnchor
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiTableProps
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
/** 驗證規則桌面物件描述的登記流程。 */
class TablePropDescriberRegistryTest {
    /** 驗證內建日麻與第三方規則的描述都透過同一個 registry 查到。 */
    @Test
    fun `built-in and third-party describers resolve by rule module id`() {
        val custom = TablePropDescriber { _, _ -> emptyList() }
        val registry = TablePropDescriberRegistryImpl().apply {
            RiichiMinecraftMahjongExtension.registerTablePropDescribers(this)
            register(TablePropDescriberDefinition("example:custom", custom))
        }

        assertSame(RiichiTableProps, registry.find(RiichiRuleModuleIds.RIICHI))
        assertSame(custom, registry.find("example:custom"))
        assertNull(registry.find(TaiwanRuleModuleIds.TAIWAN))
        assertEquals(setOf(RiichiRuleModuleIds.RIICHI, RiichiRuleModuleIds.THREE_PLAYER, "example:custom"), registry.registrationKeys)
    }

    /** 驗證 registry 凍結後禁止延遲登記。 */
    @Test
    fun `frozen registry rejects late registration`() {
        val registry = TablePropDescriberRegistryImpl().apply { freeze() }

        assertFailsWith<IllegalStateException> {
            registry.register(TablePropDescriberDefinition("example:late", TablePropDescriber { _, _ -> emptyList() }))
        }
    }

    /** 驗證同一個規則模組重複登記會被拒絕，避免第三方無意間覆蓋內建描述。 */
    @Test
    fun `duplicate rule module registration is rejected`() {
        val registry = TablePropDescriberRegistryImpl().apply { RiichiMinecraftMahjongExtension.registerTablePropDescribers(this) }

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
}
