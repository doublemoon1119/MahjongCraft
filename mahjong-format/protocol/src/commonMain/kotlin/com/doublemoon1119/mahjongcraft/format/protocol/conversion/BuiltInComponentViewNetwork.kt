package com.doublemoon1119.mahjongcraft.format.protocol.conversion

import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.ComponentViewNetworkRegistrar
import com.doublemoon1119.mahjongcraft.format.protocol.component.ComponentViewNetworkDefinition
import com.doublemoon1119.mahjongcraft.format.protocol.component.platform.TransparentTileViewDto
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.tile.component.platform.BuiltInTileComponentViews
/**
 * 登記規則中立內建組件對外值的網路格式。
 *
 * @param registry 尚未凍結的對外值網路登記。
 */
@MahjongCraftPlatformApi
fun registerBuiltInComponentViewNetworkDtos(registry: ComponentViewNetworkRegistrar) {
    registry.register(
        definition = ComponentViewNetworkDefinition(
            viewType = BuiltInTileComponentViews.TRANSPARENT,
            dtoClass = TransparentTileViewDto::class,
            serializer = TransparentTileViewDto.serializer(),
            toDto = { TransparentTileViewDto },
            toValue = {},
        ),
    )
}
