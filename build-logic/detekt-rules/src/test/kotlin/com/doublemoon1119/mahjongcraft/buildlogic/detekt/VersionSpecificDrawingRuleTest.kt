package com.doublemoon1119.mahjongcraft.buildlogic.detekt

import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證版本專用繪製型別的規則：哪些 import 被回報、各版本都有的型別不回報。 */
class VersionSpecificDrawingRuleTest {
    /** 列出的型別與套件各回報一次，訊息帶出完整名稱。 */
    @Test
    fun `reports drawing types of one version`() {
        val findings = VersionSpecificDrawingRule().lint(
            content = """
            package sample

            import com.mojang.blaze3d.systems.RenderSystem
            import com.mojang.blaze3d.vertex.PoseStack
            import net.minecraft.client.gui.Font
            import net.minecraft.client.gui.GuiGraphics
            import net.minecraft.client.renderer.LightTexture
            import net.minecraft.client.renderer.MultiBufferSource
            import org.lwjgl.opengl.GL11
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                "`com.mojang.blaze3d.systems.RenderSystem`.",
                "`net.minecraft.client.gui.GuiGraphics`.",
                "`net.minecraft.client.renderer.MultiBufferSource`.",
                "`org.lwjgl.opengl.GL11`.",
            ),
            findings.map { it.message.substringAfterLast(' ') },
        )
    }
}
