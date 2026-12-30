package com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsTotals
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證累計對局數據的查詢只使用目前世界的讀取方式。 */
class PlayerStatisticsQueriesTest {
    /** 沒有開啟的世界時立即以 null 回答；解除舊的讀取方式不影響新的。 */
    @Test
    fun `queries use the installed source only`() {
        val totals = mutableListOf<List<PlayerStatisticsTotals>?>()
        val player = mutableListOf<StatisticsPlayer?>()
        val players = mutableListOf<List<StatisticsPlayer>?>()
        val playerId = Uuid.random()
        val old = FixedSource(isPublic = false)
        val current = FixedSource(isPublic = true)
        val queryAll = {
            PlayerStatisticsQueries.readTotals(playerId, totals::add)
            PlayerStatisticsQueries.readPlayer(playerId, player::add)
            PlayerStatisticsQueries.readPlayers(players::add)
        }

        queryAll()
        PlayerStatisticsQueries.install(old)
        PlayerStatisticsQueries.install(current)
        PlayerStatisticsQueries.clear(old)
        queryAll()
        PlayerStatisticsQueries.clear(current)
        queryAll()

        assertEquals(listOf(null, emptyList(), null), totals)
        assertEquals(listOf(null, true, null), player.map { it?.isPublic })
        assertEquals(listOf(null, listOf(true), null), players.map { answer -> answer?.map { it.isPublic } })
    }

    /** 安裝與解除對 Java 不可見。 */
    @Test
    fun `installing is hidden from Java`() {
        val lifecycle = PlayerStatisticsQueries::class.java.declaredMethods.filter { it.name.startsWith("install") || it.name.startsWith("clear") }

        assertEquals(2, lifecycle.size)
        assertTrue(lifecycle.all { it.isSynthetic })
    }

    /**
     * 立即回答固定內容的讀取方式。
     *
     * @property isPublic 每位玩家的公開設定。
     */
    private class FixedSource(private val isPublic: Boolean) : PlayerStatisticsSource {
        override fun readTotals(playerId: Uuid, callback: PlayerStatisticsTotalsCallback) = callback.onTotals(emptyList())

        override fun readPlayer(playerId: Uuid, callback: StatisticsPlayerCallback) = callback.onPlayer(StatisticsPlayer.create(playerId, isPublic))

        override fun readPlayers(callback: StatisticsPlayersCallback) = callback.onPlayers(listOf(StatisticsPlayer.create(Uuid.random(), isPublic)))
    }
}
