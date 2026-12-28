package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

/** 其他步驟需要的步驟的識別碼，供 [AutotestStep.requires] 使用。 */
internal object AutotestStepIds {
    /** 放下共用的牌桌並開局。 */
    const val TABLE: String = "table"

    /** 在背景產生測試牌譜。 */
    const val HISTORY_FIXTURES: String = "history-fixtures"
}
