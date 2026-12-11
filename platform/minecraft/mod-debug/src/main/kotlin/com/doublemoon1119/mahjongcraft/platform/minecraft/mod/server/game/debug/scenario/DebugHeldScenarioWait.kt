package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import kotlin.uuid.Uuid

/** [DebugGameScenarioLoader.loadHeld] 換上的局面在等發起的玩家做什麼。 */
internal sealed interface DebugHeldScenarioWait {
    /**
     * 等發起的玩家回應別人打出的牌，而且只有發起的玩家能回應。
     *
     * @property reactionId 等待的反應。
     */
    data class DiscardReaction(val reactionId: Uuid) : DebugHeldScenarioWait

    /**
     * 等發起的玩家打牌，發起的玩家手上有剛摸的牌。
     *
     * @property drawnTileId 剛摸的牌。
     */
    data class OwnDiscard(val drawnTileId: Uuid) : DebugHeldScenarioWait
}

/** [DebugGameScenarioLoader.loadHeld] 要求的局面種類，對應 [DebugHeldScenarioWait] 的各種情況。 */
internal enum class DebugHeldScenarioShape {
    /** 見 [DebugHeldScenarioWait.DiscardReaction]。 */
    DISCARD_REACTION,

    /** 見 [DebugHeldScenarioWait.OwnDiscard]。 */
    OWN_DISCARD,
}
