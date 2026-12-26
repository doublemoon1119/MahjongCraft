package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component

import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.ComponentRegistrar
import com.doublemoon1119.mahjongcraft.logic.component.ComponentRoundTransition
import com.doublemoon1119.mahjongcraft.logic.component.ComponentType
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentLifecycleDefinition
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentProjectionDefinition
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentReadContext
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig

/**
 * 登記香港麻將的桌況與玩家資料。全部在每局開始時清除。
 *
 * 過水只交付本人。其他玩家資料只供規則判斷與結算使用，不交付任何讀取者。
 *
 * @param registry 本次執行尚未凍結的組件登記。
 */
fun registerHongKongComponents(registry: ComponentRegistrar) {
    registry.register(HongKongTableComponents.PENDING_FLOWER)
    registry.registerLifecycle(
        definition = ComponentLifecycleDefinition(
            component = HongKongTableComponents.PENDING_FLOWER,
            ownerType = BuiltInComponentOwners.TABLE,
            appliesTo = { _, config -> config is HongKongRuleConfig },
            required = false,
            roundTransition = ComponentRoundTransition.RESET,
            initialValue = { null },
        ),
    )
    registerPlayerComponent(registry, HongKongPlayerComponents.LIABILITY)
    registerPlayerComponent(registry, HongKongPlayerComponents.PASSED_WINS)
    registerPlayerComponent(registry, HongKongPlayerComponents.PASSED_CLAIMS)
    registerPlayerComponent(registry, HongKongPlayerComponents.PASSED_OPENING_FLOWER_WIN)
    registry.registerView(HongKongPlayerComponentViews.PASSED_WINS)
    registry.registerProjection(
        definition = ComponentProjectionDefinition(
            id = "mahjongcraft:hongkong/projection/passed_wins",
            ownerType = BuiltInComponentOwners.PLAYER,
            component = HongKongPlayerComponents.PASSED_WINS,
            viewType = HongKongPlayerComponentViews.PASSED_WINS,
            appliesTo = { _, config -> config is HongKongRuleConfig },
            project = { context, passedWins -> passedWins.takeIf { (context.reader as? ComponentReadContext.Player)?.playerId == context.owner?.id && context.owner != null } },
        ),
    )
}

/**
 * 登記一項每局清除的玩家資料。
 *
 * @param registry 本次執行尚未凍結的組件登記。
 * @param component 要登記的玩家組件。
 */
private fun <T : Any> registerPlayerComponent(registry: ComponentRegistrar, component: ComponentType<T>) {
    registry.register(component)
    registry.registerLifecycle(
        definition = ComponentLifecycleDefinition<MahjongPlayer, T>(
            component = component,
            ownerType = BuiltInComponentOwners.PLAYER,
            appliesTo = { _, config -> config is HongKongRuleConfig },
            required = false,
            roundTransition = ComponentRoundTransition.RESET,
            initialValue = { null },
        ),
    )
}
