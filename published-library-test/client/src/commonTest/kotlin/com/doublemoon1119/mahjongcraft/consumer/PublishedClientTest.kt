package com.doublemoon1119.mahjongcraft.consumer

import com.doublemoon1119.mahjongcraft.flow.client.observer.ClientVenueContent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomSnapshot
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.config.GameLength
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.logic.config.ScoreConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 以發布的函式庫使用用戶端流程的型別，包含它引用自其他函式庫的型別。用戶端流程是平台 API，使用者要明確同意。 */
@OptIn(MahjongCraftPlatformApi::class)
class PublishedClientTest {
    /** 等待階段的桌子提供房間快照與其中的規則設定，沒有房間的桌子不提供。 */
    @Test
    fun aVenueWithARoomGivesItsSnapshot() {
        val host = Uuid.random()
        val snapshot = RoomSnapshot(
            id = Uuid.random(),
            hostId = host,
            gameConfig = GameConfig(TestRuleConfig),
            playerIds = listOf(host),
            readyPlayerIds = emptyList(),
            aiPlayerIds = emptyList(),
            canStart = false,
            isHost = true,
            isInRoom = true,
        )

        assertEquals(snapshot, roomOf(ClientVenueContent.Room(snapshot)))
        assertEquals(100, roomOf(ClientVenueContent.Room(snapshot))?.gameConfig?.ruleConfig?.scoreConfig?.initialScore)
        assertNull(roomOf(ClientVenueContent.Vacant))
    }

    /**
     * 取得桌子內容中的房間快照。
     *
     * @param content 桌子的內容。
     * @return 房間快照。不是等待階段的房間時為 null。
     */
    private fun roomOf(content: ClientVenueContent): RoomSnapshot? = (content as? ClientVenueContent.Room)?.room

    /** 只供建立房間設定的規則設定。 */
    private data object TestRuleConfig : MahjongRuleConfig {
        override val initialHandSize: Int = 1
        override val reservedTileCount: Int = 0
        override val scoreConfig: ScoreConfig = object : ScoreConfig {
            override val initialScore: Int = 100
            override val bustThreshold: Int? = null
        }
        override val gameLength: GameLength = object : GameLength {
            override val totalRounds: Int = 1
        }
        override val minimumWinConstraint: Int = 0
        override val minPlayers: Int = 1
        override val maxPlayers: Int = 2
        override val multiRonPolicy: MultiRonPolicy = MultiRonPolicy(RonResolution.ALL_WINNERS, RonResolution.ALL_WINNERS)
        override val revealsClosedKanTiles: Boolean = false
    }
}
