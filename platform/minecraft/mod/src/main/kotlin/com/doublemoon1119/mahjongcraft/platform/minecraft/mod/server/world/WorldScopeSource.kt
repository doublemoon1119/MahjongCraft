package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world

import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolution
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.get
import net.minecraft.server.MinecraftServer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.reflect.KClass

/**
 * 每次開啟存檔的 Koin scope 的來源物件。
 *
 * - 帶著這次開啟的伺服器，scope 內以它提供 `MinecraftServer`。
 * - 保存開啟時組成、只能寫入一次的胡牌後續判定；scope 內的判定定義讀取它，尚未寫入時立即拋出例外。
 * - 保存開發工具準備階段提供的物件，每個型別只能寫入一次；開發工具的 scope 定義以型別讀取，尚未提供時立即拋出例外。
 * - 收集組裝結束時要執行的動作：scope 定義為了避開建構時的依賴循環而延後取得的物件，在組裝結束時一次取得，之後不再向容器取物件。
 *
 * @property server 這次開啟的伺服器。
 */
@MahjongCraftPlatformApi
class WorldScopeSource(val server: MinecraftServer) {
    /** 開啟時組成的胡牌後續判定。尚未組成時為 null。 */
    private val winRoundContinuation = AtomicReference<WinRoundContinuationResolution?>(null)

    /** 開發工具準備階段提供的物件，以型別索引。 */
    private val prepared = ConcurrentHashMap<KClass<*>, Any>()

    /** 組裝結束時要執行的動作，依登記順序。組裝結束後為 null。 */
    private var assemblyActions: MutableList<() -> Unit>? = mutableListOf()

    /** 組裝完成、發布前綁定的執行環境。綁定前為 null，綁定後不再改變。 */
    @Volatile
    var runtime: OpenWorld? = null
        private set

    /**
     * 綁定這次開啟的執行環境。只在組裝完成、發布之前呼叫一次。
     *
     * @param runtime 這次開啟的執行環境。
     */
    internal fun bindRuntime(runtime: OpenWorld) {
        check(this.runtime == null) { "The runtime of this world is already bound" }
        this.runtime = runtime
    }

    /**
     * 寫入開啟時組成的胡牌後續判定。
     *
     * @param resolution 已凍結的判定。
     * @throws IllegalStateException 已經寫入過時拋出。
     */
    fun completeWinRoundContinuation(resolution: WinRoundContinuationResolution) {
        check(winRoundContinuation.compareAndSet(null, resolution)) { "The win round continuation of this world is already assembled" }
    }

    /**
     * 讀取開啟時組成的胡牌後續判定。
     *
     * @return 已凍結的判定。
     * @throws IllegalStateException 尚未組成時拋出：建立用例之前必須先組成判定。
     */
    fun winRoundContinuation(): WinRoundContinuationResolution = checkNotNull(winRoundContinuation.get()) { "The win round continuation of this world is read before it is assembled" }

    /**
     * 登記組裝結束時要執行的動作。組裝已經結束時立即執行。
     *
     * @param action 動作，例如取得延後的依賴。
     */
    fun afterAssembly(action: () -> Unit) {
        val pending = synchronized(this) { assemblyActions?.also { it += action } }
        if (pending == null) action()
    }

    /**
     * 結束組裝：先關閉待執行清單，再依登記順序執行組裝結束時的動作。只由開存檔流程在發布前呼叫一次。
     *
     * 任一動作拋出時，略過之後的動作並往外傳；不可重試。
     *
     * @throws IllegalStateException 已經結束過時拋出。
     */
    fun completeAssembly() {
        val actions = synchronized(this) { checkNotNull(assemblyActions) { "The assembly of this world is already complete" }.also { assemblyActions = null } }
        actions.forEach { it() }
    }

    /**
     * 寫入開發工具準備階段提供的物件。
     *
     * @param T 物件型別。
     * @param type 物件型別。
     * @param instance 物件。
     * @throws IllegalStateException 這個型別已經寫入過時拋出。
     */
    fun <T : Any> prepare(type: KClass<T>, instance: T) {
        check(prepared.putIfAbsent(type, instance) == null) { "${type.simpleName} is already prepared for this world" }
    }

    /**
     * 讀取開發工具準備階段提供的物件。
     *
     * @param T 物件型別。
     * @param type 物件型別。
     * @return 準備階段提供的物件。
     * @throws IllegalStateException 準備階段沒有提供這個型別時拋出。
     */
    fun <T : Any> prepared(type: KClass<T>): T = checkNotNull(preparedOrNull(type)) { "${type.simpleName} was not prepared for this world" }

    /**
     * 讀取開發工具準備階段提供的物件。
     *
     * @param T 物件型別。
     * @param type 物件型別。
     * @return 準備階段提供的物件；沒有提供這個型別時為 null。
     */
    fun <T : Any> preparedOrNull(type: KClass<T>): T? {
        @Suppress("UNCHECKED_CAST") // prepare 以同一個型別放入。
        return prepared[type] as T?
    }
}
