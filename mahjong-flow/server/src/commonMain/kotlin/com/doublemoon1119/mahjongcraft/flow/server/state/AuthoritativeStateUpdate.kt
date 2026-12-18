package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.UnavailableVenueWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueUnavailableException
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteAccess
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteKind
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteProof
import kotlin.uuid.Uuid

/**
 * 單次伺服器權威狀態交易的結果。
 *
 * @param T 呼叫端自訂的交易結果型別。
 * @property state 交易完成後的完整狀態。
 * @property result 回傳給呼叫端的結果。
 * @property historyDraftsByVenueId 與本次狀態變更一起提交的權威事實。提交後一律交給接收者登記，是否寫入歷史由記錄政策決定。
 * @property historyRecordingFailures 歷史事件記錄失敗的場地 ID 與失敗原因。提交狀態時為對應場次記錄序號缺口並回報原因。
 * @property afterAdopted [state] 實際取代目前狀態後、通知持久化與提交事實之前，在交易鎖內同步執行。狀態沒有改變時不執行。
 *   須快、不可掛起，不得重入權威狀態，也不應丟出例外。丟出時交易已經提交，依提交後通知的規則處理，見 [AuthoritativeStateStore.update]。
 * @property afterReleased [state] 實際取代目前狀態時，在交易鎖內以實際採用的狀態呼叫，取得交易鎖釋放後同步執行的動作；
 *   回傳 null 時不做事。狀態沒有改變時不呼叫。取得時須快、不可掛起、不得重入權威狀態；動作在鎖釋放後執行，不受呼叫端取消
 *   影響，可以讀取權威狀態；各交易的動作依提交順序執行。兩者丟出時都依提交後通知的規則處理。
 * @property afterUnchanged [state] 沒有取代目前狀態時，在交易鎖內以目前的狀態呼叫，取得交易鎖釋放後同步執行的動作；
 *   規則同 [afterReleased]。交易丟出例外時不呼叫。
 * @property exhaustedWallVenueIds 這筆交易只記錄牌山已摸完的場地，回執標為 [VenueWriteKind.EXHAUSTED_WALL]。
 * @property writeProof 改變對局或房間時，呼叫端持有這些場地的寫入證明，見 [VenueWriteAccess]。只讀取或只改變其他資料時為 null。
 * @property unavailableVenueWrite 場地不可用時仍可寫入的操作。null 時改變了不可用場地的交易以 [VenueUnavailableException]
 *   拒絕，見 [AuthoritativeStateStore.setVenueAvailability]。
 */
data class AuthoritativeStateUpdate<T>(
    val state: AuthoritativeStateSnapshot,
    val result: T,
    val historyDraftsByVenueId: Map<Uuid, List<HistoryEventDraft>> = emptyMap(),
    val historyRecordingFailures: Map<Uuid, Throwable> = emptyMap(),
    val afterAdopted: (() -> Unit)? = null,
    val afterReleased: ((AuthoritativeStateSnapshot) -> (() -> Unit)?)? = null,
    val afterUnchanged: ((AuthoritativeStateSnapshot) -> (() -> Unit)?)? = null,
    val exhaustedWallVenueIds: Set<Uuid> = emptySet(),
    val writeProof: VenueWriteProof? = null,
    val unavailableVenueWrite: UnavailableVenueWrite? = null,
)
