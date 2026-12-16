package com.doublemoon1119.mahjongcraft.flow.client.observer

import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomSnapshot

/** 用戶端收到的一張桌子的內容，整份取代先前收到的內容。 */
sealed interface ClientVenueContent {
    /** 看不到這張桌子。 */
    data object Hidden : ClientVenueContent

    /** 看得到這張桌子，而它沒有房間也沒有對局。 */
    data object Vacant : ClientVenueContent

    /**
     * 等待階段的房間。
     *
     * @property room 依觀察者產生的房間快照。
     */
    data class Room(val room: RoomSnapshot) : ClientVenueContent

    /**
     * 進行中的對局。
     *
     * @property view 對局內容。
     */
    data class Game(val view: ClientGameView) : ClientVenueContent
}
