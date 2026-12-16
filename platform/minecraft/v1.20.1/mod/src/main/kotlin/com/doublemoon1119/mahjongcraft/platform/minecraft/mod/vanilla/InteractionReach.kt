package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.GameType

/**
 * 伺服器上這位玩家能與方塊互動的距離。
 *
 * @param player 玩家。
 * @return 距離，以方塊為單位。
 */
fun blockInteractionReach(player: ServerPlayer): Double = if (player.gameMode.gameModeForPlayer == GameType.CREATIVE) CREATIVE_BLOCK_REACH else BLOCK_REACH

/** 一般模式下與方塊互動的距離。 */
private const val BLOCK_REACH = 4.5

/** 創造模式下與方塊互動的距離。 */
private const val CREATIVE_BLOCK_REACH = 5.0

/**
 * 伺服器上這位玩家是否在原版允許的實體互動距離內，與原版處理實體互動封包時的判斷相同。
 *
 * @param player 玩家。
 * @param entity 被互動的實體。
 * @return 在距離內時為 true。
 */
fun canReachEntity(player: ServerPlayer, entity: Entity): Boolean = entity.boundingBox.distanceToSqr(player.eyePosition) < MAX_ENTITY_INTERACTION_DISTANCE_SQR

/** 原版處理實體互動封包時允許的距離平方（6 格）。 */
private const val MAX_ENTITY_INTERACTION_DISTANCE_SQR: Double = 36.0
