package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

/**
 * 收集 [TableLayoutCheck] 的檢查結果，依組別只留數量、第一個例子與前幾個桌況，大量失敗時也不佔用太多記憶體。
 */
internal class TableLayoutCheckReport {
    /** 依組別收集的直接失敗。 */
    private val hardFailures = linkedMapOf<String, Group>()

    /** 依組別收集的不擺的規則桌面物件。 */
    private val droppedProps = linkedMapOf<String, Group>()

    /** 不同座位的牌隔不到規定間距的情況。 */
    val gapShortfalls: MutableSet<String> = sortedSetOf()

    /**
     * 記下一份整桌擺放的檢查結果。
     *
     * @param group 組別前綴，例如規則名稱與人數。
     * @param case 桌況。
     * @param arranged 整桌擺放，擺牌本身失敗時為失敗。
     * @param gapKey 間距不足清單用的鍵。
     */
    fun record(group: String, case: TableLayoutCheck.Case, arranged: Result<TableLayoutCheck.ArrangedTable>, gapKey: String) {
        val table = arranged.getOrElse { error ->
            hardFailures.getOrPut("$group: layout fails") { Group() }.add(case, "${error::class.simpleName}: ${error.message}")
            return
        }
        val result = TableLayoutCheck.inspect(table)
        result.hardFailures.forEach { (kind, detail) -> hardFailures.getOrPut("$group: $kind") { Group() }.add(case, detail) }
        if (result.hasGapShortfall) gapShortfalls += gapKey
        if (table.droppedProps.isNotEmpty()) droppedProps.getOrPut(group) { Group() }.add(case, table.droppedProps.toString())
    }

    /** 把不擺的規則桌面物件印到測試輸出。 */
    fun printDroppedProps() {
        droppedProps.forEach { (group, cases) -> println("Dropped table props: $group ${cases.summary()}") }
    }

    /** 每個直接失敗組別一行說明。 */
    fun hardFailureLines(): List<String> = hardFailures.map { (group, cases) -> "$group ${cases.summary()}" }

    /**
     * 一個組別的桌況。
     */
    private class Group {
        /** 桌況數。 */
        private var count = 0

        /** 第一個桌況與細節。 */
        private var first: String? = null

        /** 前幾個不重複的整手牌條件。 */
        private val hands = linkedSetOf<String>()

        /** 記下一個桌況。 */
        fun add(case: TableLayoutCheck.Case, detail: String) {
            count++
            if (first == null) first = "$case: $detail"
            if (hands.size < MAX_LISTED_HANDS) hands += case.gapKey
        }

        /** 數量、第一個例子與列出的整手牌條件。 */
        fun summary(): String = "x$count, e.g. $first\n    hands: ${hands.joinToString()}${if (hands.size == MAX_LISTED_HANDS) ", ..." else ""}"
    }

    private companion object {
        /** 每組最多列出的整手牌條件數。 */
        const val MAX_LISTED_HANDS = 12
    }
}
