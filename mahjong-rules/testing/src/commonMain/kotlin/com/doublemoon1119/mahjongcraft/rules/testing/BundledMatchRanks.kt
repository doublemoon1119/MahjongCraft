package com.doublemoon1119.mahjongcraft.rules.testing

import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.history.matchRanks
import kotlin.uuid.Uuid

/**
 * 依內建規則的終局排名算出每位玩家的名次，見 [matchRanks]。
 *
 * @param state 終局桌況，必須使用內建規則的配置。
 * @return 以玩家 UUID 索引的名次。
 */
fun bundledMatchRanks(state: TableState): Map<Uuid, Int> = matchRanks(state, MahjongModuleRegistryImpl().also(::registerBundledRuleModules).getModule(state.config))
