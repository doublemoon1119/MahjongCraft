package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 車萬女僕的版本判斷。 */
class TouhouLittleMaidIntegrationTest {
    @Test
    fun `the minimum version and newer versions are supported`() {
        listOf("1.3.6", "1.3.6-forge+mc1.20.1", "1.4.0-neoforge+mc1.21.1", "1.10.0", "2.0.0").forEach { assertTrue(TouhouLittleMaidIntegration.isSupported(it), it) }
    }

    @Test
    fun `older versions are not supported`() {
        listOf("1.3.5", "1.3.5-forge+mc1.20.1", "1.1.13-neoforge+mc1.21.1", "0.9").forEach { assertFalse(TouhouLittleMaidIntegration.isSupported(it), it) }
    }
}
