package com.doublemoon1119.mahjongcraft.flow.common.game.history.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.component.ComponentViewSet
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentProjectionContext
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentReadContext
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.tile.component.resolution.platform.ResolvedTileComponents

/**
 * 以公共讀取情境投影一張牌的特徵，代表牌面可讀時能公開的資料。
 *
 * @param ruleModuleId 產生描述的規則識別碼。
 * @param tableState 產生描述時的同一份桌況。
 * @param registry 特徵投影定義。
 * @return 可以公開的特徵。
 */
@MahjongCraftPlatformApi
fun ResolvedTileComponents.publicViews(ruleModuleId: String, tableState: TableState, registry: ComponentRegistry): ComponentViewSet = registry.project(
    context = ComponentProjectionContext(
        ruleModuleId = ruleModuleId,
        tableState = tableState,
        ownerType = BuiltInComponentOwners.TILE,
        owner = area.tile,
        reader = ComponentReadContext.Public,
    ),
    components = components,
)
