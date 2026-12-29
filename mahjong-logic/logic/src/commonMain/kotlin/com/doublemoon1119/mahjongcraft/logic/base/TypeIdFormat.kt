package com.doublemoon1119.mahjongcraft.logic.base

/** [TileTypeId] 與 [MeldTypeId] 共用的 `namespace:path` 格式。 */
internal object TypeIdFormat {
    /** namespace 的合法格式。 */
    val NAMESPACE_PATTERN: Regex = Regex("[a-z0-9_.-]+")

    /** path 的合法格式。斜線只能分隔非空片段。 */
    val PATH_PATTERN: Regex = Regex("[a-z0-9_.-]+(?:/[a-z0-9_.-]+)*")

    /**
     * 把完整識別碼分成 namespace 與 path，不檢查兩者各自的格式。
     *
     * @param value 完整識別碼。
     * @return namespace 與 path。不是剛好一個冒號，或冒號任一側為空時為 null。
     */
    fun split(value: String): Pair<String, String>? {
        val separatorIndex = value.indexOf(':')
        if (separatorIndex <= 0 || separatorIndex != value.lastIndexOf(':') || separatorIndex == value.lastIndex) return null
        return value.substring(0, separatorIndex) to value.substring(separatorIndex + 1)
    }
}
