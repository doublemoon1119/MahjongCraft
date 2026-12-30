package com.doublemoon1119.mahjongcraft.storage.common.sqlite

/**
 * 依查詢條件組成的一段 SQL 與依佔位符順序綁定的參數。
 *
 * @property sql 只含 `?` 佔位符的 SQL。
 * @property arguments 依佔位符順序綁定的參數。
 */
data class SqlStatement(val sql: String, val arguments: List<SqlArgument>)

/**
 * 動態組成的語句所綁定的參數值。
 *
 * 外部字串一律以參數綁定，不插入 SQL 文字。
 */
sealed interface SqlArgument {
    /**
     * 文字參數，例如識別碼。
     *
     * @property value 綁定的文字。
     */
    data class Text(val value: String) : SqlArgument

    /**
     * 整數參數，例如時間或排序界限。
     *
     * @property value 綁定的整數。
     */
    data class Integer(val value: Long) : SqlArgument
}
