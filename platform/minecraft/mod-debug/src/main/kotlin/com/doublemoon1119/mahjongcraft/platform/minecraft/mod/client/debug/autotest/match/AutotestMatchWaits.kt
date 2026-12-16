package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.TableHelperWaits
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.VenueSnapshot
import kotlin.uuid.Uuid

/**
 * 在 [matchId] 這一場還在牌桌上進行時等 [condition] 成立，沒有時限，並把結果記為一項檢查。
 *
 * - 條件前後兩次讀到的牌桌都還能等這一場（見 [TableHelperWaits.matchGoneReason]）時才算等到；條件讀的是牌桌目前的狀態，
 *   中途換成別場或結束時不算數。
 * - 任何一次讀到不能再等時以失敗結束：牌桌上已經不是這一場，或這一場已經結束卻沒有排定回房。
 * - 世界、連線或伺服器換掉或停止時以失敗結束，見 [AutotestContext.awaitOutcome]。
 *
 * 等這一場離開牌桌改用 [awaitMatchLeaves]。
 *
 * @param name 檢查的名稱，也寫進等待紀錄。
 * @param tableId 牌桌識別碼。
 * @param matchId 要等的那一場。
 * @param condition 要等的條件。
 * @return 等到時為 true。
 */
internal suspend fun AutotestContext.awaitWhileMatchAt(name: String, tableId: Uuid, matchId: Uuid, condition: suspend () -> Boolean): Boolean {
    val result = awaitOutcome(operation = name) {
        val before = venue(tableId)
        TableHelperWaits.matchGoneReason(before, matchId)?.let { return@awaitOutcome AutotestWaitOutcome.Failed(it) }
        if (!condition()) return@awaitOutcome AutotestWaitOutcome.Pending("Match $matchId is at the table: $before")
        val after = venue(tableId)
        TableHelperWaits.matchGoneReason(after, matchId)?.let { AutotestWaitOutcome.Failed(it) } ?: AutotestWaitOutcome.Ready(Unit)
    }
    return check(name, passed = result is AutotestWaitResult.Ready, detail = (result as? AutotestWaitResult.Failed)?.reason)
}

/**
 * 等 [matchId] 這一場離開牌桌，牌桌上沒有任何對局，沒有時限，並把結果記為一項檢查。
 *
 * - 牌桌換成別的場次，或這一場已經結束卻沒有排定回房時以失敗結束，見 [TableHelperWaits.matchDeparture]。
 * - 世界、連線或伺服器換掉或停止時以失敗結束，見 [AutotestContext.awaitOutcome]。
 *
 * @param name 檢查的名稱，也寫進等待紀錄。
 * @param tableId 牌桌識別碼。
 * @param matchId 要離開的那一場。
 * @return 離開時為 true。
 */
internal suspend fun AutotestContext.awaitMatchLeaves(name: String, tableId: Uuid, matchId: Uuid): Boolean {
    val result = awaitOutcome(operation = name) { TableHelperWaits.matchDeparture(venue(tableId), matchId) }
    return check(name, passed = result is AutotestWaitResult.Ready, detail = (result as? AutotestWaitResult.Failed)?.reason)
}

/**
 * 讀一次牌桌的權威狀態。
 *
 * @param tableId 牌桌識別碼。
 * @return 牌桌的快照。
 */
private fun venue(tableId: Uuid): VenueSnapshot = VenueSnapshot.of(state = AutotestWorldServices.services().authoritativeStore.state.value, venueId = tableId, presentationBusy = false)
