package com.doublemoon1119.mahjongcraft.buildlogic.verification

/**
 * 重複片段出現的一處。
 *
 * @property path 相對於 repository 根目錄的路徑，以 `/` 分隔。
 * @property startLine 第一行，從 1 開始。
 * @property endLine 最後一行。
 */
internal data class DuplicateCodePlace(val path: String, val startLine: Int, val endLine: Int) : Comparable<DuplicateCodePlace> {
    override fun compareTo(other: DuplicateCodePlace): Int = compareValuesBy(this, other, DuplicateCodePlace::path, DuplicateCodePlace::startLine, DuplicateCodePlace::endLine)

    /** 以 `路徑:第一行-最後一行` 表示。 */
    override fun toString(): String = "$path:$startLine-$endLine"
}
