package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import kotlin.test.Test
import kotlin.test.assertNotNull

/** 各版本位置不同的貼圖確實存在，缺少時遊戲會畫出黑紫相間的圖案。 */
class VersionedTexturesTest {
    @Test
    fun `every texture exists in this version`() {
        listOf(VersionedTextures.WHITE, VersionedTextures.ELYTRA).forEach {
            assertNotNull(javaClass.classLoader.getResource("assets/${it.namespace}/${it.path}"), "missing $it")
        }
    }
}
