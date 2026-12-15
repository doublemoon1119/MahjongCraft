package com.doublemoon1119.mahjongcraft.platform.minecraft.di

import com.doublemoon1119.mahjongcraft.format.protocol.rule.internal.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.rule.internal.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.rule.internal.NetworkJson
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

/**
 * 平台為 `:mahjong-format-protocol` 組裝的註冊表與網路格式定義。
 *
 * [NetworkJson] 與擴充功能初始化流程使用相同的 [NetworkDtoRegistries]。
 */
val networkDtoModule = module {
    single<NetworkJson>()

    single<DefaultNetworkDtoRegistries>() bind NetworkDtoRegistries::class
}
