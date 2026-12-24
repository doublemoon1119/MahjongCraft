package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component

import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.ComponentRegistrar
import com.doublemoon1119.mahjongcraft.logic.component.ComponentRoundTransition
import com.doublemoon1119.mahjongcraft.logic.component.ComponentType
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentLifecycleDefinition
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig

/**
 * 登記國標麻將桌況組件與每局重設的生命週期。
 *
 * @param registry 尚未凍結的組件登記表。
 */
fun registerGuobiaoTableComponents(registry: ComponentRegistrar) {
    registry.registerProgress(GuobiaoTableComponents.PENDING_FLOWER_REPLACEMENT)
    registry.registerProgress(GuobiaoTableComponents.OPENING_FLOWER_PROGRESS)
}

/**
 * 登記一項只在流程進行中存在的進度。
 *
 * @param component 桌況組件。
 */
private fun <T : Any> ComponentRegistrar.registerProgress(component: ComponentType<T>) {
    register(component)
    registerLifecycle(
        definition = ComponentLifecycleDefinition(
            component = component,
            ownerType = BuiltInComponentOwners.TABLE,
            appliesTo = { _, config -> config is GuobiaoRuleConfig },
            required = false,
            roundTransition = ComponentRoundTransition.RESET,
            initialValue = { null },
        ),
    )
}
