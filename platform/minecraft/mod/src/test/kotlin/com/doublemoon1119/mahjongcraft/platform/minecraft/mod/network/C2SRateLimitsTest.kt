package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.format.protocol.config.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.RoomActionDto
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledNetworkDtos
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證一般客戶端要求的大小限制容納得下實際送出的完整內容。 */
class C2SRateLimitsTest {
    /** 每個內建規則的完整房間設定都在房間操作的大小上限內，並保留一半以上的餘裕。 */
    @Test
    fun `room settings for every bundled rule fit the room action limit`() {
        val registries = DefaultNetworkDtoRegistries().also(::registerBundledNetworkDtos)
        val json = NetworkJson(registries)

        listOf(RiichiRuleConfig(), ThreePlayerRiichiRuleConfig(), TaiwanRuleConfig()).forEach { ruleConfig ->
            val action = RoomActionDto.UpdateConfig(Uuid.random().toString(), GameConfig(ruleConfig).toDto(registries))
            val bytes = json.encodeToString(RoomActionDto.serializer(), action).toByteArray(Charsets.UTF_8).size

            assertTrue(bytes * 2 <= C2SRateLimits.ROOM_ACTION_BYTES, "$ruleConfig uses $bytes bytes")
        }
    }
}
