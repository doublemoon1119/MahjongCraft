package com.doublemoon1119.mahjongcraft.logic.module

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 玩家可以取走別人打出的牌組成副露，卻選擇放過時的情境。
 *
 * @property tableState 放過當下的桌況。同一次放過也放棄了和牌時，已包含放棄和牌的後果。
 * @property player 放過這張牌的玩家，內容與 [tableState] 中的相同。
 * @property discardedTile 原本可以取走的牌。
 * @property discarderId 打出這張牌的玩家。
 */
data class DeclinedClaimContext(
    val tableState: TableState,
    val player: MahjongPlayer,
    val discardedTile: IdentifiedTile,
    val discarderId: Uuid,
)
