package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state

/**
 * [PresentationBatch] 的結果。多種情況同時發生時，取下列順序中最前面的一種。
 */
enum class PresentationBatchResult {
    /** 某一步沒有被接受的項目，而佇列已關閉。 */
    REJECTED,

    /** 某一步沒有被接受的項目，佇列仍開放，或准入時丟出例外。 */
    ADMISSION_FAILED,

    /** 有被接受的項目在開始之前就結算，例如佇列關閉或啟動失敗。 */
    NOT_STARTED,

    /** 有被接受的項目在執行中被取消。 */
    CANCELLED,

    /** 有被接受的項目的本體丟出例外。 */
    FAILED,

    /** 每一步都有被接受的項目，而且全部正常結束。發布器內部只記錄警告的略過不算失敗。 */
    COMPLETED,
}
