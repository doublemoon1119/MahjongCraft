package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

/**
 * 一個被接受的呈現項目結算時執行的一個動作，例如釋放忙碌標記、完成依賴結果、釋放桌中央預約。
 *
 * - 每個動作各自執行，一個動作失敗只記錄，不影響其他動作。
 * - [worldAffine] 的動作會碰觸世界或只能在伺服器執行緒改動的呈現狀態；在其他執行緒退休時略過。
 *
 * @property name 診斷用的名稱。
 * @property worldAffine 是否只能在擷取的伺服器執行緒執行。
 * @property action 動作內容。
 */
class PresentationSettlementAction(
    val name: String,
    val worldAffine: Boolean,
    val action: () -> Unit,
)
