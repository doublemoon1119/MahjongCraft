package com.doublemoon1119.mahjongcraft.rules.riichi.testing

import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.resolution.registerBuiltInPlayerComponents
import com.doublemoon1119.mahjongcraft.logic.tile.component.resolution.registerBuiltInTileComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.registerRiichiDiscardComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.registerRiichiPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.registerRiichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.registerRiichiTileComponents

/**
 * 建立已凍結的組件登記，含內建牌張組件、透明牌與日麻的牌張、玩家、對局與捨牌組件。
 *
 * @return 日麻測試使用的完整組件登記。
 */
fun riichiComponentRegistryForTests(): ComponentRegistry = ComponentRegistryImpl().apply {
    BuiltInComponentOwners.ALL.forEach(::registerOwner)
    registerBuiltInTileComponents(this)
    registerBuiltInPlayerComponents(this)
    registerRiichiTileComponents(this)
    registerRiichiPlayerComponents(this)
    registerRiichiTableComponents(this)
    registerRiichiDiscardComponents(this)
    freeze()
}
