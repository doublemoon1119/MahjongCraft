package com.doublemoon1119.mahjongcraft.rules.hongkong.format

import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.HongKongLiabilityPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.HongKongPassedClaimsPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.HongKongPassedOpeningFlowerWinPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.HongKongPassedWinsPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.HongKongPendingFlowerPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.HongKongRuleConfigPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.toDomain
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongLiability
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongLiabilityKind
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPassedClaims
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPassedWins
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPendingFlower
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongDiscardPayment
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongGameLength
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPointScale
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongScoreConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.tilesOf
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 香港麻將的存檔格式讀回後內容不變。 */
class HongKongPersistenceFormatTest {
    /** 規則設定的每個欄位與每種長度。 */
    @Test
    fun `the save format keeps every setting`() {
        val changed = HongKongRuleConfig(
            useFlowerTiles = false,
            multipleWinners = true,
            liability = false,
            dealerRepeats = true,
            minimumWinConstraint = 1,
            scoreConfig = HongKongScoreConfig(HongKongDiscardPayment.Shared, HongKongPointScale.FullSpicy),
        )

        (HongKongGameLength.entries.map { changed.copy(gameLength = it) } + HongKongRuleConfig()).forEach { config ->
            assertEquals(config, roundTrip(HongKongRuleConfigPersistenceDto.serializer(), config.toPersistenceDto()).toDomain())
        }
    }

    /** 補花進度、過水、放過的牌、放棄的花糊與包牌。 */
    @Test
    fun `the save format keeps the round data`() {
        val pending = HongKongPendingFlower(Uuid.random(), replacementsDue = 2, round = 3)
        val passed = HongKongPassedWins(tilesOf("9p1mE").toSet())

        assertEquals(pending, roundTrip(HongKongPendingFlowerPersistenceDto.serializer(), pending.toPersistenceDto()).toDomain())
        assertEquals(passed, roundTrip(HongKongPassedWinsPersistenceDto.serializer(), passed.toPersistenceDto()).toDomain())
        val claims = HongKongPassedClaims(tilesOf("5m9pE").toSet())
        assertEquals(claims, roundTrip(HongKongPassedClaimsPersistenceDto.serializer(), claims.toPersistenceDto()).toDomain())
        assertEquals(HongKongPassedOpeningFlowerWinPersistenceDto, roundTrip(HongKongPassedOpeningFlowerWinPersistenceDto.serializer(), HongKongPassedOpeningFlowerWinPersistenceDto))
        HongKongLiabilityKind.entries.forEach { kind ->
            listOf(RelativeDirection.Left, RelativeDirection.Across, RelativeDirection.Right).forEach { direction ->
                val liability = HongKongLiability(kind, direction)
                assertEquals(liability, roundTrip(HongKongLiabilityPersistenceDto.serializer(), liability.toPersistenceDto()).toDomain())
            }
        }
    }

    /** 編碼後再解碼。 */
    private fun <T> roundTrip(serializer: KSerializer<T>, value: T): T = Json.decodeFromString(serializer, Json.encodeToString(serializer, value))
}
