package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan

/**
 * 列出任取三個元素的全部組合。
 *
 * @return 依原本順序排列的組合。元素少於三個時為空。
 */
internal fun <T> List<T>.combinationsOfThree(): List<List<T>> = indices.flatMap { first ->
    (first + 1..lastIndex).flatMap { second ->
        (second + 1..lastIndex).map { third -> listOf(this[first], this[second], this[third]) }
    }
}

/**
 * 判斷已排序的點數是否每次都增加相同的數。
 *
 * @param step 每次增加的數。
 * @return 全部相鄰點數都相差 [step] 時為 true。
 */
internal fun List<Int>.isShiftedBy(step: Int): Boolean = zipWithNext().all { (previous, next) -> next - previous == step }
