package com.doublemoon1119.mahjongcraft.flow.api.event.v0.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/**
 * 不可修改的清單快照：建立時複製元素，之後與來源無關。Kotlin 自己實作的唯讀集合在 Java 呼叫修改方法時一律丟出
 * [UnsupportedOperationException]，因此 Java 或轉型都無法修改。
 *
 * @param T 元素型別。
 * @param elements 要複製的元素。
 */
@MahjongCraftPlatformApi
class ReadOnlyListSnapshot<T>(elements: Collection<T>) : AbstractList<T>() {
    /** 建立時複製的元素。 */
    private val items: List<T> = elements.toList()

    override val size: Int get() = items.size

    override fun get(index: Int): T = items[index]
}
