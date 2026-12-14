package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.client.Minecraft
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Entity

/**
 * 本機玩家能與方塊互動的距離。
 *
 * @param client 目前客戶端。
 * @return 距離。沒有進行中的遊戲時為 null。
 */
fun blockInteractionReach(client: Minecraft): Double? = client.player?.blockInteractionRange()

/**
 * 伺服器上這位玩家能與方塊互動的距離。
 *
 * @param player 玩家。
 * @return 距離，以方塊為單位。
 */
fun blockInteractionReach(player: ServerPlayer): Double = player.blockInteractionRange()

/**
 * 本機玩家能與實體互動的距離。
 *
 * @param client 目前客戶端。
 * @return 距離。沒有進行中的遊戲時為 null。
 */
fun entityInteractionReach(client: Minecraft): Double? = client.player?.entityInteractionRange()

/**
 * 伺服器上這位玩家是否在原版允許的實體互動距離內，與原版處理實體互動封包時的判斷相同。
 *
 * @param player 玩家。
 * @param entity 被互動的實體。
 * @return 在距離內時為 true。
 */
fun canReachEntity(player: ServerPlayer, entity: Entity): Boolean = player.canInteractWithEntity(entity.boundingBox, ENTITY_REACH_MARGIN)

/** 原版處理實體互動封包時，在玩家實體互動距離之外額外容許的距離。 */
private const val ENTITY_REACH_MARGIN: Double = 1.0
