package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayIdentityDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.WindDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.MatchRoundPhaseDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.MatchRoundPositionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseReplayState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseStatus
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame

/** 驗證牌面還沒載入時沿用同一局最近一次的牌面。 */
class HistoryReplayLatestStateTest {
    /** 剛開啟時沒有牌面。之後換步還沒載入時沿用上一步，載入後換成新的。 */
    @Test
    fun `a step without a state keeps the previous one`() {
        val latest = HistoryReplayLatestState()
        val first = state()
        val second = state()

        assertNull(latest.update(replay(roundNumber = 1, step = 0, state = null)))
        assertSame(first, latest.update(replay(roundNumber = 1, step = 0, state = first)))
        assertSame(first, latest.update(replay(roundNumber = 1, step = 1, state = null)))
        assertSame(second, latest.update(replay(roundNumber = 1, step = 1, state = second)))
    }

    /** 每一局的座位風不同，換局或離開回放後不沿用前一局的牌面。 */
    @Test
    fun `another round does not keep the state`() {
        val latest = HistoryReplayLatestState()
        latest.update(replay(roundNumber = 1, step = 0, state = state()))

        assertNull(latest.update(replay(roundNumber = 2, step = 0, state = null)))
        latest.update(replay(roundNumber = 2, step = 0, state = state()))
        assertNull(latest.update(null))
    }

    /**
     * 建立一個回放位置。
     *
     * @param roundNumber 局序號。
     * @param step 步數。
     * @param state 這一步的牌面。還沒載入時為 null。
     * @return 回放位置。
     */
    private fun replay(roundNumber: Int, step: Int, state: HistoryRoundStateDto?): HistoryBrowseReplayState = HistoryBrowseReplayState(
        roundNumber = roundNumber,
        step = step,
        stepCount = null,
        state = state,
        status = HistoryBrowseStatus.Loading,
        eventPages = emptyList(),
        eventsStatus = HistoryBrowseStatus.Loading,
        aheadStatus = HistoryBrowseStatus.Loading,
    )

    /**
     * 建立一份最小牌面。這裡只比對是不是同一份，不看內容。
     *
     * @return 牌面。
     */
    private fun state(): HistoryRoundStateDto = HistoryRoundStateDto(
        identity = HistoryReplayIdentityDto(matchId = "00000000-0000-0000-0000-000000000001", venueId = "00000000-0000-0000-0000-000000000002", players = emptyList()),
        roundNumber = 1,
        position = HistoryReplayBuffer.positionOf(0),
        tileCatalog = emptyList(),
        players = emptyList(),
        wallTiles = emptyList(),
        reservedTiles = emptyList(),
        currentPlayerSeat = 0,
        dealerSeat = 0,
        prevalentWind = WindDto.EAST,
        roundPosition = MatchRoundPositionDto(0, WindDto.EAST, 1, MatchRoundPhaseDto.REGULAR),
        comboCount = 0,
        finishedPlayerSeats = emptySet(),
        hasPendingReaction = false,
        hasPendingRobbingReaction = false,
        outcome = null,
        wallPlacements = null,
        discardOrder = emptyList(),
        tilePoses = emptyMap(),
        presentationNotes = null,
    )
}
