package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

/**
 * 依發生順序收集一次生命週期處理中的全部失敗，處理完才一次拋出。
 *
 * - 第一個失敗是主因，其餘依順序加為它的 suppressed，平鋪不巢狀；同一個例外實例只收一次，也不加到自己。
 * - 取消例外也一樣收集：生命週期與清理是同步的收尾，取消不能跳過後面的步驟。
 * - 內層以 [throwGroupIfAny] 拋出的 [WorldFailureGroup] 在外層展開成原本的各個失敗，不形成巢狀；其他例外自己已帶的 suppressed 保留不動。
 * - 同一個收集器只在一條執行緒上使用。
 */
internal class WorldFailures {
    /** 收到的失敗，依發生順序。 */
    private val failures = mutableListOf<Throwable>()

    /** @return 是否還沒有任何失敗。 */
    val isEmpty: Boolean get() = failures.isEmpty()

    /** @return 收到的失敗，依發生順序。 */
    val all: List<Throwable> get() = failures.toList()

    /**
     * 執行一個步驟；它拋出的任何失敗（包含取消例外）記下後繼續。
     *
     * @param action 要執行的步驟。
     */
    @Suppress("TooGenericExceptionCaught") // 收尾的每一步都要執行，任何失敗都記下後由最外層拋出。
    inline fun attempt(action: () -> Unit) {
        try {
            action()
        } catch (failure: Throwable) {
            add(failure)
        }
    }

    /**
     * 記下一個失敗。[WorldFailureGroup] 展開成它的各個失敗；同一個實例已記下時不重複。
     *
     * @param failure 失敗。
     */
    fun add(failure: Throwable) {
        if (failure is WorldFailureGroup) {
            failure.failures.forEach(::add)
        } else if (failures.none { it === failure }) {
            failures += failure
        }
    }

    /**
     * 最外層使用：有失敗時拋出第一個，其餘加為它的 suppressed。
     *
     * @throws Throwable 第一個失敗。
     */
    fun throwIfAny() {
        val first = failures.firstOrNull() ?: return
        failures.drop(1).forEach { other -> if (other !== first) first.addSuppressed(other) }
        throw first
    }

    /**
     * 內層使用：只有一個失敗時原樣拋出；有多個時拋出 [WorldFailureGroup]，由外層的收集器展開。
     *
     * @throws Throwable 唯一的失敗，或包含全部失敗的 [WorldFailureGroup]。
     */
    fun throwGroupIfAny() {
        when (failures.size) {
            0 -> return
            1 -> throw failures.single()
            else -> throw WorldFailureGroup(failures.toList())
        }
    }
}

/**
 * 內層收尾一次拋出的多個失敗。外層的 [WorldFailures] 把它展開成原本的各個失敗；沒有外層收集時，第一個失敗是它的原因，
 * 其餘是它的 suppressed。
 *
 * @property failures 依發生順序的失敗。
 */
internal class WorldFailureGroup(val failures: List<Throwable>) : RuntimeException("${failures.size} world lifecycle steps failed", failures.first()) {
    init {
        failures.drop(1).forEach(::addSuppressed)
    }
}
