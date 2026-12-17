package com.doublemoon1119.mahjongcraft.logic.table

/**
 * 規則為強制結束本局宣告的參數，以及把參數換算成下一局的莊家與連莊次數的方式。
 *
 * 強制結束本局不結算點數、不判定聽牌，也不公開手牌；參數只決定下一局。規則不覆寫時使用 [DealerForcedRoundEndDeclaration]。
 */
interface ForcedRoundEndDeclaration {
    /** 依列出順序排列的參數。名稱不能重複。 */
    val parameters: List<ForcedRoundEndParameter>

    /**
     * 把寫出的參數換算成下一局的莊家與連莊次數。只讀、沒有副作用。
     *
     * @param tableState 強制結束前的權威桌況。
     * @param values 寫出的參數，只含 [parameters] 中的名稱，而且每個值都是該參數可以接受的值。沒寫的參數不在其中。
     * @return 接受或拒絕。
     */
    fun resolve(tableState: TableState, values: Map<String, ForcedRoundEndValue>): ForcedRoundEndResolution
}

/**
 * 檢查參數名稱沒有重複。
 *
 * @return 檢查過的參數。
 * @throws IllegalArgumentException 參數名稱重複時。
 */
fun ForcedRoundEndDeclaration.validatedParameters(): List<ForcedRoundEndParameter> = parameters.also { parameters ->
    val duplicates = parameters.groupingBy { it.key }.eachCount().filterValues { it > 1 }.keys
    require(duplicates.isEmpty()) { "Forced round end parameter keys must be distinct: $duplicates" }
}

/**
 * 找出寫出的參數中第一個不被接受的項目。
 *
 * @param values 寫出的參數。
 * @return 說明不被接受的原因。全部接受時為 null。
 */
fun ForcedRoundEndDeclaration.invalidValue(values: Map<String, ForcedRoundEndValue>): String? {
    val byKey = validatedParameters().associateBy { it.key }
    values.forEach { (key, value) ->
        val parameter = byKey[key] ?: return "Unknown forced round end parameter: $key"
        if (!parameter.accepts(value)) return "Forced round end parameter $key does not accept $value"
    }
    return null
}
