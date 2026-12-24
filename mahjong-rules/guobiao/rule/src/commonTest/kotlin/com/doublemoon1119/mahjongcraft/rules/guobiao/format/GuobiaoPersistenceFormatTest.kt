package com.doublemoon1119.mahjongcraft.rules.guobiao.format

import com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence.GuobiaoOpeningFlowerProgressPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence.GuobiaoPendingFlowerReplacementPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence.GuobiaoRuleConfigPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence.toDomain
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoOpeningFlowerProgress
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoPendingFlowerReplacement
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoGameLength
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 國標麻將的存檔格式讀回後內容不變。 */
class GuobiaoPersistenceFormatTest {
    /** 規則設定的每個欄位與每種長度。 */
    @Test
    fun `the save format keeps every setting`() {
        val configs = GuobiaoGameLength.entries.map { GuobiaoRuleConfig(useFlowerTiles = false, optionalFlowerReplacement = true, minimumWinConstraint = 3, gameLength = it) } + GuobiaoRuleConfig()

        configs.forEach { config ->
            val json = Json.encodeToString(GuobiaoRuleConfigPersistenceDto.serializer(), config.toPersistenceDto())
            assertEquals(config, Json.decodeFromString(GuobiaoRuleConfigPersistenceDto.serializer(), json).toDomain())
        }
    }

    /** 開局詢問各家是否補花的進度。 */
    @Test
    fun `the save format keeps the opening flower progress`() {
        val progress = GuobiaoOpeningFlowerProgress(round = 2, keptPlayerIds = setOf(Uuid.random(), Uuid.random()), deferredFlowerIds = setOf(Uuid.random()))
        val json = Json.encodeToString(GuobiaoOpeningFlowerProgressPersistenceDto.serializer(), progress.toPersistenceDto())

        assertEquals(progress, Json.decodeFromString(GuobiaoOpeningFlowerProgressPersistenceDto.serializer(), json).toDomain())
    }

    /** 尚待補牌的進度。 */
    @Test
    fun `the save format keeps a pending flower`() {
        val pending = GuobiaoPendingFlowerReplacement(Uuid.random())
        val json = Json.encodeToString(GuobiaoPendingFlowerReplacementPersistenceDto.serializer(), pending.toPersistenceDto())

        assertEquals(pending, Json.decodeFromString(GuobiaoPendingFlowerReplacementPersistenceDto.serializer(), json).toDomain())
    }
}
