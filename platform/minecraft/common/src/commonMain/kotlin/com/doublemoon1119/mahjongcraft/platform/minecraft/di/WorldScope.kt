package com.doublemoon1119.mahjongcraft.platform.minecraft.di

/**
 * 每次開啟存檔的 Koin scope 的型別鍵。
 *
 * - 伺服器端有狀態的定義寫在各模組的 `scope<WorldScope> { }` 區塊，每次開啟存檔建立一個 scope，關閉存檔時關閉。
 * - 只用來區分 scope 的種類，不保存任何資料，也不含 Minecraft 型別；這次開啟的伺服器由 scope 的來源物件提供。
 */
class WorldScope private constructor()
