package com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0

/**
 * 規則或自動操作違反契約時中斷當次流程，不把矛盾當成一般非法請求。
 *
 * 規則與擴充的計算也可以丟出它，要求以規則錯誤中止對局，例如 [com.doublemoon1119.mahjongcraft.flow.server.api.settlement.v0]
 * 的結算輔助發現規則回傳的結算不合法時。
 *
 * 已完成的權威寫入不會回滾。中止的依據依丟出的位置而定：
 *
 * - 在交易內通過資格檢查後丟出時，捕捉它的用例以那筆交易讀到的對局中止；對局已被取代時中止不採用。
 * - 由協調器的命令或推進保護層捕捉時，依目前仍屬同一場次的狀態中止對局。
 * - 自動操作擷取或計算決策時失敗，只在權威對局仍是擷取時的對局時中止。
 *
 * @property reasonId 規則中立的終止原因。
 * @param diagnostic 僅供伺服器診斷的說明，不直接傳給參與者。
 * @param cause 引起違反的例外，例如規則程式的驗證失敗。不是由例外引起時為 null。
 */
class RuleContractViolationException(
    val reasonId: String,
    diagnostic: String,
    cause: Throwable? = null,
) : IllegalStateException(diagnostic, cause)
