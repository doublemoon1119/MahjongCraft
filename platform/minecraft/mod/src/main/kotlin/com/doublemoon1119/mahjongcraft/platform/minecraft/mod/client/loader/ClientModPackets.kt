package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader

/**
 * 只在用戶端使用的封包收送方式。
 *
 * 載入器的用戶端進入點安裝。尚未安裝就收送會丟出例外。
 */
object ClientModPackets {
    /** 收送方式與裝好之後要執行的動作。 */
    private val slot = ClientTransportSlot()

    /** 裝好的收送方式。尚未安裝時丟出例外。 */
    val transport: ClientPacketTransport
        get() = slot.transport

    /**
     * 安裝收送方式，之後執行 [afterInstalled] 排入的動作。
     *
     * @param transport 載入器的用戶端收送方式。
     */
    fun install(transport: ClientPacketTransport) {
        slot.install(transport)
    }

    /**
     * 在收送方式安裝之後執行 [action]，例如登記其他模組的用戶端接收器。已安裝時立刻執行。
     *
     * 各模組的用戶端進入點不保證在本模組之後執行，需要收送方式的登記經過這裡，不直接在進入點使用 [transport]。
     *
     * @param action 要執行的動作。
     */
    fun afterInstalled(action: () -> Unit) {
        slot.afterInstalled(action)
    }
}

/**
 * 用戶端收送方式的位置。[ClientModPackets] 直接交給它，測試可以單獨建立一份。
 *
 * - 安裝之前排入的動作在安裝時、收送方式已可讀取之後執行；安裝之後排入的立刻執行。
 */
internal class ClientTransportSlot {
    /** 裝好的收送方式。 */
    @Volatile
    private var installed: ClientPacketTransport? = null

    /** 裝好之後要執行的動作。 */
    private val afterInstall = AfterInstallActions()

    /** 裝好的收送方式。尚未安裝時丟出例外。 */
    val transport: ClientPacketTransport
        get() = checkNotNull(installed) { "Client packet transport is not installed" }

    /**
     * 裝上收送方式，再執行排入的動作。
     *
     * @param transport 收送方式。
     */
    fun install(transport: ClientPacketTransport) {
        installed = transport
        afterInstall.markInstalled()
    }

    /**
     * 裝好之後執行 [action]。已裝好時立刻執行。
     *
     * @param action 要執行的動作。
     */
    fun afterInstalled(action: () -> Unit) {
        afterInstall.run(action)
    }
}

/**
 * 等某件事裝好之後才執行的動作。已裝好時立刻執行，否則排到 [markInstalled] 時依排入順序執行，各執行一次。
 *
 * - 排入的動作丟錯時，其餘動作照樣執行；[markInstalled] 最後丟出第一個錯誤，其餘的附在它的 suppressed 上。
 * - 已裝好時立刻執行的動作丟錯，直接丟給排入它的呼叫端。
 */
internal class AfterInstallActions {
    /** 是否已裝好。 */
    private var installed = false

    /** 還沒執行的動作，依排入順序。 */
    private val pending = mutableListOf<() -> Unit>()

    /**
     * 裝好之後執行 [action]。
     *
     * @param action 要執行的動作。
     */
    fun run(action: () -> Unit) {
        val now = synchronized(this) {
            if (!installed) pending += action
            installed
        }
        if (now) action()
    }

    /**
     * 標記已裝好，執行排入的動作。之後再標記不會重複執行。
     *
     * @throws Throwable 排入的動作丟出的第一個錯誤，在所有動作都執行過之後丟出。
     */
    fun markInstalled() {
        val actions = synchronized(this) {
            installed = true
            pending.toList().also { pending.clear() }
        }
        var first: Throwable? = null
        actions.forEach { action ->
            try {
                action()
            } catch (failure: Throwable) {
                first?.addSuppressed(failure) ?: run { first = failure }
            }
        }
        first?.let { throw it }
    }
}
