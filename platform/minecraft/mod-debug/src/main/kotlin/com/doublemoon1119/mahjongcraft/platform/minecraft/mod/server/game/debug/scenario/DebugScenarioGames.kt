package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.logic.table.TableState

/**
 * 換成 [tableState]，保留其餘對局資料。
 *
 * @param tableState 情境的桌況。
 * @return 新的遊戲。
 */
internal fun Game.withTableState(tableState: TableState): Game = Game(
    tableState = tableState,
    flowConfig = flowConfig,
    matchId = matchId,
    aiPlayerStrategyKeys = aiPlayerStrategyKeys,
    hostId = hostId,
    roomPlayerIds = roomPlayerIds,
    roomAdmission = roomAdmission,
)
