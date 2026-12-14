package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

import java.util.concurrent.ConcurrentLinkedQueue

/** 測試用的伺服器執行緒：建立它的執行緒就是伺服器執行緒，貼出與執行的回呼由測試決定何時執行。 */
internal class FakeServerThread : PresentationServerThread {
    /** 伺服器執行緒。 */
    private val owner = Thread.currentThread()

    /** 已貼出的回呼。 */
    private val posted = ConcurrentLinkedQueue<Runnable>()

    /** 其他執行緒請求執行的回呼。 */
    private val executed = ConcurrentLinkedQueue<Runnable>()

    /** 不為 null 時，貼出丟出這個失敗。 */
    @Volatile
    var postFailure: Throwable? = null

    override val isCurrentThread: Boolean get() = Thread.currentThread() === owner

    /** 已貼出、尚未執行的回呼數。 */
    val postedCount: Int get() = posted.size

    override fun post(task: Runnable) {
        postFailure?.let { throw it }
        posted += task
    }

    override fun execute(task: Runnable) {
        if (isCurrentThread) task.run() else executed += task
    }

    /** 執行目前貼出的回呼，以及其他執行緒請求的回呼。 */
    fun runPosted() {
        runExecuted()
        repeat(posted.size) { posted.poll()?.run() }
        runExecuted()
    }

    /** 丟棄已貼出、尚未執行的回呼，模擬貼出的喚醒沒有到達。 */
    fun dropPosted() {
        posted.clear()
    }

    /** 執行其他執行緒請求的回呼。 */
    fun runExecuted() {
        while (true) executed.poll()?.run() ?: return
    }
}
