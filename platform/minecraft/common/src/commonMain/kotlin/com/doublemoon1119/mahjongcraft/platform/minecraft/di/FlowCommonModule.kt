package com.doublemoon1119.mahjongcraft.platform.minecraft.di

import com.doublemoon1119.mahjongcraft.flow.common.game.event.platform.GameEventPublicMarkerResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistryImpl
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.TileTypeRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.platform.TileTypeRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RuleDecisionDefaults
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

/**
 * 平台為共用流程組裝的服務與由擴充登記流程初始化的 registry。
 *
 * - 規則模組與牌種 registry 的實作屬於框架無關的 `:mahjong-logic`，在這裡明確建立。
 * - 平台啟動 Koin 後必須先取得這兩個 single，交給 extension bootstrap 完成內建與第三方登記並凍結，
 *   才能解析依賴它們的遊戲流程服務。
 * - network、persistence 與規則流程後續都使用同一個實例。
 * - 規則選擇 resolver registry 也在此建立，讓 client 與 server 的設定呈現和流程使用同一份資料。
 */
val flowCommonModule = module {
    single<MahjongModuleRegistry> { MahjongModuleRegistryImpl() }
    single<TileTypeRegistry> { TileTypeRegistryImpl() }
    single<ComponentRegistry> { ComponentRegistryImpl() }

    single<WinCelebrationCueResolverRegistryImpl>() bind WinCelebrationCueResolverRegistry::class

    single<RuleDecisionResolverRegistry>()
    single<RuleDecisionDefaults> { RuleDecisionDefaults(get<RuleDecisionResolverRegistry>()::findDefaultConfig) }
    single<GameEventPublicMarkerResolverRegistry>()
    single<PlayerStatisticsItemRegistry>()
}
