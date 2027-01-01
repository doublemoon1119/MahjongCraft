package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import net.minecraft.SharedConstants
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.resources.ResourceManager
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

/**
 * 更換物品、方塊與實體外觀的測試主題。
 *
 * - 每張圖片都把紅綠藍色版輪換，容易看出有沒有換上。桌面另外換成比原本精細的條紋。
 * - 木製麻將凳換了形狀，其他模型不變。
 */
internal object AutotestThemePack {
    /** 資源包資料夾的名稱。 */
    private const val FOLDER = "mahjongcraft-autotest-theme"

    /** 資源包選單使用的識別碼。 */
    const val ID: String = "file/$FOLDER"

    /** 桌面的圖片。 */
    private const val SURFACE = "textures/block/mahjong_table/table_surface.png"

    /** 木製麻將凳使用的原版圖片。 */
    private const val WOOD = "textures/block/stripped_oak_log.png"

    /** 麻將牌圖片的資料夾。 */
    private const val TILES = "textures/item/mahjong_tile"

    /** 桌面圖片的邊長，是原本的兩倍。 */
    private const val SURFACE_SIZE = 64

    /** 換了形狀的麻將凳模型。 */
    private const val STOOL = "models/block/mahjong_stool/plastic.json"

    /** 只有一塊木板的麻將凳，用來代替塑膠麻將凳。 */
    private const val STOOL_MODEL = """{"textures":{"0":"minecraft:block/stripped_oak_log","particle":"#0"},"elements":[{"from":[2,0,2],"to":[14,4,14],"faces":{
        "up":{"texture":"#0"},"down":{"texture":"#0"},"north":{"texture":"#0"},"south":{"texture":"#0"},"east":{"texture":"#0"},"west":{"texture":"#0"}}}]}"""

    /**
     * 依遊戲目前的圖片產生主題，寫進遊戲的資源包資料夾。
     *
     * @param packs 遊戲的資源包資料夾。
     * @param resources 遊戲目前的資源。
     */
    fun write(packs: Path, resources: ResourceManager) {
        val root = packs.resolve(FOLDER)
        val format = SharedConstants.getCurrentVersion().getPackVersion(PackType.CLIENT_RESOURCES)
        write(root, "pack.mcmeta", """{"pack":{"pack_format":$format,"description":"MahjongCraft autotest theme"},"mahjongcraft_theme":{}}""")
        listOf("textures/block", "textures/item", "textures/entity").forEach { folder ->
            resources.listResources(folder) { (it.namespace == "mahjongcraft" || it.path == WOOD) && it.path.endsWith(".png") }.forEach { (file, resource) ->
                val image = if (file.path == SURFACE) stripes() else inverted(resource.open().use(ImageIO::read))
                ImageIO.write(image, "png", create(root, file).toFile())
            }
        }
        write(root, "assets/mahjongcraft/$STOOL", STOOL_MODEL)
    }

    /**
     * 弄壞已經寫入的主題：一張牌的動畫設定、一張透明牌的圖片與麻將凳的模型。這些損壞不會讓遊戲放棄整個資源包。
     *
     * 一般牌面的圖片也用在文字中的麻將牌符號，無法讀取時遊戲的預設字型載入失敗，整個資源包不能套用，所以不弄壞它們。
     *
     * @param packs 遊戲的資源包資料夾。
     */
    fun damage(packs: Path) {
        val root = packs.resolve(FOLDER)
        write(root, "assets/mahjongcraft/$TILES/mahjong_tile_east.png.mcmeta", "{")
        write(root, "assets/mahjongcraft/$TILES/mahjong_tile_transparent_m1.png", "not a picture")
        write(root, "assets/mahjongcraft/$STOOL", "{")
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
     * 寫入一個文字檔。
     *
     * @param root 資源包資料夾。
     * @param path 檔案路徑。
     * @param content 內容。
     */
    private fun write(root: Path, path: String, content: String) {
        val target = root.resolve(path)
        Files.createDirectories(target.parent)
        Files.writeString(target, content)
    }

    /**
     * 準備寫入一個資源檔案。
     *
     * @param root 資源包資料夾。
     * @param file 檔案位置。
     * @return 檔案路徑，所在的資料夾已經建立。
     */
    private fun create(root: Path, file: Identifier): Path = root.resolve("assets/${file.namespace}/${file.path}").also { Files.createDirectories(it.parent) }

    /**
     * 把顏色反轉，透明度不變。單一顏色的圖片也看得出不同。
     *
     * @param source 原本的圖片。
     * @return 新的圖片。
     */
    private fun inverted(source: BufferedImage): BufferedImage = image(source.width, source.height) { x, y ->
        source.getRGB(x, y) xor 0xFFFFFF
    }

    /**
     * 產生每個像素交替的條紋。縮成原本的大小時只會剩下一種顏色。
     *
     * @return 桌面的圖片。
     */
    private fun stripes(): BufferedImage = image(SURFACE_SIZE, SURFACE_SIZE) { x, _ -> if (x % 2 == 0) 0xFFE04040.toInt() else 0xFF4040E0.toInt() }

    /**
     * 逐點產生圖片。
     *
     * @param width 寬度。
     * @param height 高度。
     * @param color 每一點的 ARGB 顏色。
     * @return 圖片。
     */
    private fun image(width: Int, height: Int, color: (x: Int, y: Int) -> Int): BufferedImage {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until height) for (x in 0 until width) image.setRGB(x, y, color(x, y))
        return image
    }
}
