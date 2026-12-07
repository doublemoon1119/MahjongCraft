package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

/**
 * 加入呈現佇列時通過驗證、準備提交的一個項目。
 *
 * - 由加入的準備函式在佇列鎖內建立；準備函式自己完成驗證，驗證失敗回傳 null。
 * - 準備函式取得的資源（例如忙碌標記）以 [PresentationPreparation.onRollback] 登記撤銷，釋放動作同時放進 [settlement]。
 * - 提交依序把項目加入佇列，最後執行 [publish]。[publish] 是最後一個對外可見的改動，之後不再有會失敗的步驟。
 * - [publish] 丟出例外時，佇列移除項目並執行登記的撤銷，項目不算被接受，也不會結算。[publish] 自己做到一半的改動由它自己還原。
 *
 * @param W 擷取的伺服器執行緒型別。
 * @property body 在伺服器執行緒執行的本體。第一個動作之前已確認佇列仍允許它執行。
 * @property settlement 結算時依序執行的動作。被接受的項目恰好結算一次，只有世界被放棄時例外。
 * @property publish 提交的最後一步，在佇列鎖內執行，只做欄位指派。
 * @property onClaim 項目被認領時在佇列鎖內執行，只做欄位指派，例如公開這個項目的完成結果。比之後加入的項目先執行；
 *   丟出例外時項目不啟動，直接結算。
 */
class PresentationAdmission<W : PresentationServerThread>(
    val body: suspend (PresentationEntryContext<W>) -> Unit,
    val settlement: List<PresentationSettlementAction> = emptyList(),
    val publish: () -> Unit = {},
    val onClaim: () -> Unit = {},
)
