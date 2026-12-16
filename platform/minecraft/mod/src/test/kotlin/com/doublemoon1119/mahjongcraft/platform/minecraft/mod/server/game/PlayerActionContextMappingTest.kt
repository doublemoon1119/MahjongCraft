package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ExtensionGameActionCommandFactoryRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameActionCommandMapper
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContext
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.PendingRobbingReaction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action.toTurnStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.GameTurnStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** Minecraft 平台玩家操作情境映射的單元測試。 */
class PlayerActionContextMappingTest {
    /** 待測的共用動作命令 mapper。 */
    private val commandMapper = GameActionCommandMapper(ExtensionGameActionCommandFactoryRegistry())

    /** 驗證搶槓與捨牌反應使用各自的回應命令信封。 */
    @Test
    fun `test reaction contexts wrap action in matching command`() {
        val playerId = Uuid.random()
        val tile = IdentifiedTile(Uuid.random(), Tile.Honor.White)
        val kanContext = PlayerActionContext.RobbingReaction(
            playerId = playerId,
            pending = PendingRobbingReaction(
                declarerId = Uuid.random(),
                declaredAction = GameAction.Kan(GameAction.KanType.ADDED_KAN, tile.id, emptyList()),
                robbedTile = tile,
                eligiblePlayerIds = setOf(playerId),
                id = Uuid.random(),
            ),
        )
        val discardContext = PlayerActionContext.DiscardReaction(
            playerId = playerId,
            pending = PendingReaction(Uuid.random(), tile.id, setOf(playerId), ronPlayerIds = setOf(playerId), id = Uuid.random()),
        )

        assertEquals(GameCommand.RespondToRobbing(GameAction.Pass, kanContext.pending.id), commandMapper.toCommand(kanContext, GameAction.Pass))
        assertEquals(
            expected = GameCommand.RespondToDiscard(GameAction.Pass, discardContext.pending.id),
            actual = commandMapper.toCommand(discardContext, GameAction.Pass),
        )
    }

    /** 驗證自己回合只接受可映射的額外合法動作。 */
    @Test
    fun `test own turn context maps supported action only`() {
        val context = PlayerActionContext.OwnTurn(Uuid.random())

        assertEquals(GameCommand.Tsumo, commandMapper.toCommand(context, GameAction.Tsumo))
        assertNull(commandMapper.toCommand(context, GameAction.Pass))
    }

    /** 驗證三種操作情境及無情境對應到正確的手牌顯示狀態。 */
    @Test
    fun `test contexts map to turn status`() {
        val playerId = Uuid.random()
        val tile = IdentifiedTile(Uuid.random(), Tile.Honor.White)
        val kanContext = PlayerActionContext.RobbingReaction(
            playerId = playerId,
            pending = PendingRobbingReaction(
                declarerId = Uuid.random(),
                declaredAction = GameAction.Kan(GameAction.KanType.ADDED_KAN, tile.id, emptyList()),
                robbedTile = tile,
                eligiblePlayerIds = setOf(playerId),
                id = Uuid.random(),
            ),
        )
        val discardContext = PlayerActionContext.DiscardReaction(
            playerId = playerId,
            pending = PendingReaction(Uuid.random(), tile.id, setOf(playerId), ronPlayerIds = setOf(playerId), id = Uuid.random()),
        )

        assertEquals(GameTurnStatus.AWAITING_RESPONSE, kanContext.toTurnStatus())
        assertEquals(GameTurnStatus.AWAITING_RESPONSE, discardContext.toTurnStatus())
        assertEquals(GameTurnStatus.OWN_TURN, PlayerActionContext.OwnTurn(playerId).toTurnStatus())
        assertEquals(GameTurnStatus.WAITING, null.toTurnStatus())
    }
}
