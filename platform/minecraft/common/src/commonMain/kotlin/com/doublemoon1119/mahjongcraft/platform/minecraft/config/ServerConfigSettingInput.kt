package com.doublemoon1119.mahjongcraft.platform.minecraft.config

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId

/** 一項伺服器設定可以填入的值，以及值的文字形式。 */
sealed interface ServerConfigSettingInput {
    /**
     * 把輸入的文字轉成標準的值。
     *
     * @param text 輸入的文字，前後空白與大小寫不影響結果。
     * @return 標準的值。不接受這段文字時為 null。
     */
    fun parse(text: String): String?

    /**
     * 把標準的值寫成 TOML。
     *
     * @param value [parse] 得到的值。
     * @return 設定檔中等號右側的文字。
     */
    fun toToml(value: String): String

    /** 開啟與關閉，值為 [ON] 或 [OFF]。 */
    data object Toggle : ServerConfigSettingInput {
        /** 開啟的值。 */
        const val ON: String = "on"

        /** 關閉的值。 */
        const val OFF: String = "off"

        override fun parse(text: String): String? = when (text.trim().lowercase()) {
            ON, "true" -> ON
            OFF, "false" -> OFF
            else -> null
        }

        override fun toToml(value: String): String = (value == ON).toString()

        /**
         * 取得開關狀態的值。
         *
         * @param enabled 是否開啟。
         * @return [ON] 或 [OFF]。
         */
        fun of(enabled: Boolean): String = if (enabled) ON else OFF
    }

    /**
     * 從幾個選項中選一個，值與設定檔中的文字相同。
     *
     * @property options 依顯示順序排列的值與名稱翻譯鍵。
     */
    data class Choice(val options: Map<String, String>) : ServerConfigSettingInput {
        override fun parse(text: String): String? = text.trim().lowercase().takeIf { it in options }

        override fun toToml(value: String): String = quoted(value)
    }

    /**
     * 整數。
     *
     * @property range 可以使用的範圍。
     * @property step 畫面上每次點擊的調整量。
     */
    data class Number(val range: LongRange, val step: Long) : ServerConfigSettingInput {
        override fun parse(text: String): String? = text.trim().toLongOrNull()?.takeIf { it in range }?.toString()

        override fun toToml(value: String): String = value
    }

    /** 規則模組 ID 的清單，以空白分隔。[ALL] 代表全部開放。 */
    data object Rules : ServerConfigSettingInput {
        /** 全部開放的值。 */
        const val ALL: String = "all"

        /** 分隔 ID 的文字。 */
        private val separator = Regex("[\\s,]+")

        override fun parse(text: String): String? {
            val ids = text.split(separator).filter { it.isNotEmpty() }.distinct()
            return when {
                ids.isEmpty() -> null
                ids.any { it.equals(ALL, ignoreCase = true) } -> ALL.takeIf { ids.size == 1 }
                else -> ids.joinToString(" ")
            }
        }

        override fun toToml(value: String): String = idsOf(value).joinToString(prefix = "[", postfix = "]", transform = ::quoted)

        /**
         * 取得清單的值。
         *
         * @param ids 規則模組 ID。空清單代表全部開放，重複的 ID 只留第一個，不可能是規則 ID 的文字略過。
         * @return [ALL]，或以空白分隔的 ID。
         */
        fun of(ids: List<String>): String = ids.filter(NamespacedId::isValid).distinct().joinToString(" ").ifEmpty { ALL }

        /**
         * 讀取值裡的 ID。
         *
         * @param value 清單的值。
         * @return 規則模組 ID。全部開放時為空清單。
         */
        fun idsOf(value: String): List<String> = if (value == ALL) emptyList() else value.split(" ")
    }
}

/**
 * 寫成 TOML 的基本字串。
 *
 * @param text 字串內容。
 * @return 加上雙引號並跳脫反斜線與雙引號的文字。
 */
private fun quoted(text: String): String = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
