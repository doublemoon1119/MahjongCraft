package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.tileModelAssetPath
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.tileTextureAssetPath
/**
 * 取得牌面貼圖的完整資源 ID。已登記牌種使用其明確資源，其他 key 沿用內建資源路徑。
 *
 * @param assetKey 素材登記使用的穩定 key。
 * @param registry 用來查詢第三方資源映射的 registry。
 * @return 貼圖資源的完整 `namespace:path` ID。
 */
fun tileTextureResourceId(assetKey: String, registry: MinecraftTileAssetRegistry): String = assetKey.normalizedTileAssetKey(registry).let { key ->
    registry.findResources(key)?.textureId ?: "${MinecraftModMetadata.MOD_ID}:${tileTextureAssetPath(key)}"
}

/**
 * 取得牌面模型的完整資源 ID。已登記牌種使用其明確資源，其他 key 沿用內建資源路徑。
 *
 * @param assetKey 素材登記使用的穩定 key。
 * @param registry 用來查詢第三方資源映射的 registry。
 * @return 模型資源的完整 `namespace:path` ID。
 */
fun tileModelResourceId(assetKey: String, registry: MinecraftTileAssetRegistry): String = assetKey.normalizedTileAssetKey(registry).let { key ->
    registry.findResources(key)?.modelId ?: "${MinecraftModMetadata.MOD_ID}:${tileModelAssetPath(key)}"
}
