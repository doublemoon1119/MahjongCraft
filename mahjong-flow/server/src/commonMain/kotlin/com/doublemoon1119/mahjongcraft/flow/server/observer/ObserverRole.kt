package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import kotlin.uuid.Uuid

/**
 * 一位玩家相對於一個場地的身分，決定他收不收得到這個場地的內容。
 *
 * 每次送出前依當下的權威狀態與可見範圍重新判定，不事先登記。
 */
enum class ObserverRole {
    /** 目前對局的在場真人，不論是否在可見範圍內。 */
    SEATED,

    /** 目前房間的真人成員，不論是否在可見範圍內。 */
    ROOM_MEMBER,

    /** 在可見範圍內、不在場，且目前對局允許旁觀。 */
    SPECTATOR,

    /** 在可見範圍內或有互動資格的其他情況，包括沒有房間也沒有對局的場地。 */
    PUBLIC,

    /** 以上皆非，收不到這個場地的任何內容。 */
    NONE,
    ;

    /** [roleOf] 所在的伴生物件。 */
    companion object {
        /**
         * 判定 [observerId] 相對於場地的身分。
         *
         * - 場地參與名單中的 AI 一律為 [NONE]：AI 沒有客戶端連線，任何連線都不能借用 AI 的識別碼取得參與者本人的內容。
         * - 對局：在場真人為 [SEATED]；其他人在可見範圍內時依旁觀政策為 [SPECTATOR] 或 [PUBLIC]，只有互動資格時為 [PUBLIC]。
         * - 房間：真人成員為 [ROOM_MEMBER]；其他人在可見範圍內或有互動資格時為 [PUBLIC]。
         * - 沒有房間也沒有對局：在可見範圍內或有互動資格時為 [PUBLIC]。
         *
         * @param venue 場地目前的權威對局或房間。兩者都不存在時為 `null`。
         * @param observerId 要判定的玩家。
         * @param isTracking 玩家是否在這個場地的可見範圍內。
         * @param isInteracting 玩家是否有這個場地的互動資格。
         * @return 玩家目前的身分。
         */
        fun roleOf(venue: Any?, observerId: Uuid, isTracking: Boolean, isInteracting: Boolean): ObserverRole = when (venue) {
            is Game -> when {
                venue.isAi(observerId) -> NONE
                observerId in venue.humanPlayerIds -> SEATED
                isTracking && venue.flowConfig.spectatingPolicy == SpectatingPolicy.ENABLED -> SPECTATOR
                isTracking || isInteracting -> PUBLIC
                else -> NONE
            }
            is Room -> when {
                venue.isAi(observerId) -> NONE
                observerId in venue.humanPlayerIds -> ROOM_MEMBER
                isTracking || isInteracting -> PUBLIC
                else -> NONE
            }
            else -> if (isTracking || isInteracting) PUBLIC else NONE
        }
    }
}
