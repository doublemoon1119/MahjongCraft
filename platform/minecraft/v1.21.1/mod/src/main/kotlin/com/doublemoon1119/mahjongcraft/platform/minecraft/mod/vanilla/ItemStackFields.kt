package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.data.readOrMigrateLegacyField
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.RegisteredEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.stick.MahjongScoringStickItemData
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MahjongTileItemData
import com.mojang.serialization.Codec
import net.minecraft.core.component.DataComponentType
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.Registries
import net.minecraft.nbt.Tag
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData

/** 麻將牌物品保存牌面名稱的資料元件。[registerItemStackFields] 交出的登記完成後可讀取。 */
private lateinit var tileAssetKeyComponent: RegisteredEntry<DataComponentType<String>>

/** 點棒物品保存面額名稱的資料元件。[registerItemStackFields] 交出的登記完成後可讀取。 */
private lateinit var scoringStickDenominationComponent: RegisteredEntry<DataComponentType<String>>

/**
 * 登記物品保存欄位使用的資料元件，ID 為 `mahjongcraft:<欄位名稱>`。
 *
 * @param registrar 寫入登記表的方式。
 */
fun registerItemStackFields(registrar: ModRegistrar) {
    tileAssetKeyComponent = registrar.registerTextComponent(MahjongTileItemData.TILE_KEY)
    scoringStickDenominationComponent = registrar.registerTextComponent(MahjongScoringStickItemData.DENOMINATION_KEY)
}

/**
 * 麻將牌物品保存的牌面名稱。從 1.20.5 之前的版本升級的物品第一次讀取時轉換，見 [readField]。
 *
 * @return 保存的名稱。沒有保存時為 null。
 */
fun ItemStack.storedTileAssetKey(): String? = readField(tileAssetKeyComponent.get(), MahjongTileItemData.TILE_KEY)

/**
 * 把牌面名稱保存到麻將牌物品。
 *
 * @param assetKey 已正規化的牌面名稱。
 */
fun ItemStack.storeTileAssetKey(assetKey: String) {
    set(tileAssetKeyComponent.get(), assetKey)
}

/**
 * 點棒物品保存的面額名稱。從 1.20.5 之前的版本升級的物品第一次讀取時轉換，見 [readField]。
 *
 * @return 保存的名稱。沒有保存時為 null。
 */
fun ItemStack.storedScoringStickDenomination(): String? = readField(scoringStickDenominationComponent.get(), MahjongScoringStickItemData.DENOMINATION_KEY)

/**
 * 把面額名稱保存到點棒物品。
 *
 * @param denomination 面額名稱。
 */
fun ItemStack.storeScoringStickDenomination(denomination: String) {
    set(scoringStickDenominationComponent.get(), denomination)
}

/**
 * 讀取物品自己的文字欄位，沒有值時改用物品 NBT 時代留下的同名舊標籤並搬回自己的欄位，見 [readOrMigrateLegacyField]。
 *
 * - 1.20.5 之前的版本把欄位存在物品 NBT 的最上層。
 * - 不論從哪個舊版本升級，原版轉換器都會在 1.20.5 這一步把不認得的 NBT 原樣搬進 `minecraft:custom_data`，欄位名稱不變。
 * - 刪除舊標籤後 `minecraft:custom_data` 沒有其他內容時一併移除。
 *
 * @param component 自己的資料元件。
 * @param legacyKey 1.20.5 之前的版本存在物品 NBT 的欄位名稱。
 * @return 欄位的文字。都沒有時為 null。
 */
private fun ItemStack.readField(component: DataComponentType<String>, legacyKey: String): String? = readOrMigrateLegacyField(
    current = get(component),
    legacy = {
        get(DataComponents.CUSTOM_DATA)?.copyTag()?.takeIf { it.contains(legacyKey, Tag.TAG_STRING.toInt()) }?.getString(legacyKey)
    },
    migrate = { value ->
        set(component, value)
        CustomData.update(DataComponents.CUSTOM_DATA, this) { it.remove(legacyKey) }
    },
)

/**
 * 登記一個存成文字、會隨存檔保存並同步給用戶端的資料元件。
 *
 * @param path 資料元件 ID 的路徑。
 * @return 登記完成後可讀取資料元件的項目。
 */
private fun ModRegistrar.registerTextComponent(path: String): RegisteredEntry<DataComponentType<String>> = register(
    registry = Registries.DATA_COMPONENT_TYPE,
    id = resourceId(MinecraftModMetadata.MOD_ID, path),
    factory = { DataComponentType.builder<String>().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build() },
)
