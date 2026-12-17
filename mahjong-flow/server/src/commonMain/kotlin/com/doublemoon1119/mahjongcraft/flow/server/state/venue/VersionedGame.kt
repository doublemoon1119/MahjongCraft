package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import kotlin.uuid.Uuid

/**
 * 同一刻讀到的場地對局與它的版本。
 *
 * @property game 場地的對局。沒有對局時為 null。
 * @property version [game] 的版本。
 */
internal data class VersionedGame(val game: Game?, val version: VenueGameVersion) {
    /** 讀取的場地。 */
    val venueId: Uuid get() = version.venueId
}
