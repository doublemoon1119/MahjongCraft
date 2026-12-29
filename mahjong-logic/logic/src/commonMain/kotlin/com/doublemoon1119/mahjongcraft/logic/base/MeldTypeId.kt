package com.doublemoon1119.mahjongcraft.logic.base

/**
 * 第三方副露種類的穩定 namespaced 識別碼。
 *
 * @property namespace 識別提供副露種類定義的模組。
 * @property path 識別模組內的副露種類。
 */
data class MeldTypeId(val namespace: String, val path: String) {
    init {
        require(TypeIdFormat.NAMESPACE_PATTERN.matches(namespace)) { "Invalid meld type namespace: $namespace" }
        require(TypeIdFormat.PATH_PATTERN.matches(path)) { "Invalid meld type path: $path" }
    }

    /**
     * 回傳穩定的 `namespace:path` 表示。
     *
     * @return 此識別碼的字串表示。
     */
    override fun toString(): String = "$namespace:$path"

    /** 建立與解析 [MeldTypeId] 的工廠。 */
    companion object {
        /**
         * 解析 `namespace:path` 格式的識別碼。
         *
         * @param value 待解析的完整識別碼。
         * @return 解析後的副露種類識別碼。
         * @throws IllegalArgumentException 格式不合法時拋出。
         */
        fun parse(value: String): MeldTypeId {
            val (namespace, path) = requireNotNull(TypeIdFormat.split(value)) { "Meld type ID must use namespace:path format: $value" }
            return MeldTypeId(namespace = namespace, path = path)
        }
    }
}
