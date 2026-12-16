package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證本人手牌排列紀錄的線路契約。 */
class HandOrderPayloadDtoTest {
    /** 開始接收紀錄的封包可以往返。 */
    @Test
    fun `reset survives serialization round trip`() {
        val payload = HandOrderResetPayloadDto(
            venueId = "00000000-0000-0000-0000-000000000001",
            epoch = 4L,
            matchId = "00000000-0000-0000-0000-000000000002",
            openingGeneration = 3L,
            logId = "00000000-0000-0000-0000-000000000003",
            firstSequence = 7L,
            backfill = false,
        )

        assertEquals(payload, Json.decodeFromString(HandOrderResetPayloadDto.serializer(), Json.encodeToString(HandOrderResetPayloadDto.serializer(), payload)))
    }

    /** 項目封包可以往返，立牌的空格保留為 null。 */
    @Test
    fun `entry survives serialization round trip`() {
        val payload = HandOrderEntryPayloadDto(
            venueId = "00000000-0000-0000-0000-000000000001",
            epoch = 4L,
            logId = "00000000-0000-0000-0000-000000000003",
            sequence = 8L,
            effectiveGameTime = 120L,
            standingTileIds = listOf("00000000-0000-0000-0000-000000000004", null),
            drawnTileId = null,
            unsortedTileIds = listOf("00000000-0000-0000-0000-000000000005"),
        )

        assertEquals(payload, Json.decodeFromString(HandOrderEntryPayloadDto.serializer(), Json.encodeToString(HandOrderEntryPayloadDto.serializer(), payload)))
    }
}
