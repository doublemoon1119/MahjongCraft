package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MahjongAnimationSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryReplayArrangement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileRowKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證回放一步分成幾段時依序播放：前一段動完下一段才開始，其他段的牌停在目前這一段開始時的位置。 */
class HistoryReplayStepSequenceTest {
    /** 兩段各打出一張牌：第一段只有第一張在飛，第二張停在手上；第二段第一張停在牌河，第二張接著飛。 */
    @Test
    fun `segments play one after another`() {
        val first = tile(index = 0, region = TileRegion.HAND, placement = HAND, pose = TilePose.UPRIGHT)
        val second = tile(index = 1, region = TileRegion.HAND, placement = OTHER, pose = TilePose.UPRIGHT)
        val firstLanded = tile(index = 0, region = TileRegion.DISCARD, placement = RIVER, pose = TilePose.FACE_UP)
        val secondLanded = tile(index = 1, region = TileRegion.DISCARD, placement = NEXT_RIVER, pose = TilePose.FACE_UP)
        val start = mapOf(0 to first, 1 to second)
        val middle = mapOf(0 to firstLanded, 1 to second)
        val end = mapOf(0 to firstLanded, 1 to secondLanded)
        val segments = listOf(segment(start, middle), segment(middle, end))
        val sequence = HistoryReplayStepSequence(roundNumber = 1, toStep = 4, segments = segments)

        assertEquals(segments.sumOf { it.durationTicks }, sequence.durationTicks)
        assertEquals(setOf(0, 1), sequence.movingTiles)
        assertEquals(setOf(0, 1), sequence.pendingTiles)
        val firstSounds = sequence.advance(segments[0].durationTicks / 2)
        val duringFirst = sequence.samples()
        assertNotEquals(RIVER, duringFirst.getValue(0).placement)
        assertEquals(OTHER, duringFirst.getValue(1).placement)
        val landingSounds = sequence.advance(segments[0].durationTicks / 2 + segments[1].durationTicks / 2)
        val duringSecond = sequence.samples()
        // 第一張已經停在整步結束時的位置，照最後的擺放畫，不另外給樣子。
        assertFalse(0 in duringSecond)
        assertEquals(setOf(1), sequence.pendingTiles)
        assertNotEquals(OTHER, duringSecond.getValue(1).placement)
        assertNotEquals(NEXT_RIVER, duringSecond.getValue(1).placement)
        assertFalse(sequence.finished)
        val lastSounds = sequence.advance(sequence.durationTicks)

        assertTrue(sequence.finished)
        assertEquals(emptySet(), sequence.pendingTiles)
        assertTrue(firstSounds.isEmpty())
        assertEquals(listOf(MahjongAnimationSounds.TILE_DISCARD_LAND), landingSounds.map { it.soundId })
        assertEquals(listOf(MahjongAnimationSounds.TILE_DISCARD_LAND), lastSounds.map { it.soundId })
    }

    /** 目前的擺放是這一段結束時的樣子：打出的牌在這一段一開始就算在牌河，下一段才摸進的牌還在牌牆。 */
    @Test
    fun `the arrangement follows the current segment`() {
        val first = tile(index = 0, region = TileRegion.HAND, placement = HAND, pose = TilePose.UPRIGHT)
        val landed = tile(index = 0, region = TileRegion.DISCARD, placement = RIVER, pose = TilePose.FACE_UP)
        val drawn = tile(index = 1, region = TileRegion.DRAWN, placement = OTHER, pose = TilePose.UPRIGHT)
        val inWall = tile(index = 1, region = TileRegion.WALL, placement = NEXT_RIVER, pose = TilePose.FACE_DOWN)
        val segments = listOf(
            segment(mapOf(0 to first, 1 to inWall), mapOf(0 to landed, 1 to inWall)),
            segment(mapOf(0 to landed, 1 to inWall), mapOf(0 to landed, 1 to drawn)),
        )
        val sequence = HistoryReplayStepSequence(roundNumber = 1, toStep = 2, segments = segments)

        assertEquals(mapOf(0 to landed, 1 to inWall), sequence.arrangement)
        sequence.advance(segments[0].durationTicks + segments[1].durationTicks / 2)
        assertEquals(mapOf(0 to landed, 1 to drawn), sequence.arrangement)
    }

