package com.doublemoon1119.mahjongcraft.flow.api.event.v0.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/**
 * 不可修改的集合快照：建立時複製元素並保留原本的順序，之後與來源無關。迭代器同樣由 Kotlin 實作，無法經由它移除元素。
 *
 * @param T 元素型別。
 * @param elements 要複製的元素。
 */
@MahjongCraftPlatformApi
class ReadOnlySetSnapshot<T>(elements: Iterable<T>) : AbstractSet<T>() {
    /** 建立時複製的元素。 */
    private val items: Set<T> = elements.toCollection(LinkedHashSet())

    override val size: Int get() = items.size

    override fun contains(element: T): Boolean = element in items

    override fun iterator(): Iterator<T> {
        val source = items.iterator()
        return object : Iterator<T> {
            override fun hasNext(): Boolean = source.hasNext()

            override fun next(): T {
                if (!source.hasNext()) throw NoSuchElementException()
                return source.next()
            }
        }
    }
}
