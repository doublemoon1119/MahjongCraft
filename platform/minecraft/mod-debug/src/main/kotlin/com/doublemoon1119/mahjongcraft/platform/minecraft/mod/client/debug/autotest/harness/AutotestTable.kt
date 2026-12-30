package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 自動測試使用的一張牌桌：位置，以及放下後記下的識別碼與本機玩家最近的座位。
 *
 * - 步驟以 [AutotestStep.stepTable] 指定自己使用的牌桌，共用的動作由 [AutotestContext.stepTable] 取得它。
 * - 沒有指定的步驟共用 [SHARED]，所以前一個步驟開好的牌局可以給之後的步驟使用。
 *
 * @property position 牌桌的位置。
 */
internal class AutotestTable(val position: BlockPos) {
    /** 牌桌識別碼，還沒放下牌桌時為 null。每次設定都清掉 [lastSeat]。 */
    var tableId: Uuid? = null
        set(value) {
            field = value
            lastSeat = null
        }

    /**
     * 本機玩家在這張牌桌的起家座位（開場座位順序的位置），取自最近一次讀到、而且本機玩家在其中的對局。還沒讀到時為 null。
     *
     * - 回房後的房間名單是開局前的成員順序，不是座位順序，所以上一場的座位只能在對局還在時記下。
     * - 對局的玩家名單換局時會重新排列，所以取玩家記錄的起家座位，不取名單中的位置。
     */
    var lastSeat: Int? = null
        private set

    /**
     * 記下本機玩家在 [game] 中的起家座位。[game] 不在 [tableId] 或本機玩家不在其中時不變。
     *
     * @param game 伺服器上這張牌桌目前的對局。
     * @param playerId 本機玩家。
     */
    fun rememberSeat(game: Game, playerId: Uuid) {
        if (game.id != tableId) return
        game.tableState.players.firstOrNull { it.id == playerId }?.let { lastSeat = it.initialSeatIndex }
    }

    /**
     * 本機玩家是否坐在開局的牌桌對局中。
     *
     * @param client 目前客戶端。
     * @return 坐在這張牌桌時為 true。
     */
    fun isSeated(client: Minecraft): Boolean {
        val playerId = client.player?.uuid?.toKotlinUuid() ?: return false
        return tableId != null && GlobalContext.get().get<ClientMahjongStateStore>().findTableWhereSeated(playerId) == tableId
    }

    companion object {
        /** 步驟預設共用的牌桌。 */
        val SHARED: AutotestTable = AutotestTable(BlockPos(0, -60, 6))
    }
}
