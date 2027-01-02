package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.world.InteractionResult

/**
 * 已處理這次互動，並播放揮手動作。
 *
 * @param isClientSide 目前是否在用戶端。
 * @return 互動結果。
 */
fun handledInteraction(isClientSide: Boolean): InteractionResult = if (isClientSide) InteractionResult.SUCCESS else InteractionResult.SUCCESS_SERVER
