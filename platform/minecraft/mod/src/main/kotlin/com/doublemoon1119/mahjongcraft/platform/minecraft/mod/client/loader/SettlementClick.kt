package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader

import net.minecraft.world.phys.Vec3

/**
 * 滑鼠模式中最近一次點擊結算面板。
 *
 * @property count 點過幾次，次數改變表示又點了一次。
 * @property playing 是否正在打這一場。旁觀時為 false。
 * @property direction 點擊當下游標從鏡頭看出去的方向。還沒點過時為 null。
 */
data class SettlementClick(val count: Int, val playing: Boolean, val direction: Vec3?)
