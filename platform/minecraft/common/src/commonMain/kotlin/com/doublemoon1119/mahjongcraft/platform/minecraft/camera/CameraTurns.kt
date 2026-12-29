package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import kotlin.math.floor

/**
 * 把轉的角度換成轉完朝向相同、不超過半圈的角度，例如 270 度換成 -90 度。
 *
 * @param degrees 角度。
 * @return 大於等於 -180、小於 180 的角度。
 */
internal fun shortestTurn(degrees: Double): Double = degrees - FULL_TURN * floor(degrees / FULL_TURN + 0.5)

/** 轉一圈的角度。 */
private const val FULL_TURN: Double = 360.0
