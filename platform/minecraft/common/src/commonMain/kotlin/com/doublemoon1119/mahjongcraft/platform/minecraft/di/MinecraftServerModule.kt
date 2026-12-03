package com.doublemoon1119.mahjongcraft.platform.minecraft.di

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigTomlCodec
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

/**
 * Minecraft loader 與版本無關的 server-side Koin 定義。
 *
 * - 這裡只放設定的 TOML 編解碼，它不保存資料。
 * - 設定狀態、缺席設定與牌桌位置索引屬於每次開啟的存檔，寫在 mod 模組的存檔 scope 區塊。
 * - 這些服務只由 server graph 管理，避免 client graph 建立伺服器狀態。
 */
val minecraftServerModule = module {
    single<MinecraftServerConfigTomlCodec>()
}
