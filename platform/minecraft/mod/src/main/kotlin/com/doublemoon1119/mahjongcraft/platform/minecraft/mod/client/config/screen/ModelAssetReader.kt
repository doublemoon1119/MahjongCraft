package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.packs.resources.Resource
import net.minecraft.server.packs.resources.ResourceProvider
import java.io.IOException

/**
 * 從方塊狀態與模型檔案，找出它們用到的其他模型與圖片。
 *
 * @property resources 讀取檔案的來源。
 */
internal class ModelAssetReader(private val resources: ResourceProvider) {
    /** 記錄無法讀取的檔案。 */
    private val logger = mahjongCraftLogger(ModelAssetReader::class)

    /**
     * 讀取指定的檔案，以及它們用到的全部模型。不存在的檔案略過，無法解析的檔案只保留內容。
     *
     * @param roots 方塊狀態或模型檔案。
     * @return 用到的檔案。
     */
    fun read(roots: Collection<ResourceLocation>): ModelAssets {
        val definitions = mutableMapOf<ResourceLocation, String>()
        val textures = mutableSetOf<ResourceLocation>()
        val visited = roots.toMutableSet()
        val pending = ArrayDeque(visited)
        while (pending.isNotEmpty()) {
            val file = pending.removeFirst()
            val content = resources.getResource(file).orElse(null)?.let { text(file, it) } ?: continue
            definitions[file] = content
            val json = try {
                JsonParser.parseString(content)
            } catch (_: JsonParseException) {
                continue
            }
            collect(json, onModel = { if (visited.add(it)) pending.addLast(it) }, onTexture = textures::add)
        }
        return ModelAssets(definitions, textures)
    }

    /**
     * 讀取檔案的內容。
     *
     * @param file 檔案位置。
     * @param resource 檔案。
     * @return 內容。檔案損壞時為空白，與正常的內容不同。
     */
    private fun text(file: ResourceLocation, resource: Resource): String = try {
        resource.openAsReader().use { it.readText() }
    } catch (e: IOException) {
        logger.warn("Could not read {} from {} for the theme preview", file, resource.sourcePackId(), e)
        ""
    }

    /**
     * 找出一段內容提到的模型與圖片。
     *
     * @param json 檔案的一部分。
     * @param onModel 收到一個模型檔案。
     * @param onTexture 收到一個圖片檔案。
     */
    private fun collect(json: JsonElement, onModel: (ResourceLocation) -> Unit, onTexture: (ResourceLocation) -> Unit) {
        when (json) {
            is JsonArray -> json.forEach { collect(it, onModel, onTexture) }
            is JsonObject -> json.entrySet().forEach { (key, value) ->
                val text = value.takeIf { it.isJsonPrimitive }?.asString
                when {
                    text != null && key in MODEL_KEYS -> file(text, folder = "models", extension = ".json")?.let(onModel)
                    key == TEXTURES_KEY && value is JsonObject -> value.entrySet().forEach { (_, texture) ->
                        // 以 # 開頭的值指向另一個材質變數，不是檔案。
                        texture.takeIf { it.isJsonPrimitive }?.asString?.let { file(it, folder = "textures", extension = ".png") }?.let(onTexture)
                    }
                    else -> collect(value, onModel, onTexture)
                }
            }
            else -> Unit
        }
    }

    /**
     * 把模型檔案中的名稱換算成檔案位置。
     *
     * @param name 名稱。
     * @param folder 所在的資料夾。
     * @param extension 副檔名。
     * @return 檔案位置。名稱無效時為 null。
     */
    private fun file(name: String, folder: String, extension: String): ResourceLocation? = ResourceLocation.tryParse(name)?.withPath { path -> "$folder/$path$extension" }

    private companion object {
        /** 內容為模型名稱的欄位。 */
        val MODEL_KEYS = setOf("model", "parent")

        /** 列出圖片的欄位。 */
        const val TEXTURES_KEY = "textures"
    }
}
