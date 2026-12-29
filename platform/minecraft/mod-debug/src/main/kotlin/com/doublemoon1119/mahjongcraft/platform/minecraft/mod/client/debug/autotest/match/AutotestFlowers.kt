package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import kotlin.uuid.Uuid

/**
 * 各家已亮出的花牌張數。
 *
 * @param tableId 牌桌。
 * @param flowerAreaId 規則放花牌的區域。
 * @return 以玩家識別碼對應張數。沒有對局時為空。
 */
internal suspend fun revealedFlowerCounts(tableId: Uuid, flowerAreaId: String): Map<Uuid, Int> = AutotestWorldServices.services().gameRepository.getGame(tableId)?.tableState?.players
    ?.associate { player -> player.id to player.tileAreas[flowerAreaId]?.tiles.orEmpty().size }
    .orEmpty()
