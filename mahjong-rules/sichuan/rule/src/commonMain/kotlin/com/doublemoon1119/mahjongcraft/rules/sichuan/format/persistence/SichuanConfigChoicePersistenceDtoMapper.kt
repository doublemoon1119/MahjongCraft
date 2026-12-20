package com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence

import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExchangeDirection
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSelfDrawBonus

/** 轉為persistence DTO。 */
internal fun SichuanAfterWin.toPersistenceDto(): SichuanAfterWinPersistenceDto = when (this) {
    SichuanAfterWin.BLOOD_BATTLE -> SichuanAfterWinPersistenceDto.BLOOD_BATTLE
    SichuanAfterWin.BLOOD_FLOW -> SichuanAfterWinPersistenceDto.BLOOD_FLOW
    SichuanAfterWin.ROUND_ENDS -> SichuanAfterWinPersistenceDto.ROUND_ENDS
}

/** 還原為規則設定值。 */
internal fun SichuanAfterWinPersistenceDto.toDomain(): SichuanAfterWin = when (this) {
    SichuanAfterWinPersistenceDto.BLOOD_BATTLE -> SichuanAfterWin.BLOOD_BATTLE
    SichuanAfterWinPersistenceDto.BLOOD_FLOW -> SichuanAfterWin.BLOOD_FLOW
    SichuanAfterWinPersistenceDto.ROUND_ENDS -> SichuanAfterWin.ROUND_ENDS
}

/** 轉為persistence DTO。 */
internal fun SichuanExchangeDirection.toPersistenceDto(): SichuanExchangeDirectionPersistenceDto = when (this) {
    SichuanExchangeDirection.RANDOM -> SichuanExchangeDirectionPersistenceDto.RANDOM
    SichuanExchangeDirection.NEXT_PLAYER -> SichuanExchangeDirectionPersistenceDto.NEXT_PLAYER
    SichuanExchangeDirection.OPPOSITE_PLAYER -> SichuanExchangeDirectionPersistenceDto.OPPOSITE_PLAYER
    SichuanExchangeDirection.PREVIOUS_PLAYER -> SichuanExchangeDirectionPersistenceDto.PREVIOUS_PLAYER
}

/** 還原為規則設定值。 */
internal fun SichuanExchangeDirectionPersistenceDto.toDomain(): SichuanExchangeDirection = when (this) {
    SichuanExchangeDirectionPersistenceDto.RANDOM -> SichuanExchangeDirection.RANDOM
    SichuanExchangeDirectionPersistenceDto.NEXT_PLAYER -> SichuanExchangeDirection.NEXT_PLAYER
    SichuanExchangeDirectionPersistenceDto.OPPOSITE_PLAYER -> SichuanExchangeDirection.OPPOSITE_PLAYER
    SichuanExchangeDirectionPersistenceDto.PREVIOUS_PLAYER -> SichuanExchangeDirection.PREVIOUS_PLAYER
}

/** 轉為persistence DTO。 */
internal fun SichuanSelfDrawBonus.toPersistenceDto(): SichuanSelfDrawBonusPersistenceDto = when (this) {
    SichuanSelfDrawBonus.ADD_BASE -> SichuanSelfDrawBonusPersistenceDto.ADD_BASE
    SichuanSelfDrawBonus.ADD_FAN -> SichuanSelfDrawBonusPersistenceDto.ADD_FAN
}

/** 還原為規則設定值。 */
internal fun SichuanSelfDrawBonusPersistenceDto.toDomain(): SichuanSelfDrawBonus = when (this) {
    SichuanSelfDrawBonusPersistenceDto.ADD_BASE -> SichuanSelfDrawBonus.ADD_BASE
    SichuanSelfDrawBonusPersistenceDto.ADD_FAN -> SichuanSelfDrawBonus.ADD_FAN
}
