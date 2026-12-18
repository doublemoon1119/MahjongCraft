package com.doublemoon1119.mahjongcraft.rules.sichuan.format

import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.SichuanRuleConfigPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.toDomain
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol.SichuanRuleConfigDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol.toDomain
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol.toSichuanDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExchangeDirection
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanGameLength
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanScoreConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSelfDrawBonus
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanVariant
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證四川麻將規則設定經過網路與存檔格式後不變。 */
class SichuanConfigFormatTest {
    /** 每個欄位都改成非預設值，避免漏傳的欄位剛好等於預設值。 */
    private val config = SichuanRuleConfig(
        variant = SichuanVariant.DISCARD_THREE,
        afterWin = SichuanAfterWin.BLOOD_FLOW,
        voidSuit = false,
        sevenPairs = false,
        heavenlyAndEarthlyWins = true,
        exchangeDirection = SichuanExchangeDirection.OPPOSITE_PLAYER,
        kanTransfer = false,
        kanRefundWhenNotReady = false,
        flowerPigCheck = false,
        notReadyCheck = false,
        passedWinRestriction = false,
        minimumWinConstraint = 1,
        scoreConfig = SichuanScoreConfig(baseScore = 5, fanCap = 4, selfDrawBonus = SichuanSelfDrawBonus.ADD_FAN, initialScore = 100),
        gameLength = SichuanGameLength(totalRounds = 8),
        multiRonPolicy = MultiRonPolicy(doubleRonResolution = RonResolution.NEAREST_WINNER, tripleRonResolution = RonResolution.NEAREST_WINNER),
    )

    /** 網路格式來回一次後設定相同。 */
    @Test
    fun `the network format keeps every setting`() {
        val json = Json.encodeToString(SichuanRuleConfigDto.serializer(), config.toSichuanDto())

        assertEquals(config, Json.decodeFromString(SichuanRuleConfigDto.serializer(), json).toDomain())
    }

    /** 存檔格式來回一次後設定相同。 */
    @Test
    fun `the save format keeps every setting`() {
        val json = Json.encodeToString(SichuanRuleConfigPersistenceDto.serializer(), config.toPersistenceDto())

        assertEquals(config, Json.decodeFromString(SichuanRuleConfigPersistenceDto.serializer(), json).toDomain())
    }

    /** 每個選項的每個值都能在兩種格式間來回。 */
    @Test
    fun `every choice survives both formats`() {
        val configs = SichuanVariant.entries.map { SichuanRuleConfig(variant = it) } +
            SichuanAfterWin.entries.map { SichuanRuleConfig(afterWin = it) } +
            SichuanExchangeDirection.entries.map { SichuanRuleConfig(exchangeDirection = it) } +
            SichuanSelfDrawBonus.entries.map { SichuanRuleConfig(scoreConfig = SichuanScoreConfig(selfDrawBonus = it)) }

        configs.forEach { value ->
            assertEquals(value, value.toSichuanDto().toDomain())
            assertEquals(value, value.toPersistenceDto().toDomain())
        }
    }
}
