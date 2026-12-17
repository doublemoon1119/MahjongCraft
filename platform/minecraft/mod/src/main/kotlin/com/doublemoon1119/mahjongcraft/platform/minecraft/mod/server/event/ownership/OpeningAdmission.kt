package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationEntryContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationSettlementAction

/**
 * 開局一個項目加入呈現佇列時的內容。
 *
 * @param W 呈現佇列擷取的伺服器執行緒型別。
 * @property body 在伺服器執行緒執行的本體。收到項目的佇列環境與等待 holds 的函式，由本體決定何時呼叫。
 * @property settlement 結算時依序執行的動作，補完這個項目沒有完成的依賴結果。在忙碌標記釋放之前執行。
 * @property publish 提交的最後一步，在佇列鎖內執行，只做欄位指派。
 * @property onClaim 項目被認領時在佇列鎖內執行，只做欄位指派。
 */
internal class OpeningAdmission<W : PresentationServerThread>(
    val body: suspend (context: PresentationEntryContext<W>, awaitHolds: suspend () -> Unit) -> Unit,
    val settlement: List<PresentationSettlementAction>,
    val publish: () -> Unit = {},
    val onClaim: () -> Unit = {},
)
