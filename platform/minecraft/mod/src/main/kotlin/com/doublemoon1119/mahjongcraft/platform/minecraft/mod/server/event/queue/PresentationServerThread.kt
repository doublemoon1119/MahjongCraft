package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

/**
 * 呈現佇列在一個 session 中使用的伺服器執行緒。session 開始時擷取，之後不經任何 holder 重新查詢。
 *
 * - [post] 排一個在下一次處理伺服器工作時執行的回呼，對應 Minecraft 的 `tell`。失敗時丟出例外。
 * - [execute] 請伺服器盡快在它的執行緒執行回呼；已在伺服器執行緒時可以直接執行。
 */
interface PresentationServerThread {
    /** 目前的執行緒是否就是這個伺服器的執行緒。 */
    val isCurrentThread: Boolean

    /**
     * 排入一個稍後在伺服器執行緒執行的回呼，不在呼叫中執行。
     *
     * @param task 要執行的回呼。
     */
    fun post(task: Runnable)

    /**
     * 請伺服器在它的執行緒執行回呼。
     *
     * @param task 要執行的回呼。
     */
    fun execute(task: Runnable)
}
