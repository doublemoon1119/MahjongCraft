package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

/**
 * 自動測試的一個步驟。
 *
 * - 步驟依序執行。
 * - 某個步驟失敗或拋出例外，不影響之後的步驟。
 *
 * @property id 步驟識別碼，用於報告與只執行部分步驟的選擇。
 */
internal interface AutotestStep {
    val id: String

    /** 加速的一輪中由誰取得刻速租約；預設由執行器取得。 */
    val tickLease: AutotestStepTickLease get() = AutotestStepTickLease.RUNNER

    /**
     * 這個步驟使用的牌桌，[AutotestContext.stepTable] 就是它。預設是各步驟共用的牌桌。
     *
     * 每次讀取都必須是同一個物件，因為牌桌識別碼與座位記在物件裡。
     */
    val stepTable: AutotestTable get() = AutotestTable.SHARED

    /**
     * 執行這個步驟之前必須在同一次執行中先執行的步驟的識別碼，見 [AutotestStepIds]。
     *
     * - 分成幾份執行時，需要的步驟和這個步驟分在同一份，見 [AutotestShard]。需要的步驟必須排在這個步驟之前。
     * - 第一個步驟（進入測試世界）每次都執行，不必列出。
     * - 沒有列出的步驟可能不在同一次執行中，所以不能依賴它們留下的狀態。
     */
    val requires: Set<String> get() = emptySet()

    /**
     * 執行這個步驟。在用戶端主執行緒上執行，可以暫停等待遊戲進展。
     *
     * @param context 截圖、記錄檢查與等待用的環境。
     */
    suspend fun run(context: AutotestContext)
}
