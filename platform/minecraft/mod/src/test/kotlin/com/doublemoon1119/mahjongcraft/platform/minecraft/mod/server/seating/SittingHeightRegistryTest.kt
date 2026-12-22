package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.seating.v0.SittingHeightDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongStoolSeatGeometry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 坐姿高度的登記與查詢。 */
class SittingHeightRegistryTest {
    @Test
    fun `registered entities use their own height and others use the player's`() {
        val registry = SittingHeightRegistry()
        registry.register(SittingHeightDefinition("example:short", 0.25))

        assertEquals(0.25, registry.heightOf("example:short"))
        assertEquals(MahjongStoolSeatGeometry.SEATED_BOTTOM_HEIGHT, registry.heightOf("example:other"))
    }

    @Test
    fun `duplicate late and invalid registrations are rejected`() {
        val registry = SittingHeightRegistry()
        registry.register(SittingHeightDefinition("example:short", 0.25))
        assertFailsWith<IllegalArgumentException> { registry.register(SittingHeightDefinition("example:short", 0.5)) }
        registry.freeze()
        assertFailsWith<IllegalStateException> { registry.register(SittingHeightDefinition("example:late", 0.5)) }
        assertFailsWith<IllegalArgumentException> { SittingHeightDefinition("invalid", 0.5) }
        assertFailsWith<IllegalArgumentException> { SittingHeightDefinition("example:negative", -0.1) }
        assertFailsWith<IllegalArgumentException> { SittingHeightDefinition("example:nan", Double.NaN) }
        assertFailsWith<IllegalArgumentException> { SittingHeightDefinition("example:huge", Double.MAX_VALUE) }
    }
}
