package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

/** 結算面板把玩家資料編碼成單一字串時共用的格式，同步給 client 並隨世界存檔保存。 */
internal object SettlementTextFormat {
    /** 欄位分隔字元。 */
    const val FIELD_SEPARATOR = '\u001f'

    /** 列分隔字元。 */
    const val ROW_SEPARATOR = '\u001e'

    /** 同一欄位內清單項目之間的分隔字元。 */
    const val LIST_SEPARATOR = '\u001d'

    /** 收付原因 ID 與金額之間的分隔字元。 */
    private const val PAIR_SEPARATOR = '\u001c'

    /**
     * 把逐筆收付編碼成一個欄位。
     *
     * @param reasons 逐筆收付。
     * @return 編碼後的欄位，沒有收付時為空字串。
     */
    fun encodeReasons(reasons: List<SettlementPaymentReasonSnapshot>): String = reasons.joinToString(LIST_SEPARATOR.toString()) { "${it.reasonId}$PAIR_SEPARATOR${it.amount}" }

    /**
     * 由 [encodeReasons] 的結果讀回逐筆收付。
     *
     * @param field 編碼後的欄位。
     * @return 逐筆收付。任何一筆格式不符時為 null。
     */
    fun decodeReasons(field: String): List<SettlementPaymentReasonSnapshot>? = field.takeIf(String::isNotBlank)?.split(LIST_SEPARATOR).orEmpty().map { entry ->
        val (reasonId, amount) = entry.split(PAIR_SEPARATOR).takeIf { it.size == 2 } ?: return null
        SettlementPaymentReasonSnapshot(reasonId, amount.toIntOrNull() ?: return null)
    }
}