    /** 後面一段才上桌的牌，在前面的段落播放時不畫。 */
    @Test
    fun `a tile that arrives in a later segment stays hidden before it`() {
        val first = tile(index = 0, region = TileRegion.HAND, placement = HAND, pose = TilePose.UPRIGHT)
        val firstLanded = tile(index = 0, region = TileRegion.DISCARD, placement = RIVER, pose = TilePose.FACE_UP)
        val arriving = tile(index = 1, region = TileRegion.HAND, placement = OTHER, pose = TilePose.UPRIGHT)
        val middle = mapOf(0 to firstLanded)
        val sequence = HistoryReplayStepSequence(
            roundNumber = 1,
            toStep = 2,
            segments = listOf(segment(mapOf(0 to first), middle), segment(middle, middle + (1 to arriving))),
        )

        sequence.advance(1.0)

        assertTrue(sequence.samples().getValue(1).invisible)
    }

    /** 只在中間一段出現、整步結束時已經不在桌上的牌：出現的那一段照常畫出，之後的段落不畫。 */
    @Test
    fun `a tile that exists only between segments is drawn in its segment`() {
        val first = tile(index = 0, region = TileRegion.HAND, placement = HAND, pose = TilePose.UPRIGHT)
        val firstLanded = tile(index = 0, region = TileRegion.DISCARD, placement = RIVER, pose = TilePose.FACE_UP)
        val passing = tile(index = 1, region = TileRegion.HAND, placement = OTHER, pose = TilePose.UPRIGHT)
        val firstMoved = tile(index = 0, region = TileRegion.DISCARD, placement = NEXT_RIVER, pose = TilePose.FACE_UP)
        val start = mapOf(0 to first, 1 to passing)
        val middle = mapOf(0 to firstLanded, 1 to passing)
        val end = mapOf(0 to firstMoved)
        val segments = listOf(segment(start, middle), segment(middle, middle), segment(middle, end))
        val sequence = HistoryReplayStepSequence(roundNumber = 1, toStep = 2, segments = segments)

        sequence.advance(segments[0].durationTicks / 2)

        assertEquals(0, sequence.segmentIndex)
        assertEquals(passing, sequence.placements()[1])
        assertEquals(OTHER, sequence.samples().getValue(1).placement)
        sequence.advance(segments[0].durationTicks / 2 + segments[2].durationTicks / 2)
        // 沒有動作的段落略過，段落位置照傳入的清單。
        assertEquals(2, sequence.segmentIndex)
        assertFalse(1 in sequence.placements())
    }

    /** 中途離開、最後又回來的牌，在離開的那一段不畫，即使同一段有別的牌在動。 */
    @Test
    fun `a tile that leaves and returns is hidden while it is away`() {
        val first = tile(index = 0, region = TileRegion.HAND, placement = HAND, pose = TilePose.UPRIGHT)
        val firstLanded = tile(index = 0, region = TileRegion.DISCARD, placement = RIVER, pose = TilePose.FACE_UP)
        val returning = tile(index = 1, region = TileRegion.HAND, placement = OTHER, pose = TilePose.UPRIGHT)
        val start = mapOf(0 to first, 1 to returning)
        val away = mapOf(0 to firstLanded)
        val end = mapOf(0 to firstLanded, 1 to returning)
        val segments = listOf(segment(start, away), segment(away, end))
        val sequence = HistoryReplayStepSequence(roundNumber = 1, toStep = 2, segments = segments)

        sequence.advance(segments[0].durationTicks / 2)

        assertTrue(sequence.samples().getValue(1).invisible)
    }

    /** 只有一段時與單獨播放那一段相同。 */
    @Test
    fun `a single segment plays as is`() {
        val first = tile(index = 0, region = TileRegion.HAND, placement = HAND, pose = TilePose.UPRIGHT)
        val landed = tile(index = 0, region = TileRegion.DISCARD, placement = RIVER, pose = TilePose.FACE_UP)
        val alone = segment(mapOf(0 to first), mapOf(0 to landed))
        val sequence = HistoryReplayStepSequence(roundNumber = 1, toStep = 2, segments = listOf(segment(mapOf(0 to first), mapOf(0 to landed))))

        alone.advance(alone.durationTicks / 3)
        sequence.advance(alone.durationTicks / 3)

        assertEquals(alone.durationTicks, sequence.durationTicks)
        assertEquals(alone.samples(), sequence.samples())
    }

