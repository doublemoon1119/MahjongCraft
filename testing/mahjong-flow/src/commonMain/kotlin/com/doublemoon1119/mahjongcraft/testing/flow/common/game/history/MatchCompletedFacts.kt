package com.doublemoon1119.mahjongcraft.testing.flow.common.game.history

import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledRuleModules
import kotlin.uuid.Uuid

/**
 * 依規則的終局排名算出每位玩家的名次，從 1 開始，同分時照比較器的順序給不同名次。正常終局提交的名次也這樣算。
 *
 * @param state 終局桌況。
 * @param module 提供終局排名比較器的規則模組。
 * @return 以玩家 UUID 索引的名次。
 */
fun matchRanks(state: TableState, module: MahjongRuleModule<*>): Map<Uuid, Int> = state.players.sortedWith(module.compareForMatchRanking()).mapIndexed { index, player -> player.id to index + 1 }.toMap()

/**
 * 依內建規則的終局排名算出每位玩家的名次，見 [matchRanks]。
 *
 * @param state 終局桌況，必須使用內建規則的配置。
 * @return 以玩家 UUID 索引的名次。
 */
fun bundledMatchRanks(state: TableState): Map<Uuid, Int> = matchRanks(state, MahjongModuleRegistryImpl().apply { registerBundledRuleModules() }.getModule(state.config))
