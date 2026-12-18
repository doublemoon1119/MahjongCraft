package com.doublemoon1119.mahjongcraft.rules.sichuan.format

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.SichuanKanPaymentsPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.SichuanVoidSuitPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.toDomain
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.toSichuanVoidSuitDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanKanPayment
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanKanPayments
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 四川麻將規則資料的存檔格式來回轉換。 */
class SichuanComponentFormatTest {
    /** 每種定缺花色存檔後還原相同。 */
    @Test
    fun `void suit round trips`() {
        Tile.Suit.entries.forEach { suit ->
            val json = Json.encodeToString(SichuanVoidSuitPersistenceDto.serializer(), suit.toSichuanVoidSuitDto())
            assertEquals(suit, Json.decodeFromString(SichuanVoidSuitPersistenceDto.serializer(), json).toDomain())
        }
    }

    /** 槓錢紀錄存檔後依原順序還原。 */
    @Test
    fun `kan payments round trip`() {
        val receiver = Uuid.random()
        val payments = SichuanKanPayments(
            payments = listOf(
                SichuanKanPayment(receiver, Uuid.random(), mapOf(Uuid.random() to 2, Uuid.random() to 2)),
                SichuanKanPayment(Uuid.random(), Uuid.random(), mapOf(receiver to 2)),
            ),
        )

        val json = Json.encodeToString(SichuanKanPaymentsPersistenceDto.serializer(), payments.toPersistenceDto())

        assertEquals(payments, Json.decodeFromString(SichuanKanPaymentsPersistenceDto.serializer(), json).toDomain())
    }
}
