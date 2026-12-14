package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate

import net.minecraft.server.MinecraftServer

/**
 * 一個版本可以在伺服器主執行緒上造成的刻速干擾，供自動測試的加速步驟使用。
 *
 * @property name 干擾名稱。
 * @property reason 擁有者預期記下的失效原因。
 * @property runsSprintTick 之後的主迴圈是否走 sprint 分支（要另外確認 sprint 分支的 hook 有觸發）。
 * @property action 在伺服器主執行緒上造成干擾；做完即恢復原狀，或由原版自己結束（例如 sprint）。
 */
internal data class TickRateInterferenceCase(val name: String, val reason: String, val runsSprintTick: Boolean, val action: (MinecraftServer) -> Unit)
