package com.doublemoon1119.mahjongcraft.format.persistence.component

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.ComponentViewPersistenceDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.ComponentViewPersistenceRegistrar
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.tile.component.platform.BuiltInTileComponentViews

/**
 * 登記規則中立內建組件對外值的保存格式。
 *
 * @param registry 尚未凍結的對外值保存登記。
 */
@MahjongCraftPlatformApi
fun registerBuiltInComponentViewPersistence(registry: ComponentViewPersistenceRegistrar) {
    registry.register(
        definition = ComponentViewPersistenceDefinition(
            viewType = BuiltInTileComponentViews.TRANSPARENT,
            serializer = ComponentUnitPersistenceDto.serializer(),
            toDto = { ComponentUnitPersistenceDto },
            toDomain = {},
        ),
    )
}
