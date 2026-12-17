package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.data

/**
 * 讀取物品自己的欄位，沒有值時改用升級 Minecraft 版本後留下的舊標籤，並把它搬回自己的欄位。
 *
 * - 自己的欄位有值時直接使用，不讀舊標籤。
 * - 自己的欄位沒有值、舊標籤有值時，以 [migrate] 把值寫進自己的欄位並刪除舊標籤；之後讀取同一個物品不再轉換。
 * - 兩者都沒有時為 null。
 *
 * 例如 1.20.5 之前的版本把欄位存在物品 NBT，升級到之後的版本時原版轉換器把它搬進 `minecraft:custom_data`。
 *
 * @param T 欄位的值。
 * @param current 自己欄位目前的值。
 * @param legacy 讀取舊標籤的函式。
 * @param migrate 把舊標籤的值寫進自己的欄位並刪除舊標籤的函式。
 * @return 欄位的值。
 */
internal inline fun <T : Any> readOrMigrateLegacyField(current: T?, legacy: () -> T?, migrate: (T) -> Unit): T? {
    if (current != null) return current
    val old = legacy() ?: return null
    migrate(old)
    return old
}
