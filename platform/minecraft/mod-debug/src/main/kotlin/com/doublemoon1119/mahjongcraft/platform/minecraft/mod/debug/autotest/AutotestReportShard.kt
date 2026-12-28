package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.serialization.Serializable

/**
 * 分成幾份執行的自動測試中，一份報告是第幾份。各份的報告合起來才看得出每個步驟是否都執行過。
 *
 * @property index 第幾份，從 1 起算。
 * @property count 總份數。
 * @property preparationStepIds 其他步驟需要的步驟，可以在幾份中都執行。取自步驟的宣告，不看實際的分配。其他步驟只能在一份執行。
 */
@Serializable
internal data class AutotestReportShard(val index: Int, val count: Int, val preparationStepIds: List<String>)
