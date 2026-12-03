package com.doublemoon1119.mahjongcraft.flow.server.game.conclusion

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import kotlin.uuid.Uuid

/**
 * 一筆權威寫入掛上的本局收尾待完成流程，在寫入被採用時發出。
 *
 * 用來辨認「這筆寫入自己掛上的那一次」：實例編號在同一場內不重複，再加上局的身分，舊局或舊場的憑據不會對上新的待完成流程。
 *
 * @property venueId 場地。
 * @property matchId 場次。
 * @property roundSerial 局序。
 * @property openingGeneration 開局世代。
 * @property transition 這筆寫入掛上的待完成流程，帶實例編號。
 */
data class RoundConclusionCredential(
    val venueId: Uuid,
    val matchId: Uuid,
    val roundSerial: Int,
    val openingGeneration: Long,
    val transition: PendingGameTransition.Instanced,
) {
    /** 待完成流程的實例編號。 */
    val instance: Long
        get() = transition.instance

    /**
     * [game] 是否仍是發出憑據的同一局，而且仍掛著這一次的待完成流程。
     *
     * @param game 要比對的對局。
     * @return 相符時為 true。
     */
    fun matches(game: Game): Boolean = game.id == venueId &&
        game.matchId == matchId &&
        game.tableState.roundSerial == roundSerial &&
        game.openingGeneration == openingGeneration &&
        game.pendingTransition == transition

    internal companion object {
        /**
         * 為 [game] 目前掛著的待完成流程建立憑據。
         *
         * @param game 已掛上待完成流程的對局。
         * @return 憑據。
         */
        fun of(game: Game): RoundConclusionCredential = RoundConclusionCredential(
            venueId = game.id,
            matchId = game.matchId,
            roundSerial = game.tableState.roundSerial,
            openingGeneration = game.openingGeneration,
            transition = checkNotNull(game.pendingTransition as? PendingGameTransition.Instanced) { "The game has no instanced pending transition" },
        )
    }
}
