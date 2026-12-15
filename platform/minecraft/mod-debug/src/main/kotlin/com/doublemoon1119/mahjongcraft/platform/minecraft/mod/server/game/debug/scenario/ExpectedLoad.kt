package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import kotlin.uuid.Uuid

/**
 * 恢復載入要換掉的對局，見 [DebugGameScenarioLoader.loadExpecting]。
 *
 * @property matchId 要換掉的場次。
 * @property loadSerial 受理時牌桌已採用的情境換上次數，見 [DebugGameScenarioLoader.loadSerial]。
 */
internal data class ExpectedLoad(val matchId: Uuid, val loadSerial: Long)
