package com.doublemoon1119.mahjongcraft.flow.server.game.conclusion

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueGameVersion
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import kotlin.uuid.Uuid

/**
 * 一筆權威寫入掛上的本局收尾待完成流程，在寫入被採用時發出。
 *
 * 用來辨認「這筆寫入自己掛上的那一次」：實例編號在同一場內不重複，再加上局的身分與載入代數，舊局、舊場或讀檔之前的憑據不會對上
 * 新的待完成流程。讀檔還原同一場、同一局、同一個實例時，載入代數不同，舊工作的憑據不會對上還原的待完成流程。
 *
 * @property venueId 場地。
 * @property matchId 場次。
 * @property roundSerial 局序。
 * @property openingGeneration 開局世代。
 * @property loadGeneration 採用這筆寫入時權威狀態的載入代數，見 [VenueGameVersion.loadGeneration]。
 * @property transition 這筆寫入掛上的待完成流程，帶實例編號。
 */
data class RoundConclusionCredential(
    val venueId: Uuid,
    val matchId: Uuid,
    val roundSerial: Int,
    val openingGeneration: Long,
    val loadGeneration: Long,
    val transition: PendingGameTransition.Instanced,
) {
    /** 待完成流程的實例編號。 */
    val instance: Long
        get() = transition.instance

    /**
     * [read] 是否仍是發出憑據的同一次載入、同一局，而且仍掛著這一次的待完成流程。
     *
     * @param read 同一刻讀到的對局與版本。
     * @return 相符時為 true。
     */
    internal fun matches(read: VersionedGame): Boolean {
        val game = read.game ?: return false
        return isHeldBy(game, read.version.loadGeneration)
    }

    /**
     * [game] 是否屬於發出憑據的同一次載入、同一局，而且仍掛著這一次的待完成流程。
     *
     * @param game 讀到的對局。
     * @param loadGeneration 讀到 [game] 時權威狀態的載入代數。在交易內為 [GameRepository.loadGeneration]。
     * @return 相符時為 true。
     */
    internal fun isHeldBy(game: Game, loadGeneration: Long): Boolean = loadGeneration == this.loadGeneration &&
        game.id == venueId &&
        game.matchId == matchId &&
        game.tableState.roundSerial == roundSerial &&
        game.openingGeneration == openingGeneration &&
        game.pendingTransition == transition

    internal companion object {
        /**
         * 為 [game] 目前掛著的待完成流程建立憑據。
         *
         * @param game 已掛上待完成流程的對局。
         * @param loadGeneration 採用時權威狀態的載入代數。
         * @return 憑據。
         */
        fun of(game: Game, loadGeneration: Long): RoundConclusionCredential = RoundConclusionCredential(
            venueId = game.id,
            matchId = game.matchId,
            roundSerial = game.tableState.roundSerial,
            openingGeneration = game.openingGeneration,
            loadGeneration = loadGeneration,
            transition = checkNotNull(game.pendingTransition as? PendingGameTransition.Instanced) { "The game has no instanced pending transition" },
        )
    }
}
