package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.UpdateConfigResult
import kotlinx.coroutines.CancellationException
import kotlin.uuid.Uuid

/**
 * 自動測試等牌桌狀態時，對一次讀到的內容做的判斷，例如等對局回到房間、等開局，或準備牌桌時要不要再準備一次。
 *
 * - 每個判斷只看傳入的內容，同一份內容永遠得到同一個結果。
 * - 條件已不可能成立時回傳失敗並說明原因，不會繼續等。
 */
internal object TableHelperWaits {
    /**
     * 等 [matchId] 這一場回到房間。
     *
     * - 場地是最近一場為它的房間時等到。
     * - 場地是別的場次、最近一場是別場的房間，或什麼都沒有（牌桌已移除）時失敗。
     * - 這一場已經結束卻沒有排定回房時失敗：結束與排定回房在同一次寫入記下，不會只看到前者。
     * - 其他情況（這一場還在進行或在等回房）繼續等。
     *
     * @param venue 讀到的場地。
     * @param matchId 要等的那一場。
     * @return 判斷結果。
     */
    fun matchReturn(venue: VenueSnapshot, matchId: Uuid): AutotestWaitOutcome<Unit> {
        val game = venue.game
        val room = venue.room
        return when {
            room != null && room.lastMatchId == matchId -> AutotestWaitOutcome.Ready(Unit)
            room != null -> AutotestWaitOutcome.Failed("The venue is a room after another match: $venue")
            game == null -> AutotestWaitOutcome.Failed("The venue has no game or room")
            game.matchId != matchId -> AutotestWaitOutcome.Failed("Another match $venue replaced match $matchId")
            game.isMatchOver && !venue.returnPending -> AutotestWaitOutcome.Failed("Match $matchId is over without a pending return: $venue")
            else -> AutotestWaitOutcome.Pending("Waiting for match $matchId to return: $venue")
        }
    }

    /**
     * 等牌桌有可以接受操作的對局，或回到房間。
     *
     * @param venue 讀到的場地。
     * @return 等到時為讀到的場地。場地什麼都沒有，或對局已經結束卻沒有排定回房（見 [matchReturn]）時失敗。
     */
    fun gameOrRoom(venue: VenueSnapshot): AutotestWaitOutcome<VenueSnapshot> = when {
        venue.room != null || venue.readyGame != null -> AutotestWaitOutcome.Ready(venue)
        venue.game == null -> AutotestWaitOutcome.Failed("The venue has no game or room")
        venue.game.isMatchOver && !venue.returnPending -> AutotestWaitOutcome.Failed("The match is over without a pending return: $venue")
        else -> AutotestWaitOutcome.Pending("Waiting for the game to take actions: $venue")
    }

    /**
     * 確認的那一場在準備期間回到房間後，再準備時等牌桌是那一場回來的房間。
     *
     * - 那一場回來的房間算等到；那一場還在牌桌上（仍在回房途中）時繼續等。
     * - 別的場次、別場回來的房間或什麼都沒有都失敗：之後的開局只能從那一場回來的房間開，不改用別的場次。
     *
     * @param venue 讀到的場地。
     * @param matchId 回到房間的那一場。
     * @return 判斷結果。
     */
    fun returnedRoom(venue: VenueSnapshot, matchId: Uuid): AutotestWaitOutcome<VenueSnapshot> = when {
        venue.room?.lastMatchId == matchId -> AutotestWaitOutcome.Ready(venue)
        venue.matchId == matchId -> AutotestWaitOutcome.Pending("Waiting for match $matchId to return: $venue")
        else -> AutotestWaitOutcome.Failed("The table is not the room match $matchId returned to: $venue")
    }

    /**
     * 開局完成後讀一次場地：場地必須是要求的那一場。
     *
     * @param venue 讀到的場地。
     * @param matchId 要求的場次。
     * @return 是那一場時為它；否則失敗並寫出讀到的場地。
     */
    fun startedMatch(venue: VenueSnapshot, matchId: Uuid): AutotestWaitOutcome<Game> {
        val game = venue.game
        return if (game?.matchId == matchId) AutotestWaitOutcome.Ready(game) else AutotestWaitOutcome.Failed("The venue does not hold match $matchId: $venue")
    }

    /**
     * 準備牌桌：先準備一次；確認的那一場在準備期間回到房間時，從那一場回來的房間再準備一次。
     *
     * @param prepare 準備一次，收到上一次準備確認、已回到房間的那一場；第一次為 null。
     * @return 準備的結果。
     */
    suspend fun prepareTwice(prepare: suspend (returnedFrom: Uuid?) -> PreparedGame): PreparationResult = when (val first = prepare(null)) {
        PreparedGame.Ready -> PreparationResult.READY
        PreparedGame.Failed -> PreparationResult.FAILED
        is PreparedGame.Ended -> when (prepare(first.matchId)) {
            PreparedGame.Ready -> PreparationResult.READY_AFTER_RETURN
            PreparedGame.Failed -> PreparationResult.FAILED
            is PreparedGame.Ended -> PreparationResult.ENDED_TWICE
        }
    }

