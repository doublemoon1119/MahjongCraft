package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 以表格驗證每種場地、參與權、可見範圍與互動資格組合的身分。 */
class ObserverRoleTest {
    /** 場地。 */
    private val venueId = Uuid.random()

    /** 房主或東家。 */
    private val hostId = Uuid.random()

    /** AI 成員或 AI 南家。 */
    private val aiId = Uuid.random()

    /** 不在場也不是成員的玩家。 */
    private val outsiderId = Uuid.random()

    /**
     * 一列判定。
     *
     * @property observerId 判定的玩家。
     * @property isTracking 是否在可見範圍內。
     * @property isInteracting 是否有互動資格。
     * @property expected 預期身分。
     */
    private data class Row(val observerId: Uuid, val isTracking: Boolean, val isInteracting: Boolean, val expected: ObserverRole)

    /** 依序檢查每一列，失敗時指出是哪一列。 */
    private fun check(venue: Any?, rows: List<Row>) = rows.forEach { row ->
        assertEquals(row.expected, ObserverRole.roleOf(venue, row.observerId, row.isTracking, row.isInteracting), row.toString())
    }

    /** 每一種可見範圍與互動資格的組合都得到同一個身分。 */
    private fun all(observerId: Uuid, expected: ObserverRole): List<Row> = listOf(false, true).flatMap { isTracking ->
        listOf(false, true).map { isInteracting -> Row(observerId, isTracking, isInteracting, expected) }
    }

    @Test
    fun `a game allowing spectators gives spectator only to tracking outsiders`() {
        check(
            venue = testGame(venueId, hostId, secondId = aiId, secondIsAi = true),
            rows = all(hostId, ObserverRole.SEATED) + all(aiId, ObserverRole.NONE) + listOf(
                Row(outsiderId, isTracking = true, isInteracting = false, expected = ObserverRole.SPECTATOR),
                Row(outsiderId, isTracking = true, isInteracting = true, expected = ObserverRole.SPECTATOR),
                Row(outsiderId, isTracking = false, isInteracting = true, expected = ObserverRole.PUBLIC),
                Row(outsiderId, isTracking = false, isInteracting = false, expected = ObserverRole.NONE),
            ),
        )
    }

    @Test
    fun `a game without spectators gives outsiders at most the public role`() {
        val game = testGame(venueId, hostId, secondId = aiId, secondIsAi = true)
        check(
            venue = game.copy(flowConfig = game.flowConfig.copy(spectatingPolicy = SpectatingPolicy.DISABLED)),
            rows = all(hostId, ObserverRole.SEATED) + all(aiId, ObserverRole.NONE) + listOf(
                Row(outsiderId, isTracking = true, isInteracting = false, expected = ObserverRole.PUBLIC),
                Row(outsiderId, isTracking = false, isInteracting = true, expected = ObserverRole.PUBLIC),
                Row(outsiderId, isTracking = false, isInteracting = false, expected = ObserverRole.NONE),
            ),
        )
    }

    @Test
    fun `a room gives members their role and others the public role when they can see it`() {
        check(
            venue = testRoom(venueId, hostId, aiIds = listOf(aiId)),
            rows = all(hostId, ObserverRole.ROOM_MEMBER) + all(aiId, ObserverRole.NONE) + listOf(
                Row(outsiderId, isTracking = true, isInteracting = false, expected = ObserverRole.PUBLIC),
                Row(outsiderId, isTracking = false, isInteracting = true, expected = ObserverRole.PUBLIC),
                Row(outsiderId, isTracking = false, isInteracting = false, expected = ObserverRole.NONE),
            ),
        )
    }

    @Test
    fun `an empty venue is public only to players who can see it`() {
        check(
            venue = null,
            rows = listOf(
                Row(outsiderId, isTracking = true, isInteracting = false, expected = ObserverRole.PUBLIC),
                Row(outsiderId, isTracking = false, isInteracting = true, expected = ObserverRole.PUBLIC),
                Row(outsiderId, isTracking = false, isInteracting = false, expected = ObserverRole.NONE),
            ),
        )
    }
}
