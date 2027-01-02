package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.client.player.AbstractClientPlayer
import net.minecraft.world.phys.Vec3

/** 原版把披風直接移到定位的距離是 10 格，超過它就不會慢慢跟上。 */
private const val FAR_AWAY = 1000.0

/**
 * 把披風位置與前一刻位置都對齊到玩家目前的位置，並清除走路晃動，讓披風照原版靜止時的角度垂下。
 *
 * 原版沒有直接設定披風位置的方法，所以先移到遠處再移回來，兩次都直接到定位。
 */
internal fun AbstractClientPlayer.alignCloak() {
    xo = x
    yo = y
    zo = z
    val state = avatarState()
    state.tick(position().add(FAR_AWAY, FAR_AWAY, FAR_AWAY), Vec3.ZERO)
    state.tick(position(), Vec3.ZERO)
    // 第一次清除目前的晃動，第二次清除前一刻的。
    state.resetBob()
    state.resetBob()
}
