package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component

import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.ComponentRegistrar
import com.doublemoon1119.mahjongcraft.logic.component.ComponentRoundTransition
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentLifecycleDefinition
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig

/**
 * 登記國標麻將桌況組件與每局重設的生命週期。
 *
 * @param registry 尚未凍結的組件登記表。
 */
fun registerGuobiaoTableComponents(registry: ComponentRegistrar) {
    registry.register(GuobiaoTableComponents.PENDING_FLOWER_REPLACEMENT)
    registry.registerLifecycle(
        definition = ComponentLifecycleDefinition(
            component = GuobiaoTableComponents.PENDING_FLOWER_REPLACEMENT,
            ownerType = BuiltInComponentOwners.TABLE,
            appliesTo = { _, config -> config is GuobiaoRuleConfig },
            required = false,
            roundTransition = ComponentRoundTransition.RESET,
            initialValue = { null },
        ),
    )
}
