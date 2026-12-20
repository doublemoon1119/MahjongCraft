package com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence

import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
import kotlinx.serialization.Serializable

/** [SichuanAfterWin] 的persistence DTO。 */
@Serializable
enum class SichuanAfterWinPersistenceDto {
    /** 血戰到底。 */
    BLOOD_BATTLE,

    /** 血流成河。 */
    BLOOD_FLOW,

    /** 第一個人和牌就結束。 */
    ROUND_ENDS,
}
