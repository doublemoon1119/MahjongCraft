package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.client.player.AbstractClientPlayer

/** 把披風位置與前一刻位置都對齊到玩家目前的位置，並清除走路晃動，讓披風照原版靜止時的角度垂下。 */
internal fun AbstractClientPlayer.alignCloak() {
    xCloak = x
    yCloak = y
    zCloak = z
    xCloakO = x
    yCloakO = y
    zCloakO = z
    xo = x
    yo = y
    zo = z
    bob = 0f
    oBob = 0f
}
