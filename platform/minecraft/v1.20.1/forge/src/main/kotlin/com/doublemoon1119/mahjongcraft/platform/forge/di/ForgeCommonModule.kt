package com.doublemoon1119.mahjongcraft.platform.forge.di

import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.platform.forge.loader.ForgeLoaderPlatform
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.di.modCommonModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.LinkageIsolatingExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.LoaderPlatform
import org.koin.dsl.module

/**
 * Forge client 與 server graph 共用的 Forge 定義。
 *
 * 在 [modCommonModule] 之外提供 Forge Mod Loader 的執行環境資訊、額外隔離 JVM 類別連結錯誤的擴充失敗判斷。
 */
val forgeCommonModule = module {
    includes(modCommonModule)
    single<LoaderPlatform> { ForgeLoaderPlatform }
    single<ExtensionFailurePolicy> { LinkageIsolatingExtensionFailurePolicy() }
}