    /** 宣告語音在它的段落開始時播放一次。段落沒有動作時改在下一個有動作的段落開始時播放，後面都沒有時接在最後一段。 */
    @Test
    fun `calls play when their segment starts`() {
        val first = tile(index = 0, region = TileRegion.HAND, placement = HAND, pose = TilePose.UPRIGHT)
        val landed = mapOf(0 to tile(index = 0, region = TileRegion.DISCARD, placement = RIVER, pose = TilePose.FACE_UP))
        val moved = mapOf(0 to tile(index = 0, region = TileRegion.DISCARD, placement = NEXT_RIVER, pose = TilePose.FACE_UP))
        val segments = listOf(segment(mapOf(0 to first), landed), segment(landed, landed), segment(landed, moved), segment(moved, moved))
        val sequence = HistoryReplayStepSequence(
            roundNumber = 1,
            toStep = 2,
            segments = segments,
            calls = mapOf(0 to listOf(call("test:first")), 1 to listOf(call("test:still")), 3 to listOf(call("test:last"))),
        )

        fun calls(ticks: Double): List<String> = sequence.advance(ticks).filter { it.category == HistoryReplaySoundCategory.CALLS }.map { it.soundId }

        assertEquals(listOf("test:first"), calls(1.0))
        assertEquals(emptyList(), calls(1.0))
        assertEquals(listOf("test:still", "test:last"), calls(segments[0].durationTicks))
        assertEquals(emptyList(), calls(sequence.durationTicks))
    }

    /** 宣告的段落是涉及的牌離開手牌的那一段，摸進手牌的那一段不算。沒有牌離開手牌時為第一段。 */
    @Test
    fun `a call belongs to the segment where its tiles leave the hand`() {
        val drawn = tile(index = 0, region = TileRegion.DRAWN, placement = HAND, pose = TilePose.UPRIGHT)
        val setAside = tile(index = 0, region = TileRegion.SET_ASIDE, placement = OTHER, pose = TilePose.FACE_UP)
        val arrangements = listOf(emptyMap(), mapOf(0 to drawn), mapOf(0 to setAside), mapOf(0 to setAside))

        assertEquals(1, HistoryReplayStepSequence.segmentLeavingHand(listOf(0), arrangements))
        assertEquals(0, HistoryReplayStepSequence.segmentLeavingHand(listOf(5), arrangements))
        assertEquals(0, HistoryReplayStepSequence.segmentLeavingHand(emptyList(), arrangements))
    }

    /**
     * 建立一個宣告語音。
     *
     * @param soundId 聲音識別碼。
     * @return 宣告語音。
     */
    private fun call(soundId: String): HistoryReplaySound = HistoryReplaySound(category = HistoryReplaySoundCategory.CALLS, soundId = soundId, volume = 1f, pitch = 1f)

    /**
     * 建立一段動畫。
     *
     * @param before 開始時的擺放。
     * @param after 結束時的擺放。
     * @return 一段動畫。
     */
    private fun segment(before: Map<Int, ArrangedTile>, after: Map<Int, ArrangedTile>): HistoryReplayAnimation = HistoryReplayAnimation(roundNumber = 1, toStep = 2, before = before, after = after, tileSize = MahjongTileSize.BASE)

    /**
     * 建立一張擺好的牌。
     *
     * @param index 局內牌索引。
     * @param region 所在區域。
     * @param placement 位置。
     * @param pose 姿態。
     * @return 擺好的牌。
     */
    private fun tile(index: Int, region: TileRegion, placement: MahjongTileWallPlacement, pose: TilePose): ArrangedTile = ArrangedTile(
        tileId = HistoryReplayArrangement.tileId(index),
        row = TileRowKey(region, PLAYER, null),
        orderInRow = index,
        placement = placement,
        pose = pose,
    )

    /** 測試共用的座位與位置。 */
    private companion object {
        /** 測試玩家的初始座位。 */
        const val SEAT = 0

        /** 手牌中的位置。 */
        val HAND = MahjongTileWallPlacement(0.2, 1.0, 1.4, 0.0f)

        /** 另一張手牌。 */
        val OTHER = MahjongTileWallPlacement(0.3, 1.0, 1.4, 0.0f)

        /** 牌河中的位置。 */
        val RIVER = MahjongTileWallPlacement(0.5, 1.0, 0.8, 0.0f)

        /** 牌河中的下一個位置。 */
        val NEXT_RIVER = MahjongTileWallPlacement(0.6, 1.0, 0.8, 0.0f)

        /** 牌列的主人。 */
        val PLAYER: Uuid = HistoryReplayArrangement.playerId(SEAT)
    }
}
