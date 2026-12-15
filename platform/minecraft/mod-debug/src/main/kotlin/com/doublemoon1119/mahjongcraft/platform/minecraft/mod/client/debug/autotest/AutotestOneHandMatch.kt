@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleConfig
import kotlin.uuid.Uuid

/**
 * 把房間改成一局戰並開一場，本機玩家開啟自動操作，不需要任何輸入就打到終局。
 *
 * - 一局戰的設定會留在房間，呼叫端負責還原 [original]。
 * - 開出的這一場還在第一局、沒有待完成的流程時才開啟自動操作。
 *
 * @param tableId 牌桌識別碼。牌桌是房間。
 * @param original 房間原本的設定。
 * @param beforeAutomaticPlay 開啟自動操作之前以開出的這一場執行，這時這一場還沒有任何結算。
 * @return 開出的這一場；任一步失敗時為 null。
 */
internal suspend fun AutotestContext.startAutomaticOneHandMatch(tableId: Uuid, original: GameConfig, beforeAutomaticPlay: suspend (Game) -> Unit = {}): Game? {
    val rule = original.ruleConfig
    if (!check("The table plays riichi", rule is RiichiRuleConfig, rule::class.simpleName)) return null
    val oneHand = original.copy(ruleConfig = (rule as RiichiRuleConfig).copy(gameLength = RiichiGameLength.OneGame))
    if (!applyRoomSettings(tableId, oneHand, "The room plays a one-hand match")) return null
    if (!check("A one-hand match is ready at the table", ensureGameRunning())) return null
    val started = checkNotNull(AutotestWorldServices.services().gameRepository.getGame(tableId))
    if (!check("The match is still in its first hand", started.tableState.roundSerial == 0 && started.pendingTransition == null, "round ${started.tableState.roundSerial}")) return null
    beforeAutomaticPlay(started)
    return started.takeIf { enableAutomaticPlay(tableId) }
}
