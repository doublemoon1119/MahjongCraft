package com.doublemoon1119.mahjongcraft.flow.common.observer.model

/**
 * 一位觀察者在一個場地目前應看到的全部內容。
 *
 * 內容只由送出當下的權威狀態與觀察者身分決定。接收端整份替換各元件，不依賴先前收到的內容或到達以外的順序。
 *
 * @property base 場地的房間或對局內容。
 */
data class ObserverView(
    val base: ObserverBase,
) {
    /** [HIDDEN] 所在的伴生物件。 */
    companion object {
        /** 看不到場地時的視圖。接收端開始新一輪同步時，每個場地都視為這個值。 */
        val HIDDEN: ObserverView = ObserverView(base = ObserverBase.Hidden)
    }
}
