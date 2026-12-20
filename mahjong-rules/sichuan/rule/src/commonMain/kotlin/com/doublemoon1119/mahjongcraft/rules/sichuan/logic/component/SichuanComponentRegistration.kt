package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component

import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.ComponentRegistrar
import com.doublemoon1119.mahjongcraft.logic.component.ComponentRoundTransition
import com.doublemoon1119.mahjongcraft.logic.component.ComponentType
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentLifecycleDefinition
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentProjectionDefinition
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentReadContext
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig

/**
 * 登記四川麻將的玩家與桌況組件，全部每局重設。
 *
 * 定缺對所有讀取者公開，放過和牌的番數只交付本人。槓錢紀錄與下一局莊家只供規則判斷與結算使用。
 *
 * @param registry 本次執行尚未凍結的組件登記。
 */
fun registerSichuanComponents(registry: ComponentRegistrar) {
    registry.register(SichuanPlayerComponents.VOID_SUIT)
    registry.registerView(SichuanPlayerComponentViews.VOID_SUIT)
    registry.registerLifecycle(resetEachRound(SichuanPlayerComponents.VOID_SUIT))
    registry.registerProjection(
        definition = ComponentProjectionDefinition(
            id = "mahjongcraft:sichuan/projection/void_suit",
            ownerType = BuiltInComponentOwners.PLAYER,
            component = SichuanPlayerComponents.VOID_SUIT,
            viewType = SichuanPlayerComponentViews.VOID_SUIT,
            appliesTo = { _, config -> config is SichuanRuleConfig },
            project = { _, value -> value },
        ),
    )
    registry.register(SichuanPlayerComponents.PASSED_WIN_FAN)
    registry.registerView(SichuanPlayerComponentViews.PASSED_WIN_FAN)
    registry.registerLifecycle(resetEachRound(SichuanPlayerComponents.PASSED_WIN_FAN))
    registry.registerProjection(
        definition = ComponentProjectionDefinition(
            id = "mahjongcraft:sichuan/projection/passed_win_fan",
            ownerType = BuiltInComponentOwners.PLAYER,
            component = SichuanPlayerComponents.PASSED_WIN_FAN,
            viewType = SichuanPlayerComponentViews.PASSED_WIN_FAN,
            appliesTo = { _, config -> config is SichuanRuleConfig },
            project = { context, value ->
                val owner = context.owner
                value.takeIf { owner != null && (context.reader as? ComponentReadContext.Player)?.playerId == owner.id }
            },
        ),
    )
    registry.register(SichuanTableComponents.KAN_PAYMENTS)
    registry.registerLifecycle(resetEachRoundOnTable(SichuanTableComponents.KAN_PAYMENTS))
    registry.register(SichuanTableComponents.NEXT_DEALER)
    registry.registerLifecycle(resetEachRoundOnTable(SichuanTableComponents.NEXT_DEALER))
}

/**
 * 建立只適用四川麻將、每局重設為未設定的桌況組件生命週期。
 *
 * @param component 要登記的桌況組件。
 * @return 生命週期定義。
 */
private fun <T : Any> resetEachRoundOnTable(component: ComponentType<T>): ComponentLifecycleDefinition<TableState, T> = ComponentLifecycleDefinition(
    component = component,
    ownerType = BuiltInComponentOwners.TABLE,
    appliesTo = { _, config -> config is SichuanRuleConfig },
    required = false,
    roundTransition = ComponentRoundTransition.RESET,
    initialValue = { null },
)

/**
 * 建立只適用四川麻將、每局重設為未設定的玩家組件生命週期。
 *
 * @param component 要登記的玩家組件。
 * @return 生命週期定義。
 */
private fun <T : Any> resetEachRound(component: ComponentType<T>): ComponentLifecycleDefinition<MahjongPlayer, T> = ComponentLifecycleDefinition(
    component = component,
    ownerType = BuiltInComponentOwners.PLAYER,
    appliesTo = { _, config -> config is SichuanRuleConfig },
    required = false,
    roundTransition = ComponentRoundTransition.RESET,
    initialValue = { null },
)
