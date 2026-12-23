package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import net.minecraft.SharedConstants
import net.minecraft.server.packs.PackType
import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

/**
 * 替換全部介面背景的測試資源包。
 *
 * - 每張底圖都是不同的不透明顏色，截圖中出現某個顏色，就表示那個背景用了自己的底圖。
 * - [FRAMED] 的底圖另有一圈不同顏色的邊框，用來確認固定四角的延展方式。
 */
internal object AutotestBackgroundPack {
    /** 資源包的資料夾名稱。 */
    private const val FOLDER = "mahjongcraft-autotest-backgrounds"

    /** 資源包選單使用的識別碼。 */
    const val ID: String = "file/$FOLDER"

    /** 有邊框的底圖，介面與世界中的面板各一張。 */
    val FRAMED: Set<InterfaceBackground> = setOf(InterfaceBackground.CARD, InterfaceBackground.SETTLEMENT)

    /** 底圖的邊長。 */
    private const val SIZE = 16

    /** 邊框的寬度。 */
    private const val BORDER = 3

    /**
     * 底圖中央的顏色。
     *
     * @param background 介面背景。
     * @return RGB 顏色。
     */
    fun centreColor(background: InterfaceBackground): Int = color(background, saturation = 0.9f, brightness = 0.6f)

    /**
     * 底圖邊框的顏色，只用於 [FRAMED]。
     *
     * @param background 介面背景。
     * @return RGB 顏色。
     */
    fun borderColor(background: InterfaceBackground): Int = color(background, saturation = 0.5f, brightness = 0.9f)

    /**
     * 把資源包寫進遊戲的資源包資料夾。
     *
     * @param packs 遊戲的資源包資料夾。
     */
    fun write(packs: Path) {
        val root = packs.resolve(FOLDER)
        val textures = Files.createDirectories(root.resolve("assets/mahjongcraft/textures/gui/background"))
        val format = SharedConstants.getCurrentVersion().getPackVersion(PackType.CLIENT_RESOURCES)
        Files.writeString(root.resolve("pack.mcmeta"), """{"pack":{"pack_format":$format,"description":"MahjongCraft autotest backgrounds"}}""")
        InterfaceBackground.entries.forEach { background ->
            val file = textures.resolve("${background.fileName}.png")
            ImageIO.write(image(background), "png", file.toFile())
            if (background in FRAMED) {
                val scaling = """{"gui":{"scaling":{"type":"nine_slice","width":$SIZE,"height":$SIZE,"border":$BORDER}}}"""
                Files.writeString(textures.resolve("${background.fileName}.png.mcmeta"), scaling)
            }
        }
    }

    /**
     * 刪除寫入的資源包。
     *
     * @param packs 遊戲的資源包資料夾。
     */
    fun delete(packs: Path) {
        packs.resolve(FOLDER).toFile().deleteRecursively()
    }

    /**
     * 產生一張底圖。
     *
     * @param background 介面背景。
     * @return 底圖。
     */
    private fun image(background: InterfaceBackground): BufferedImage {
        val image = BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB)
        val centre = BORDER until SIZE - BORDER
        for (y in 0 until SIZE) {
            for (x in 0 until SIZE) {
                val framed = background in FRAMED && (x !in centre || y !in centre)
                image.setRGB(x, y, if (framed) borderColor(background) else centreColor(background))
            }
        }
        return image
    }

    /**
     * 依背景的順序分散色相。
     *
     * @param background 介面背景。
     * @param saturation 飽和度，0 到 1。
     * @param brightness 亮度，0 到 1。
     * @return RGB 顏色。
     */
    private fun color(background: InterfaceBackground, saturation: Float, brightness: Float): Int = Color.HSBtoRGB(background.ordinal / InterfaceBackground.entries.size.toFloat(), saturation, brightness) and 0xFFFFFF
}
