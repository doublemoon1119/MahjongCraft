package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension

/**
 * 已載入的擴充與宣告它的 mod。
 *
 * @param T 擴充實作的型別。
 * @property modId 宣告這個擴充的 mod。
 * @property instance 擴充的實例。
 */
internal class LoadedExtension<out T : Any>(
    val modId: String,
    val instance: T,
)
