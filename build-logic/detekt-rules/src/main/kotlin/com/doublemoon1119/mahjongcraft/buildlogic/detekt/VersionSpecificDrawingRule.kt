package com.doublemoon1119.mahjongcraft.buildlogic.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.RuleName
import java.net.URI
import org.jetbrains.kotlin.psi.KtImportDirective

/**
 * 檢查各版本共用的程式是否引用只屬於特定 Minecraft 版本的繪製型別。這些程式經過 `GuiCanvas` 與 `WorldCanvas` 繪製。
 *
 * 要檢查哪些檔案由 detekt 設定的 `includes` 決定。
 *
 * @param config 規則的 detekt 設定。
 */
class VersionSpecificDrawingRule(
    config: Config = Config.empty,
) : Rule(config, DESCRIPTION, URI.create(URL)) {
    /** 規則在 MahjongCraft 規則集合中的名稱。 */
    override val ruleName: RuleName = RuleName("VersionSpecificDrawing")

    /** 檢查每個 import。 */
    override fun visitImportDirective(importDirective: KtImportDirective) {
        super.visitImportDirective(importDirective)
        val name = importDirective.importedFqName?.asString() ?: return
        if (name in TYPES || PACKAGES.any { name.startsWith("$it.") }) report(Finding(Entity.from(importDirective), "$MESSAGE_PREFIX`$name`."))
    }

    private companion object {
        /** 只屬於特定版本的繪製型別。 */
        val TYPES: Set<String> = setOf(
            "com.mojang.blaze3d.platform.GlStateManager",
            "com.mojang.blaze3d.platform.Lighting",
            "com.mojang.blaze3d.vertex.BufferBuilder",
            "com.mojang.blaze3d.vertex.BufferUploader",
            "com.mojang.blaze3d.vertex.Tesselator",
            "net.minecraft.client.gui.GuiGraphics",
            "net.minecraft.client.renderer.GameRenderer",
            "net.minecraft.client.renderer.MultiBufferSource",
            "net.minecraft.client.renderer.RenderType",
        )

        /** 只屬於特定版本的繪製套件。 */
        val PACKAGES: Set<String> = setOf("com.mojang.blaze3d.pipeline", "com.mojang.blaze3d.systems", "org.lwjgl.opengl")

        /** 規則說明。 */
        const val DESCRIPTION: String = "Code shared by every Minecraft version draws through GuiCanvas and WorldCanvas."

        /** 回報訊息的開頭，後接型別名稱。 */
        const val MESSAGE_PREFIX: String = "Draw through GuiCanvas or WorldCanvas, or move the code to the folder of its versions, instead of importing "

        /** 規則說明文件。 */
        const val URL: String = "https://github.com/doublemoon1119/MahjongCraft/blob/main/docs/contributing/platform/minecraft/presentation.md"
    }
}
