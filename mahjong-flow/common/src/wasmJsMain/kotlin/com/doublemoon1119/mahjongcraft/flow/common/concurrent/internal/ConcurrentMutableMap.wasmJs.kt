package com.doublemoon1119.mahjongcraft.flow.common.concurrent.internal

actual fun <K : Any, V : Any> concurrentMutableMap(): MutableMap<K, V> = SnapshotIteratedMap()

/**
 * 走訪時使用當時內容的複本，因此走訪途中可以修改的 Map。wasmJs 只有一個執行緒，單一鍵操作不需要另外保護。
 *
 * @param K 鍵的型別。
 * @param V 值的型別。
 */
private class SnapshotIteratedMap<K : Any, V : Any> : AbstractMutableMap<K, V>() {
    /** 實際內容。 */
    private val content = HashMap<K, V>()

    override val size: Int get() = content.size

    override fun containsKey(key: K): Boolean = content.containsKey(key)

    override fun get(key: K): V? = content[key]

    override fun put(key: K, value: V): V? = content.put(key, value)

    override fun remove(key: K): V? = content.remove(key)

    override fun clear(): Unit = content.clear()

    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> = object : AbstractMutableSet<MutableMap.MutableEntry<K, V>>() {
        override val size: Int get() = content.size

        override fun add(element: MutableMap.MutableEntry<K, V>): Boolean = throw UnsupportedOperationException("Entries are added through the map")

        override fun iterator(): MutableIterator<MutableMap.MutableEntry<K, V>> = SnapshotIterator()
    }

    /** 走訪建立當時內容的複本；移除與改值作用在實際內容上。 */
    private inner class SnapshotIterator : MutableIterator<MutableMap.MutableEntry<K, V>> {
        /** 建立當時的內容。 */
        private val snapshot = content.map { (key, value) -> SnapshotEntry(key, value) }.iterator()

        /** 最近一次傳回、還沒有移除的項目。 */
        private var current: SnapshotEntry? = null

        override fun hasNext(): Boolean = snapshot.hasNext()

        override fun next(): MutableMap.MutableEntry<K, V> = snapshot.next().also { current = it }

        override fun remove() {
            content.remove(checkNotNull(current) { "There is no element to remove" }.key)
            current = null
        }
    }

    /**
     * 複本中的一個項目。
     *
     * @property key 鍵。
     * @property value 值。
     */
    private inner class SnapshotEntry(override val key: K, override var value: V) : MutableMap.MutableEntry<K, V> {
        override fun setValue(newValue: V): V {
            val previous = value
            value = newValue
            content[key] = newValue
            return previous
        }

        override fun equals(other: Any?): Boolean = other is Map.Entry<*, *> && other.key == key && other.value == value

        override fun hashCode(): Int = key.hashCode() xor value.hashCode()

        override fun toString(): String = "$key=$value"
    }
}
