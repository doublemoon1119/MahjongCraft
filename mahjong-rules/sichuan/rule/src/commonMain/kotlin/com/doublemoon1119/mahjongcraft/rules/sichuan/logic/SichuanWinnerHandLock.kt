package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig

/**
 * 血流成河不能自由換牌時（[SichuanRuleConfig.freeDiscardAfterWin] 為否），和過牌而且仍在牌局中的玩家只能摸什麼打什麼。
 * 出牌、鳴牌與自動控制都用這裡的判斷。
 */
internal object SichuanWinnerHandLock {
    /**
     * 判斷這位玩家的手牌是否已鎖住：本局和過牌（自摸或榮和）而且還在牌局中。
     *
     * @param config 規則設定。
     * @param tableState 目前桌況。
     * @param player 要判斷的玩家。
     * @return 只能打剛摸的牌時為 true。
     */
    fun isLocked(config: SichuanRuleConfig, tableState: TableState, player: MahjongPlayer): Boolean = config.afterWin == SichuanAfterWin.BLOOD_FLOW &&
        !config.freeDiscardAfterWin &&
        player.id !in tableState.finishedPlayerIds &&
        player.actionHistory.any { it is GameAction.Tsumo || it is GameAction.Ron }
}
