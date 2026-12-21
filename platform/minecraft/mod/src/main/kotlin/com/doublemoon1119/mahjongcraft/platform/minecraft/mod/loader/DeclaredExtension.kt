package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader

/**
 * 一個 mod 宣告、尚未載入的擴充。
 *
 * @param T 擴充實作的型別。
 * @property modId 宣告這個擴充的 mod。
 * @property name 宣告的內容，例如類別名稱，用於記錄。
 * @property load 載入類別並取得實例；類別不存在、無法連結或建立失敗時丟出例外。
 */
internal class DeclaredExtension<T : Any>(
    val modId: String,
    val name: String,
    val load: () -> T,
)
