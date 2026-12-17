package com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.GameEventPublicMarkerResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.common.game.event.platform.GameEventProjector
import com.doublemoon1119.mahjongcraft.flow.common.game.event.platform.GameEventPublicMarkerResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.achievement.GameAchievementDetector
import com.doublemoon1119.mahjongcraft.platform.minecraft.achievement.PlayerAchievements
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.server.RiichiGameEventPublicMarkerResolver
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules

/**
 * 將以事實描述的測試 fixture 投影成事件批次，讓判定測試驗證正式事件路徑。
 *
 * 這個 helper 只存在測試 source set，production 不保留從事實直接判定成果的入口。
 */
internal fun GameAchievementDetector.detect(facts: CommittedGameFacts): List<PlayerAchievements> {
    val modules = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
    val markers = GameEventPublicMarkerResolverRegistry().apply {
        register(GameEventPublicMarkerResolverDefinition(RiichiRuleModuleIds.RIICHI, RiichiGameEventPublicMarkerResolver))
        register(GameEventPublicMarkerResolverDefinition(RiichiRuleModuleIds.THREE_PLAYER, RiichiGameEventPublicMarkerResolver))
    }
    val batch = GameEventProjector(modules, markerResolvers = markers).projectBatch(facts) ?: return emptyList()
    return detect(batch)
}
