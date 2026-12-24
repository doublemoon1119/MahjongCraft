package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

/**
 * 等待條件的刻數上限：伺服器與用戶端從開始等待起都跑過 [maxTicks] 刻，條件仍不成立時才算等不到。
 *
 * - 要等的狀態可能由任一端更新，兩端的快慢也可能不同，例如刻加速時機器忙，伺服器跑了幾百刻而用戶端只跑幾刻。只看一端會在
 *   另一端還沒有機會更新時就放棄。
 * - 超過上限後仍再檢查一次條件，成立時照樣算等到。檢查之間機器停頓再久，也不會漏掉已經成立的條件。
 *
 * @property maxTicks 兩端各自最多跑的刻數。
 * @property serverTicks 伺服器目前的刻數。
 * @property clientTicks 用戶端目前的刻數。
 */
internal class AutotestTickLimit(
    private val maxTicks: Int,
    private val serverTicks: () -> Long,
    private val clientTicks: () -> Long,
) {
    /** 開始等待時伺服器的刻數。 */
    private val serverStart = serverTicks()

    /** 開始等待時用戶端的刻數。 */
    private val clientStart = clientTicks()

    /**
     * 檢查一次條件。刻數在檢查條件之前讀取，所以判定等不到時，條件是在兩端都跑滿之後才檢查的。
     *
     * @param condition 要等的條件。
     * @return 條件成立時為等到；不成立而兩端都超過上限時為不可能等到。
     */
    suspend fun poll(condition: suspend () -> Boolean): AutotestWaitOutcome<Unit> {
        val server = serverTicks() - serverStart
        val client = clientTicks() - clientStart
        return when {
            condition() -> AutotestWaitOutcome.Ready(Unit)
            server > maxTicks && client > maxTicks -> AutotestWaitOutcome.Failed("No result after $server server ticks and $client client ticks (limit $maxTicks)")
            else -> AutotestWaitOutcome.Pending("Not yet")
        }
    }
}
