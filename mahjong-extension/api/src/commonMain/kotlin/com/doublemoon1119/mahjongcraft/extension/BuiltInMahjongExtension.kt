package com.doublemoon1119.mahjongcraft.extension

import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.MahjongAiStrategyRegistrar
import com.doublemoon1119.mahjongcraft.ai.registerBuiltInAiStrategies
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceRegistrars
import com.doublemoon1119.mahjongcraft.format.persistence.component.registerBuiltInComponentPersistence
import com.doublemoon1119.mahjongcraft.format.persistence.component.registerBuiltInComponentViewPersistence
import com.doublemoon1119.mahjongcraft.format.persistence.game.registerBuiltInDiscardPilePersistence
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.registerBuiltInComponentViewNetworkDtos
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.ComponentRegistrar
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.MahjongModuleRegistrar
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.TileTypeRegistrar
import com.doublemoon1119.mahjongcraft.logic.base.FlowerTiles
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.resolution.registerBuiltInPlayerComponents
import com.doublemoon1119.mahjongcraft.logic.tile.TileTypeDefinition
import com.doublemoon1119.mahjongcraft.logic.tile.component.resolution.registerBuiltInTileComponents
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/**
 * MahjongCraft 不屬於任何規則的內建整合，所有規則中立的內建登記都寫在這裡。
 *
 * - [MahjongExtensionBootstrap.registerAndFreeze] 一律先登記它，啟動報告將它的登記列為內建來源。
 * - 登記方式與其他 extension 相同，不能覆寫，也不能繞過重複 key 的驗證。
 */
internal class BuiltInMahjongExtension : MahjongExtension {
    override val id: String = MahjongCraftMetadata.id("builtin")

    override fun registerRuleModules(registry: MahjongModuleRegistrar) = Unit

    override fun registerTileTypes(registry: TileTypeRegistrar) {
        FlowerTiles.ALL.forEach { id -> registry.register(TileTypeDefinition(id)) }
    }

    override fun registerNetworkDtos(registries: NetworkDtoRegistrars) {
        registerBuiltInComponentViewNetworkDtos(registries.componentViews)
    }

    override fun registerPersistenceDtos(registries: PersistenceRegistrars) {
        registerBuiltInDiscardPilePersistence(registries.discardPiles)
        registerBuiltInComponentPersistence(registries.components)
        registerBuiltInComponentViewPersistence(registries.componentViews)
    }

    override fun registerComponents(registry: ComponentRegistrar) {
        BuiltInComponentOwners.ALL.forEach(registry::registerOwner)
        registerBuiltInTileComponents(registry)
        registerBuiltInPlayerComponents(registry)
    }

    override fun registerAiStrategies(registry: MahjongAiStrategyRegistrar) {
        registerBuiltInAiStrategies(registry)
    }
}
