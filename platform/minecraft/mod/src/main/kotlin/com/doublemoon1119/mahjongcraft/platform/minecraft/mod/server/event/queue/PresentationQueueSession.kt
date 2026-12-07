package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import java.util.concurrent.locks.ReentrantLock

/** 佇列 session 的處理階段，只往後推進。 */
internal enum class QueueState {
    /** 接受加入。 */
    Open,

    /** 不再接受加入，仍執行結算。 */
    Closed,

    /** 退休執行者正在收集與結算。 */
    Retiring,

    /** 已退休，不再執行任何工作。 */
    Retired,
}

/** 世界處置的狀態，與 [QueueState] 分開，只在佇列鎖內以單一轉換改變。 */
internal enum class QueueDisposal {
    /** 世界運作中。 */
    Live,

    /** 致命錯誤後佇列已退休，世界仍運作；只有這個狀態允許重擺修復。 */
    FatalRetired,

    /** 取得獨佔的處置已完成（終態）。 */
    Disposed,

    /** 無法獨佔，截止後放棄（終態）。 */
    Abandoned,
    ;

    /** 是否為終態。 */
    val isTerminal: Boolean get() = this == Disposed || this == Abandoned
}

/** 一個被接受的項目的狀態。 */
internal enum class EntryState {
    /** 排隊中。 */
    Queued,

    /** 已認領並建立 job，尚未結算。 */
    Claimed,

    /** 結算動作執行中。 */
    Settling,

    /** 已結算。 */
    Settled,
}

/** 計時記錄的狀態。 */
internal enum class TimerState {
    /** 已排程，尚未到期也未取消。 */
    Pending,

    /** 已到期並交給派送。 */
    Fired,

    /** 已取消或在退休時處置。 */
    Disposed,
}

/**
 * 派送器排定的一次延遲。記錄在排程之前建立，所以回呼先於把手寫入時也能判斷終態。
 *
 * @property handle 排程的把手。排程返回後才寫入；記錄已是終態時不再保存。
 */
internal class TimerRecord {
    /** 目前狀態，只在佇列鎖內改變。 */
    var state: TimerState = TimerState.Pending

    /** 排程把手。 */
    var handle: DisposableHandle? = null
}

/**
 * 佇列中的一個被接受的項目。
 *
 * @param W 擷取的伺服器執行緒型別。
 * @property operation 診斷用的名稱。
 * @property admission 加入時準備好的本體與結算。
 */
internal class QueueEntry<W : PresentationServerThread>(
    val operation: String,
    val admission: PresentationAdmission<W>,
) {
    /** 目前狀態，只在佇列鎖內改變。 */
    var state: EntryState = EntryState.Queued

    /** 認領時建立的 job。 */
    var job: Job? = null

    /** 關閉或退休已要求取消；之後 `enterBody` 一律拒絕。 */
    var cancelRequested: Boolean = false
}

/**
 * 呈現佇列的一個 session：擷取的伺服器、項目、結算、喚醒擁有權、處置狀態與 session 自己的主執行緒工作。
 *
 * 欄位只在 [lock] 內改變；[state] 與 [disposal] 另外以 volatile 讓派送器在鎖外快速判斷截止。
 *
 * @param W 擷取的伺服器執行緒型別。
 * @property world 擷取的伺服器。
 */
internal class PresentationQueueSession<W : PresentationServerThread>(val world: W) {
    /** 加入、認領、喚醒、關閉、退休與結算登記的佇列鎖。 */
    val lock = ReentrantLock()

    /** 世界寫入、完整的結算、退休的狀態轉換與收尾都持有的效果鎖。鎖順序為效果鎖、佇列鎖、控制鎖。 */
    val effectLock = ReentrantLock()

    /** 排隊中的項目。 */
    val entries = ArrayDeque<QueueEntry<W>>()

    /** 已認領、尚未結算完成的項目。 */
    val claimed = LinkedHashSet<QueueEntry<W>>()

    /** 待在伺服器執行緒執行的結算。 */
    val settlements = ArrayDeque<QueueEntry<W>>()

    /** 已取得結算擁有權、動作還在執行的項目數。 */
    var settling: Int = 0

    /** session 自己的主執行緒工作。 */
    val taskQueue = ArrayDeque<Runnable>()

    /** 派送器排定、尚未到期或取消的延遲。 */
    val timers = HashSet<TimerRecord>()

    /** 最近一次取得的喚醒世代。 */
    var wakeGeneration: Long = 0L

    /** 擁有喚醒的世代；沒有已貼出的喚醒時為 null。 */
    var postedGeneration: Long? = null

    /** 處理階段。 */
    @Volatile
    var state: QueueState = QueueState.Open

    /** 世界處置狀態。 */
    @Volatile
    var disposal: QueueDisposal = QueueDisposal.Live

    /** 退休已收集項目；之後到達的完成回呼一律丟棄。 */
    var retireCollected: Boolean = false

    /** 致命錯誤後是否已排定退休。 */
    var fatalPending: Boolean = false

    /** 致命錯誤退休的期限。 */
    var fatalDeadline: TimerRecord? = null

    /** 致命錯誤退休的期限已到或無法排定；之後的 tick 結束不等結算清空就退休。 */
    var fatalDeadlinePassed: Boolean = false

    /** 處置者已開始取得效果鎖。之後伺服器執行緒不再等待效果鎖，改為讓處置者處理。只會由 false 變為 true。 */
    @Volatile
    var disposerArrived: Boolean = false

    /** 佇列的根 Job，不掛在任何外部 Job 之下。 */
    val rootJob: Job = SupervisorJob()

    /** session 的主執行緒派送器，由佇列在建立 session 時設定。 */
    lateinit var dispatcher: SessionMainDispatcher<W>

    /** 執行項目本體的 scope，由佇列在建立 session 時設定。 */
    lateinit var scope: CoroutineScope

    /** 等待佇列閒置或已認領項目結算完的掛起登記。 */
    val idleWaiters = ArrayList<IdleWaiter>()

    /**
     * 有效截止：佇列已達 [QueueState.Retiring]，或世界已處置或放棄。
     *
     * @return 已截止時為 true。
     */
    fun isCutOff(): Boolean = state >= QueueState.Retiring || disposal.isTerminal

    /**
     * 是否有待抽取的工作。在佇列鎖內呼叫。
     *
     * @return 開放時有排隊項目或結算，關閉時有結算為 true；已截止時為 false。
     */
    fun hasPendingWorkLocked(): Boolean {
        if (isCutOff()) return false
        return when (state) {
            QueueState.Open -> entries.isNotEmpty() || settlements.isNotEmpty()
            QueueState.Closed -> settlements.isNotEmpty()
            else -> false
        }
    }
}

/**
 * 一個等待佇列達到某個條件的登記。
 *
 * @property claimedOnly 只等已認領與結算清空（停機關閉後），否則也等排隊項目清空。
 * @property resume 條件成立時呼叫一次。
 */
internal class IdleWaiter(val claimedOnly: Boolean, val resume: () -> Unit)
