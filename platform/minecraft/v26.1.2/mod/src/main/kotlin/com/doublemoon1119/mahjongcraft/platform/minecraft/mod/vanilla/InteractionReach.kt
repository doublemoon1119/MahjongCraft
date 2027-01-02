package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Entity

/**
 * 伺服器上這位玩家能與方塊互動的距離。
 *
 * @param player 玩家。
 * @return 距離，以方塊為單位。
 */
fun blockInteractionReach(player: ServerPlayer): Double = player.blockInteractionRange()

/**
 * 伺服器上這位玩家是否在原版允許的實體互動距離內，與原版處理實體互動封包時的判斷相同。
 *
 * @param player 玩家。
 * @param entity 被互動的實體。
 * @return 在距離內時為 true。
 */
fun canReachEntity(player: ServerPlayer, entity: Entity): Boolean = player.isWithinEntityInteractionRange(entity.boundingBox, ENTITY_REACH_MARGIN)

/** 原版處理實體互動封包時，在玩家實體互動距離之外額外容許的距離。 */
private const val ENTITY_REACH_MARGIN: Double = 1.0
