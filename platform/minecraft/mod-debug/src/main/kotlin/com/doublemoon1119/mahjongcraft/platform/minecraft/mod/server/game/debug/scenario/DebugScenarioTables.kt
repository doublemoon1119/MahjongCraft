package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import kotlin.uuid.Uuid

/**
 * 讓 [invokerId] 從活牌最前端摸一張牌，成為輪到行動的玩家，階段為等行動。
 *
 * @param invokerId 呼叫者。
 * @return 輪到呼叫者行動的桌況。
 */
internal fun TableState.withInvokerToAct(invokerId: Uuid): TableState {
    val invokerIndex = seatOf(invokerId)
    val draw = tileWall.draw()
    val drawn = requireNotNull(draw.tile) { "The live wall is empty" }
    return copy(
        players = players.mapIndexed { index, player ->
            if (index == invokerIndex) player.copy(hand = player.hand.copy(lastDrawn = drawn)) else player
        },
        tileWall = draw.wall,
        physicalWallLayout = physicalWallLayout?.retainOnly((draw.wall.getAllTiles() + reservedWallTiles).mapTo(mutableSetOf()) { it.id }),
        currentPlayerIndex = invokerIndex,
        turnPhase = TurnPhase.AwaitingAction,
    )
}

/**
 * 取得玩家的座位索引。
 *
 * @param playerId 玩家識別碼。
 * @return 座位索引。
 * @throws IllegalArgumentException 玩家不在桌上時拋出。
 */
internal fun TableState.seatOf(playerId: Uuid): Int = players.indexOfFirst { it.id == playerId }.also { index ->
    require(index >= 0) { "Invoking player does not belong to the game" }
}

/**
 * 取得座位的全部手牌，包含摸牌位。座位索引超過人數時繞回。
 *
 * @param seatIndex 座位索引。
 * @return 該座位的手牌。
 */
internal fun TableState.handTilesOf(seatIndex: Int): List<IdentifiedTile> {
    val hand = players[seatIndex % players.size].hand
    return hand.tiles + listOfNotNull(hand.lastDrawn)
}

/**
 * 把指定牌面放到指定牌張，與目前持有那個牌面、尚未指定的牌張交換牌面。牌張識別碼與位置不變。
 *
 * @param assignments 牌張與要放上的牌面，依序處理。
 * @return 交換牌面後的桌況。
 * @throws IllegalArgumentException 同一張牌指定兩次，或找不到可交換的牌面時拋出。
 */
internal fun TableState.withFaces(assignments: List<Pair<Uuid, Tile>>): TableState {
    require(assignments.map { it.first }.distinct().size == assignments.size) { "Each tile may receive one face" }
    val allTiles = buildList {
        players.forEach { player ->
            addAll(player.hand.tiles)
            player.hand.lastDrawn?.let(::add)
        }
        addAll(tileWall.getAllTiles())
        addAll(reservedWallTiles)
    }
    val faces = allTiles.associateTo(mutableMapOf()) { it.id to it.tile }
    val assigned = mutableSetOf<Uuid>()
    assignments.forEach { (targetId, face) ->
        val current = faces.getValue(targetId)
        if (current != face) {
            val partnerId = requireNotNull(allTiles.firstOrNull { it.id !in assigned && it.id != targetId && faces.getValue(it.id) == face }?.id) {
                "No tile left with face $face"
            }
            faces[partnerId] = current
            faces[targetId] = face
        }
        assigned += targetId
    }

    fun IdentifiedTile.withFace(): IdentifiedTile = copy(tile = faces.getValue(id))
    return copy(
        players = players.map { player ->
            player.copy(hand = player.hand.copy(tiles = player.hand.tiles.map { it.withFace() }, lastDrawn = player.hand.lastDrawn?.withFace()))
        },
        tileWall = TileWall(tileWall.getAllTiles().map { it.withFace() }),
        reservedWallTiles = reservedWallTiles.map { it.withFace() },
    )
}
