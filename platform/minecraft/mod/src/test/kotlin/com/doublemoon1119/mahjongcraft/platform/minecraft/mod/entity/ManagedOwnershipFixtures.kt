package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.uuid.Uuid

/** 擁有者判斷測試共用的對局、房間與權威狀態。 */
internal object ManagedOwnershipFixtures {
    /**
     * 建立一場對局；每次呼叫都是新的場地與場次。
     *
     * @return 對局。
     */
    fun game(): Game = Game(
        tableState = FakeRiichiTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(seatWind = Wind.EAST), FakeMahjongPlayerFactory.create(seatWind = Wind.SOUTH)),
            config = RiichiRuleConfig(),
        ),
        flowConfig = GameFlowConfig(),
        matchSeed = testMatchSeed(0),
    )

    /**
     * 建立一個房間。
     *
     * @return 房間。
     */
    fun room(): Room {
        val hostId = Uuid.random()
        return Room(id = Uuid.random(), hostId = hostId, gameConfig = GameConfig(RiichiRuleConfig()), playerIds = listOf(hostId))
    }

    /**
     * 建立只含指定對局與房間的權威狀態。
     *
     * @param game 場地上的對局；沒有時為 null。
     * @param room 場地上的房間；沒有時為 null。
     * @return 權威狀態。
     */
    fun snapshot(game: Game? = null, room: Room? = null): AuthoritativeStateSnapshot = AuthoritativeStateSnapshot(
        rooms = listOfNotNull(room).associateBy { it.id },
        games = listOfNotNull(game).associateBy { it.id },
    )
}
