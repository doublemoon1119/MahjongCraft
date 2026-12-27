package com.doublemoon1119.mahjongcraft.platform.minecraft.room

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatorHandVisibility
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationDefinition

/**
 * 建立換成另一條規則後的設定：規則設定用新規則的預設值，保留一般流程設定。
 *
 * @receiver 各規則的設定呈現定義。
 * @param next 要換成的規則。
 * @param current 換規則前的設定。
 * @return 換規則後的設定。
 */
fun GameConfigPresentationRegistry.switchRule(next: GameConfigPresentationDefinition, current: GameConfig): GameConfig {
    val ruleConfig = next.defaultRuleConfig()
    return current.copy(
        ruleConfig = ruleConfig,
        flowConfig = defaultFlowConfig(
            ruleModuleId = next.ruleModuleId,
            ruleConfig = ruleConfig,
            current = current.flowConfig,
        ),
    )
}

/**
 * 建立規則的預設設定，保留目前的玩法。一般流程設定也回到預設值。
 *
 * @receiver 各規則的設定呈現定義。
 * @param definition 規則的設定呈現定義。
 * @param current 目前的設定，用來取得要保留的玩法。
 * @return 重設後的設定。
 */
fun GameConfigPresentationRegistry.resetRule(definition: GameConfigPresentationDefinition, current: GameConfig): GameConfig = GameConfigVariantResolver.apply(
    definition = definition,
    config = switchRule(definition, GameConfig(ruleConfig = definition.defaultRuleConfig())),
    variantId = GameConfigVariantResolver.current(definition, current).id,
).withConsistentSpectatorVisibility()

/**
 * 關閉旁觀時一併隱藏旁觀者看到的手牌，避免兩個設定互相矛盾。
 *
 * @receiver 要整理的設定。
 * @return 整理後的設定。開放旁觀時保持不變。
 */
fun GameConfig.withConsistentSpectatorVisibility(): GameConfig = if (flowConfig.spectatingPolicy == SpectatingPolicy.DISABLED) {
    copy(flowConfig = flowConfig.copy(spectatorHandVisibility = SpectatorHandVisibility.HIDDEN))
} else {
    this
}
