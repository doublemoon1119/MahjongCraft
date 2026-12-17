package com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證桌面物件種類在縮小的牌桌上占用的尺寸。 */
class TablePropKindDefinitionTest {
    /** 跟著牌縮放的物件依倍率縮小三個方向的尺寸。 */
    @Test
    fun `tile shaped props scale with the table tiles`() {
        val definition = TablePropKindDefinition(id = "test:tile", dimensions = DIMENSIONS, scalesWithTiles = true)

        assertEquals(TablePropDimensions(width = 0.25, height = 0.5, depth = 0.75), definition.dimensionsAt(SCALE))
    }

    /** 其他物件維持登記的尺寸。 */
    @Test
    fun `other props keep their registered size`() {
        val definition = TablePropKindDefinition(id = "test:stick", dimensions = DIMENSIONS)

        assertEquals(DIMENSIONS, definition.dimensionsAt(SCALE))
    }

    private companion object {
        /** 方便手算、乘上倍率後沒有浮點誤差的登記尺寸。 */
        val DIMENSIONS = TablePropDimensions(width = 0.5, height = 1.0, depth = 1.5)

        /** 縮小牌桌的牌縮放倍率。 */
        const val SCALE = 0.5
    }
}
