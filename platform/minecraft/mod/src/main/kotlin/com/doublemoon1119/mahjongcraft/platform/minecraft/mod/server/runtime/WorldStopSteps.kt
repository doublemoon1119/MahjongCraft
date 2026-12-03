package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.ServerStopRunner.StopStep

/**
 * 開發工具在組裝時附加給一次開啟存檔的關服收尾步驟，依登記順序保存。只經由 [WorldAssembly.registerStopSteps] 加入。
 */
internal class WorldStopSteps {
    /** 一般步驟。 */
    private val steps = mutableListOf<StopStep>()

    /** 最後步驟。 */
    private val finalSteps = mutableListOf<StopStep>()

    /** 依登記順序的一般步驟。 */
    val ordinary: List<StopStep>
        get() = synchronized(this) { steps.toList() }

    /** 依登記順序的最後步驟。 */
    val final: List<StopStep>
        get() = synchronized(this) { finalSteps.toList() }

    /**
     * 加入一組步驟。
     *
     * @param steps 一般步驟。
     * @param finalSteps 最後步驟。
     */
    fun add(steps: List<StopStep>, finalSteps: List<StopStep>) {
        synchronized(this) {
            this.steps += steps
            this.finalSteps += finalSteps
        }
    }
}
