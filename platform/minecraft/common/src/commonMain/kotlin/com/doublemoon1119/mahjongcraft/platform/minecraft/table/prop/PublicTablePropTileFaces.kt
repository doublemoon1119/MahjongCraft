package com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop

import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileReadContext
import com.doublemoon1119.mahjongcraft.logic.tile.component.resolution.platform.resolveTileComponents
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropTileFaces

/**
 * 以不代表任何玩家的公共讀取者查詢牌張公開牌面，供桌上物件展示。只在第一次查詢時解析桌況。
 *
 * @param state 描述桌上物件時的桌況。
 * @param module 這場對局的規則模組。
 * @param componentRegistry 解析牌張組件的登記表。
 * @return 牌張識別碼到公開牌面的查詢。還沒公開的牌為 null。
 */
fun publicTablePropTileFaces(state: TableState, module: MahjongRuleModule<*>, componentRegistry: ComponentRegistry): TablePropTileFaces {
    val resolved by lazy { module.resolveTileComponents(state, componentRegistry).associateBy { it.area.tile.id } }
    return TablePropTileFaces { tileId -> resolved[tileId]?.faceViewFor(TileReadContext.Public(), module.id, state, componentRegistry) }
}
