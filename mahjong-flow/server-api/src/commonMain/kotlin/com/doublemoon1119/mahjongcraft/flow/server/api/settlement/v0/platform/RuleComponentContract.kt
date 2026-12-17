package com.doublemoon1119.mahjongcraft.flow.server.api.settlement.v0.platform

import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/**
 * 執行一段套用或驗證規則組件結果的步驟。組件不符合契約時以規則契約失敗中止本局。
 *
 * 未登記、對象不符、不適用目前規則、缺少必要值或預期舊值已過時的組件都屬於這類失敗，
 * 不當成一般非法請求，也不寫入任何一半的結果。
 *
 * @param T 步驟結果型別。
 * @param source 診斷訊息使用的來源名稱。
 * @param block 套用或驗證組件的步驟。
 * @return 步驟結果。
 * @throws RuleContractViolationException 組件不符合契約時。
 */
@MahjongCraftPlatformApi
inline fun <T> requireValidRuleComponents(source: String, block: () -> T): T = try {
    block()
} catch (failure: IllegalArgumentException) {
    throw RuleContractViolationException(
        reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED,
        diagnostic = "$source produced invalid components: ${failure.message}",
        cause = failure,
    )
}
