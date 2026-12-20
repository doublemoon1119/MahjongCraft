package com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.BuiltInTablePropKinds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileFaceRange
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** 驗證公開標記顯示設定的圖示限制。 */
class PublicPlayerIndicatorDisplayTest {
    /** 物品圖示與牌面範圍只能擇一。 */
    @Test
    fun `an indicator cannot show both an icon and a tile range`() {
        assertFailsWith<IllegalArgumentException> {
            PublicPlayerIndicatorDisplay(
                translationKey = "mahjongcraft.test.indicator",
                icon = PublicPlayerIndicatorIcon(BuiltInTablePropKinds.SCORING_STICK, TablePropContent.CustomVariant("mahjongcraft:test")),
                tileRange = TileFaceRange(firstAssetKey = "m1", lastAssetKey = "m9"),
            )
        }
    }

    /** 牌面範圍的兩端都要有牌面素材 key。 */
    @Test
    fun `a tile range needs both asset keys`() {
        assertFailsWith<IllegalArgumentException> { TileFaceRange(firstAssetKey = "", lastAssetKey = "m9") }
        assertFailsWith<IllegalArgumentException> { TileFaceRange(firstAssetKey = "m1", lastAssetKey = " ") }
    }
}
