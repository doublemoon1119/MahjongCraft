package com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol

import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExchangeDirection
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSelfDrawBonus

/** 轉為網路 DTO。 */
internal fun SichuanAfterWin.toDto(): SichuanAfterWinDto = when (this) {
    SichuanAfterWin.BLOOD_BATTLE -> SichuanAfterWinDto.BLOOD_BATTLE
    SichuanAfterWin.BLOOD_FLOW -> SichuanAfterWinDto.BLOOD_FLOW
    SichuanAfterWin.ROUND_ENDS -> SichuanAfterWinDto.ROUND_ENDS
}

/** 還原為規則設定值。 */
internal fun SichuanAfterWinDto.toDomain(): SichuanAfterWin = when (this) {
    SichuanAfterWinDto.BLOOD_BATTLE -> SichuanAfterWin.BLOOD_BATTLE
    SichuanAfterWinDto.BLOOD_FLOW -> SichuanAfterWin.BLOOD_FLOW
    SichuanAfterWinDto.ROUND_ENDS -> SichuanAfterWin.ROUND_ENDS
}

/** 轉為網路 DTO。 */
internal fun SichuanExchangeDirection.toDto(): SichuanExchangeDirectionDto = when (this) {
    SichuanExchangeDirection.RANDOM -> SichuanExchangeDirectionDto.RANDOM
    SichuanExchangeDirection.NEXT_PLAYER -> SichuanExchangeDirectionDto.NEXT_PLAYER
    SichuanExchangeDirection.OPPOSITE_PLAYER -> SichuanExchangeDirectionDto.OPPOSITE_PLAYER
    SichuanExchangeDirection.PREVIOUS_PLAYER -> SichuanExchangeDirectionDto.PREVIOUS_PLAYER
}

/** 還原為規則設定值。 */
internal fun SichuanExchangeDirectionDto.toDomain(): SichuanExchangeDirection = when (this) {
    SichuanExchangeDirectionDto.RANDOM -> SichuanExchangeDirection.RANDOM
    SichuanExchangeDirectionDto.NEXT_PLAYER -> SichuanExchangeDirection.NEXT_PLAYER
    SichuanExchangeDirectionDto.OPPOSITE_PLAYER -> SichuanExchangeDirection.OPPOSITE_PLAYER
    SichuanExchangeDirectionDto.PREVIOUS_PLAYER -> SichuanExchangeDirection.PREVIOUS_PLAYER
}

/** 轉為網路 DTO。 */
internal fun SichuanSelfDrawBonus.toDto(): SichuanSelfDrawBonusDto = when (this) {
    SichuanSelfDrawBonus.ADD_BASE -> SichuanSelfDrawBonusDto.ADD_BASE
    SichuanSelfDrawBonus.ADD_FAN -> SichuanSelfDrawBonusDto.ADD_FAN
}

/** 還原為規則設定值。 */
internal fun SichuanSelfDrawBonusDto.toDomain(): SichuanSelfDrawBonus = when (this) {
    SichuanSelfDrawBonusDto.ADD_BASE -> SichuanSelfDrawBonus.ADD_BASE
    SichuanSelfDrawBonusDto.ADD_FAN -> SichuanSelfDrawBonus.ADD_FAN
}
