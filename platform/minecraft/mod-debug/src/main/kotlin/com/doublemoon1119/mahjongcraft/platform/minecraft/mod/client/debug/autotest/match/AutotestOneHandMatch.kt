package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlStateStore
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import org.koin.core.context.GlobalContext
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

/**
 * 替本機玩家開啟自動摸切、自動和牌與不吃碰槓，之後本機玩家不需要任何操作，每一局都以和牌或流局結束。
 *
 * @param tableId 本機玩家所在的牌桌。
 * @return 全部開啟時為 true。失敗時已記錄。
 */
internal suspend fun AutotestContext.enableAutomaticPlay(tableId: Uuid): Boolean {
    val controls = GlobalContext.get().get<ClientAutomaticControlStateStore>()
    val received = waitUntil { controls.snapshot()?.gameId == tableId }
    if (!check("The seated player receives the table's automatic controls with the view", received)) return false
    for (control in AUTOMATIC_CONTROLS) {
        // 同一時間只能有一個更新要求在等伺服器回覆，等前一個生效再送下一個。
        runClientCommand("mahjongcraft_client automatic_control $control on")
        // 指令在用戶端立即送出要求；伺服器回覆或要求失效時才清掉，之後的狀態就是這次要求的結果。
        if (!waitUntil { controls.pendingRequest() == null }) return false
        val enabled = controls.snapshot()?.enabledControlIds.orEmpty()
        if (!check("Automatic control $control is on", control in enabled, "enabled $enabled for ${controls.snapshot()?.gameId}")) return false
    }
    return true
}

/** 替本機玩家開啟的自動操作：自動摸切、自動和牌、不吃碰槓。 */
private val AUTOMATIC_CONTROLS = listOf("mahjongcraft:auto_tsumogiri", "mahjongcraft:auto_win", "mahjongcraft:decline_calls")
