@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime

/**
 * 讓自動測試在存檔執行環境組裝時登記監聽器，確認開服之後才發生的事件送到這一次開啟的存檔。
 *
 * - debug 的世界掛鉤在每次組裝時呼叫 [opened]，排在本體的登記之後、發布之前。
 * - 沒有測試在等待時不做任何事。
 */
internal object AutotestWorldOpenings {
    /** 下一次組裝時要登記的監聽器。沒有測試在等待時為 null。 */
    @Volatile private var pending: ((WorldRuntime) -> Unit)? = null

    /**
     * 在下一次組裝的執行環境登記監聽器。只套用一次。
     *
     * @param register 在執行環境登記監聽器。
     */
    fun onNextOpening(register: (WorldRuntime) -> Unit) {
        pending = register
    }

    /** 取消還沒套用的登記。 */
    fun cancel() {
        pending = null
    }

    /**
     * 組裝執行環境時呼叫，套用等待中的登記。
     *
     * @param runtime 正在組裝的執行環境。
     */
    fun opened(runtime: WorldRuntime) {
        val register = pending ?: return
        pending = null
        register(runtime)
    }
}
