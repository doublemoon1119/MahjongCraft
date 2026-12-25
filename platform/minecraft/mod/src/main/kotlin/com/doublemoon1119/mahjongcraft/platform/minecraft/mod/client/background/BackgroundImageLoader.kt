package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.BackgroundScaling
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.BackgroundScalingParser
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.packs.metadata.MetadataSectionSerializer
import net.minecraft.server.packs.resources.Resource
import net.minecraft.server.packs.resources.ResourceProvider
import java.io.IOException
import java.io.InputStream

/**
 * 從資源包找出可以使用的底圖與延展方式。
 *
 * - 沒有提供的底圖不在結果中。
 * - 圖片無法讀取時記錄警告，視為沒有提供。
 * - 設定檔有錯時記錄警告，底圖改為整張拉伸。
 *
 * @property readTexture 讀取圖片內容並決定繪製時使用的貼圖，無法讀取時擲出 [IOException]。
 */
internal class BackgroundImageLoader(private val readTexture: (InterfaceBackground, InputStream) -> ResourceLocation = ::checkImage) {
    /** 記錄無法使用的底圖與設定檔。 */
    private val logger = mahjongCraftLogger(BackgroundImageLoader::class)

    /**
     * 讀取全部底圖。
     *
     * @param resources 疊放後的資源來源。
     * @return 資源包提供的底圖。
     */
    fun load(resources: ResourceProvider): Map<InterfaceBackground, BackgroundImage> = buildMap {
        InterfaceBackground.entries.forEach { background ->
            val id = resourceId("mahjongcraft", background.texturePath)
            val resource = resources.getResource(id).orElse(null) ?: return@forEach
            val texture = read(background, id, resource) ?: return@forEach
            put(background, BackgroundImage(texture, scaling(id, resource)))
        }
    }

    /**
     * 讀取圖片。
     *
     * @param background 介面背景。
     * @param id 底圖的資源識別碼。
     * @param resource 底圖資源。
     * @return 繪製時使用的貼圖。無法讀取時為 null。
     */
    private fun read(background: InterfaceBackground, id: ResourceLocation, resource: Resource): ResourceLocation? = try {
        resource.open().use { readTexture(background, it) }
    } catch (exception: IOException) {
        logger.warn("Could not read the interface background {} of resource pack {}; the default colour is used", id, resource.sourcePackId(), exception)
        null
    }

    /**
     * 讀取底圖的延展方式。
     *
     * @param texture 底圖的資源識別碼。
     * @param resource 底圖資源。
     * @return 設定檔指定的延展方式。沒有設定檔或內容有錯時整張拉伸。
     */
    private fun scaling(texture: ResourceLocation, resource: Resource): BackgroundScaling = try {
        resource.metadata().getSection(GuiSection).map(BackgroundScalingParser::parse).orElse(BackgroundScaling.Stretch)
    } catch (exception: IOException) {
        stretchAfter(texture, resource, exception)
    } catch (exception: JsonParseException) {
        stretchAfter(texture, resource, exception)
    } catch (exception: IllegalArgumentException) {
        stretchAfter(texture, resource, exception)
    }

    /**
     * 記錄設定檔的錯誤，改為整張拉伸。
     *
     * @param texture 底圖的資源識別碼。
     * @param resource 底圖資源。
     * @param cause 錯誤原因。
     * @return 整張拉伸。
     */
    private fun stretchAfter(texture: ResourceLocation, resource: Resource, cause: Exception): BackgroundScaling {
        logger.warn("Could not read the scaling of interface background {} of resource pack {}; the image is stretched", texture, resource.sourcePackId(), cause)
        return BackgroundScaling.Stretch
    }

    /** 取出設定檔中 `gui` 區段的 JSON 文字，交給各版本共用的程式解讀。 */
    private object GuiSection : MetadataSectionSerializer<String> {
        override fun getMetadataSectionName(): String = "gui"

        override fun fromJson(json: JsonObject): String = json.toString()
    }

    private companion object {
        /**
         * 以遊戲讀取貼圖的方式讀一次圖片，繪製時由遊戲從目前的資源包載入。
         *
         * @param background 介面背景。
         * @param stream 圖片內容。
         * @return 底圖在資源包中的識別碼。
         */
        fun checkImage(background: InterfaceBackground, stream: InputStream): ResourceLocation {
            NativeImage.read(stream).close()
            return resourceId("mahjongcraft", background.texturePath)
        }
    }
}
