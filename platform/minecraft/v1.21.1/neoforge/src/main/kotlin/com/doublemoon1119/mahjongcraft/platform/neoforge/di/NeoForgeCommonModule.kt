package com.doublemoon1119.mahjongcraft.platform.neoforge.di

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.di.modCommonModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.LinkageIsolatingExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.LoaderPlatform
import com.doublemoon1119.mahjongcraft.platform.neoforge.loader.NeoForgeLoaderPlatform
import org.koin.dsl.module

/**
 * NeoForge client 與 server graph 共用的 NeoForge 定義。
 *
 * 在 [modCommonModule] 之外提供 NeoForge 的執行環境資訊、額外隔離 JVM 類別連結錯誤的擴充失敗判斷。
 */
val neoForgeCommonModule = module {
    includes(modCommonModule)
    single<LoaderPlatform> { NeoForgeLoaderPlatform }
    single<ExtensionFailurePolicy> { LinkageIsolatingExtensionFailurePolicy() }
}
