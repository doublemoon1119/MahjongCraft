package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.text

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.VanillaUtil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** @return Minecraft 用於介面動畫的單調時鐘目前時間，以 [VanillaUtil.getMillis] 為準。這是介面計時的時鐘實作。 */
@Suppress("DirectSystemTime")
internal fun measuringTimeNow(): Duration = VanillaUtil.getMillis().milliseconds
