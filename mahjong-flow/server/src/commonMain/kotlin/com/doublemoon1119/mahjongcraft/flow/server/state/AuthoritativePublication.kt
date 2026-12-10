package com.doublemoon1119.mahjongcraft.flow.server.state

import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.StateFlow

/**
 * [AuthoritativeStateStore] 對外發布的值。store 只在一個來源上發布，[AuthoritativeStateStore.state] 與
 * [AuthoritativeStateStore.published] 都由它投影，兩者不會不一致。
 */
internal sealed interface AuthoritativePublication {
    /**
     * 執行中的發布。以參照比較：每次發布換新實例，即使內容相同，發布端的比較交換也能分辨退休是否已經發生。
     *
     * @property published 目前狀態與它的載入代數。
     */
    class Live(val published: PublishedAuthoritativeState) : AuthoritativePublication

    /** 執行階段已退休：之後讀到空狀態，不再有發布。 */
    data object Retired : AuthoritativePublication
}

/** 退休之後 [AuthoritativeStateStore.published] 的值：空狀態，載入代數與任何執行中的代數都不同。 */
internal val RETIRED_PUBLISHED_STATE: PublishedAuthoritativeState = PublishedAuthoritativeState(
    loadGeneration = -1L,
    snapshot = AuthoritativeStateSnapshot(),
    arrivalSequences = emptyMap(),
)

/** @return 這次發布對外的狀態與載入代數；退休時為 [RETIRED_PUBLISHED_STATE]。 */
internal fun AuthoritativePublication.publishedState(): PublishedAuthoritativeState = when (this) {
    is AuthoritativePublication.Live -> published
    AuthoritativePublication.Retired -> RETIRED_PUBLISHED_STATE
}

/**
 * 把發布來源投影成唯讀的 [StateFlow]：值相等的連續投影只發出一次，與 [StateFlow] 的合併規則相同。
 *
 * @param T 投影的型別。
 * @property source 發布來源。
 * @property project 由發布取出對外的值。
 */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
internal class ProjectedStateFlow<T>(
    private val source: StateFlow<AuthoritativePublication>,
    private val project: (AuthoritativePublication) -> T,
) : StateFlow<T> {
    override val value: T
        get() = project(source.value)

    override val replayCache: List<T>
        get() = listOf(value)

    override suspend fun collect(collector: FlowCollector<T>): Nothing {
        var hasLast = false
        var last: T? = null
        source.collect { publication ->
            val next = project(publication)
            if (!hasLast || last != next) {
                hasLast = true
                last = next
                collector.emit(next)
            }
        }
    }
}
