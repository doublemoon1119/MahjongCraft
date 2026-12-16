package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverDecisionPromptProjector
import kotlin.uuid.Uuid

/**
 * 以 [PlayerDecisionPromptFactory] 產生決策提示的投影。
 *
 * @property promptFactory 依對局建立玩家的私人提示。
 */
class MinecraftObserverDecisionPromptProjector(
    private val promptFactory: PlayerDecisionPromptFactory,
) : ObserverDecisionPromptProjector {
    /** 對局正在等的決策就是 [decision] 時產生提示；否則為 null。 */
    override fun project(game: Game, playerId: Uuid, decision: PlayerDecisionIdentity): MinecraftDecisionPrompt? = promptFactory.resolve(game, playerId)
        ?.takeIf { it.decision == decision }
        ?.prompt
        ?.let(::MinecraftDecisionPrompt)
}
