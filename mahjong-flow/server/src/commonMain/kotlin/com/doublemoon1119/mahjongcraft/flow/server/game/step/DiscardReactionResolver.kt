package com.doublemoon1119.mahjongcraft.flow.server.game.step

import com.doublemoon1119.mahjongcraft.flow.server.game.reaction.DeclaredRonResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DeclareAndDiscardUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DiscardTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import kotlin.uuid.Uuid

/**
 * 依一張剛打出的牌，計算其他玩家的吃／碰／槓／榮和資格，並套用結果到桌況的共用邏輯。
 *
 * 供 [DiscardTileUseCase]（一般捨牌）與 [DeclareAndDiscardUseCase]（宣告同時捨牌，例如立直宣告牌）共用。
 * 捨牌後其他玩家能否反應這張牌的計算完全相同。
 *
 * 每位能榮和這張牌的玩家都拿到榮和選項。一炮多響設定在視窗結束時依實際宣告的人數套用，見 [DeclaredRonResolver]。
 */
internal object DiscardReactionResolver {

    /**
     * 計算並套用一張剛打出的牌的反應結果。
     *
     * - 有人能反應時開啟反應視窗。
     * - 沒有人能反應時，這張牌記入其他每位仍在本局玩家的放過清單，回合交給下一位。
     *
     * @param stateAfterDiscard 捨牌（含呼叫端套用的規則特有狀態變化）後的桌況。
     * @param module 該對局採用的規則模組。
     * @param discarderId 打出 [discardedTile] 的玩家 Uuid。
     * @param discardedTile 剛打出的牌。
     * @param ids 反應視窗識別碼的來源。
     * @return 開啟反應視窗或推進回合後的桌況。
     */
    fun resolve(
        stateAfterDiscard: TableState,
        module: MahjongRuleModule<*>,
        discarderId: Uuid,
        discardedTile: IdentifiedTile,
        ids: IdSource,
    ): TableState {
        val legalActionsByOtherPlayer = stateAfterDiscard.players
            .filter { it.id != discarderId && stateAfterDiscard.isPlayerActive(it.id) }
            .associate { otherPlayer ->
                otherPlayer.id to DiscardReactionOptionsResolver.resolveCandidates(
                    state = stateAfterDiscard,
                    module = module,
                    playerId = otherPlayer.id,
                    discarderId = discarderId,
                    discardedTile = discardedTile,
                )
            }
        val ronPlayerIds = legalActionsByOtherPlayer
            .filterValues { candidates -> candidates.any { it.action is GameAction.Ron } }
            .keys
        val meldPlayerIds = legalActionsByOtherPlayer
            .filterValues { candidates -> candidates.any { it.claimEffect != null } }
            .keys
        val eligiblePlayerIds = meldPlayerIds + ronPlayerIds
        if (eligiblePlayerIds.isEmpty()) {
            // 沒有人能反應：這張牌已經交給每位其他玩家而沒有人榮和。
            val nextPlayer = stateAfterDiscard.nextActivePlayerAfter(discarderId)
            return PassedTileRecorder.record(
                tableState = stateAfterDiscard.copy(
                    currentPlayerIndex = stateAfterDiscard.players.indexOf(nextPlayer),
                    turnPhase = TurnPhase.AwaitingDraw,
                ),
                tile = discardedTile,
                playerIds = legalActionsByOtherPlayer.keys,
                module = module,
            )
        }
        return stateAfterDiscard.copy(
            turnPhase = TurnPhase.AwaitingDiscardReaction(
                reaction = PendingReaction(
                    discarderId = discarderId,
                    tileId = discardedTile.id,
                    eligiblePlayerIds = eligiblePlayerIds,
                    ronPlayerIds = ronPlayerIds,
                    id = ids.next(),
                ),
            ),
        )
    }
}
