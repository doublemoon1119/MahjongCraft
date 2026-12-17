package com.doublemoon1119.mahjongcraft.flow.server.state.venue

/**
 * 不等待取得場地寫入的結果，見 [VenueWriteAccess.tryWrite]。呼叫端被取消時照常丟出取消，不以結果表示。
 *
 * @param T 區塊的結果型別。
 */
internal sealed interface ImmediateVenueWrite<out T> {
    /**
     * 已取得並執行區塊。
     *
     * @param T 區塊的結果型別。
     * @property value 區塊的結果。
     */
    data class Acquired<out T>(val value: T) : ImmediateVenueWrite<T>

    /** 場地正被持有，或已有登記等待的寫入；不執行區塊。 */
    data object Contended : ImmediateVenueWrite<Nothing>

    /** 寫入已關閉，不再接受新的寫入；不執行區塊。 */
    data object Closed : ImmediateVenueWrite<Nothing>
}
