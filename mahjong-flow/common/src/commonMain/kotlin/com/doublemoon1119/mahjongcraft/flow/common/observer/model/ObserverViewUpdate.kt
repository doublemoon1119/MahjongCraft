package com.doublemoon1119.mahjongcraft.flow.common.observer.model

/**
 * 一次視圖送出包含的元件。沒有包含的元件在接收端維持原樣。
 *
 * @property view 觀察者目前的完整視圖。
 * @property includesBase 是否送出 [ObserverView.base]。
 * @property includesAutomaticControl 是否送出 [ObserverView.automaticControl]。
 */
data class ObserverViewUpdate(
    val view: ObserverView,
    val includesBase: Boolean,
    val includesAutomaticControl: Boolean,
) {
    init {
        require(includesBase || includesAutomaticControl) { "An update must include at least one component" }
        require(view.base != ObserverBase.Hidden || (includesBase && includesAutomaticControl)) { "A hidden view must replace every component" }
    }
}