    /**
     * 寫入房間設定，判斷是否照要求套用。
     *
     * @param config 要求的設定。
     * @param write 寫入，回傳寫入後的設定或拒絕的原因。
     * @return 照要求套用時為 null；被拒絕、套用的設定不同或寫入丟出例外時為原因。呼叫端被取消時照樣丟出取消。
     */
    suspend fun settingsWriteFailure(config: GameConfig, write: suspend () -> Outcome<UpdateConfigResult, RoomError>): String? {
        val outcome = try {
            write()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            return "The update failed: $failure"
        }
        return when {
            outcome !is Outcome.Success -> "The update was refused: $outcome"
            outcome.value.room.gameConfig != config -> "The update applied other settings: ${outcome.value.room.gameConfig}"
            else -> null
        }
    }

    /**
     * 等 [matchId] 這一場裡的某個條件時，讀到的場地是否還能等下去。
     *
     * - 場地上已經不是這一場（回到房間、被移除或換成別的場次）時不能。
     * - 這一場已經結束卻沒有排定回房時不能：之後不會再有變化。
     *
     * @param venue 讀到的場地。
     * @param matchId 要等的那一場。
     * @return 還能等時為 null；否則為原因。
     */
    fun matchGoneReason(venue: VenueSnapshot, matchId: Uuid): String? = when {
        venue.matchId != matchId -> "The table no longer has match $matchId: $venue"
        checkNotNull(venue.game).isMatchOver && !venue.returnPending -> "Match $matchId is over without a pending return: $venue"
        else -> null
    }

    /**
     * 等 [matchId] 這一場離開場地，場地上沒有任何對局。
     *
     * - 沒有對局時等到，不論有沒有房間。
     * - 換成別的場次，或這一場已經結束卻沒有排定回房時失敗。
     * - 這一場還在場地上時繼續等。
     *
     * @param venue 讀到的場地。
     * @param matchId 要離開的那一場。
     * @return 判斷結果。
     */
    fun matchDeparture(venue: VenueSnapshot, matchId: Uuid): AutotestWaitOutcome<Unit> {
        val game = venue.game
        return when {
            game == null -> AutotestWaitOutcome.Ready(Unit)
            game.matchId != matchId -> AutotestWaitOutcome.Failed("Another match replaced match $matchId: $venue")
            game.isMatchOver && !venue.returnPending -> AutotestWaitOutcome.Failed("Match $matchId is over without a pending return: $venue")
            else -> AutotestWaitOutcome.Pending("Match $matchId is at the table: $venue")
        }
    }

    /**
     * 準備期間讀到的場地與已確認的那一場相比。
     *
     * @param venue 讀到的場地。
     * @param matchId 已確認的那一場。
     * @return 判斷結果。
     */
    fun preparedMatch(venue: VenueSnapshot, matchId: Uuid): PreparedMatch = when {
        venue.matchId == matchId -> PreparedMatch.Same(checkNotNull(venue.game))
        venue.room?.lastMatchId == matchId -> PreparedMatch.Returned
        else -> PreparedMatch.Replaced("Expected match $matchId, found $venue")
    }

    /** [preparedMatch] 的結果。 */
    sealed interface PreparedMatch {
        /**
         * 仍是那一場。
         *
         * @property game 讀到的對局。
         */
        data class Same(val game: Game) : PreparedMatch

        /** 那一場已經回到房間。 */
        data object Returned : PreparedMatch

        /**
         * 場地已換成別的場次，或什麼都沒有。
         *
         * @property detail 讀到的內容。
         */
        data class Replaced(val detail: String) : PreparedMatch
    }
}

/** 準備一次牌桌的結果。 */
internal sealed interface PreparedGame {
    /** 條件成立。 */
    data object Ready : PreparedGame

    /** 檢查失敗，已記錄。 */
    data object Failed : PreparedGame

    /**
     * 等待期間這一場已回到房間。
     *
     * @property matchId 回到房間的那一場。
     */
    data class Ended(val matchId: Uuid) : PreparedGame
}

/** [TableHelperWaits.prepareTwice] 的結果。 */
internal enum class PreparationResult {
    /** 第一次準備就成立。 */
    READY,

    /** 確認的那一場回到房間，從那個房間再準備一次後成立。 */
    READY_AFTER_RETURN,

    /** 檢查失敗，已記錄。 */
    FAILED,

    /** 再準備的那一場也在準備期間回到房間。 */
    ENDED_TWICE,
}
