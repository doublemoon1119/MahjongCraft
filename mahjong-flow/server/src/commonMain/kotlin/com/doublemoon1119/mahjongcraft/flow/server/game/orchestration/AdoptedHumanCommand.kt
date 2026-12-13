package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import kotlin.uuid.Uuid

/**
 * 一次被對局採用的真人玩家命令，見 [HumanCommandObserver]。
 *
 * @property venueId 場地。
 * @property matchId 命令所屬的場次。
 * @property playerId 被採用命令的真人玩家。
 * @property command 被採用的命令。
 * @property source 命令由誰決定。
 */
data class AdoptedHumanCommand(
    val venueId: Uuid,
    val matchId: Uuid,
    val playerId: Uuid,
    val command: GameCommand,
    val source: HumanCommandSource,
)
