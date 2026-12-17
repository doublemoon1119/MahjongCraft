package com.doublemoon1119.mahjongcraft.logic.base

import com.doublemoon1119.mahjongcraft.logic.component.ComponentOwnerType

/** 單張牌的組件對象。牌值本身帶的特性屬於牌組，不一定登記生命週期。 */
internal val TILE_COMPONENT_OWNER = ComponentOwnerType("mahjongcraft:component_owner/tile", IdentifiedTile::class, requiresLifecycle = false)

/** 一組副露的組件對象。 */
internal val MELD_COMPONENT_OWNER = ComponentOwnerType("mahjongcraft:component_owner/meld", Meld::class)
