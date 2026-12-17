package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.event.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.v0.GameEventContext
import net.minecraft.server.MinecraftServer
import java.util.concurrent.atomic.AtomicReference

/** 將事件情境轉換為目前有效的 Minecraft server。 */
object GameEventContexts {
    /**
     * 取得事件產生時所屬的 Minecraft server。
     *
     * 情境只在產生它的伺服器 session 仍然有效時可轉換。換世界或伺服器停止後會拒絕，避免第三方
     * 把舊事件誤用到新的 server。
     *
     * @param context 要驗證並轉換的事件情境。
     * @return 產生事件時的 Minecraft server。
     * @throws IllegalStateException 情境沒有對應的有效 server session 時拋出。
     */
    @JvmStatic
    fun server(context: GameEventContext): MinecraftServer {
        val binding = activeBinding.get()
            ?: error("Game event context does not belong to an active Minecraft server session")
        check(binding.isValid(context)) {
            "Game event context does not belong to the active Minecraft server session"
        }
        return binding.serverProvider()
    }

    /**
     * 安裝目前 session 的轉換綁定，取代之前的綁定。只由伺服器 session 的生命週期呼叫。
     *
     * @param serverProvider 取得此 session 所屬的伺服器。不得改為動態查詢另一個 session。
     * @param isValid 驗證情境是否仍屬於有效 session。
     * @return 這次的綁定，解除時傳給 [clear]。
     */
    @JvmSynthetic
    internal fun install(
        serverProvider: () -> MinecraftServer,
        isValid: (GameEventContext) -> Boolean,
    ): Binding = Binding(serverProvider, isValid).also(activeBinding::set)

    /**
     * 只在目前的綁定仍是 [binding] 時清除它；之後安裝的綁定不受影響。只由伺服器 session 的生命週期呼叫，可從任何執行緒呼叫。
     *
     * @param binding [install] 回傳的綁定。
     */
    @JvmSynthetic
    internal fun clear(binding: Binding) {
        activeBinding.compareAndSet(binding, null)
    }

    /**
     * 一個 session 的 server 與情境驗證函式，也是解除時的登記身分。
     *
     * @property serverProvider 取得綁定時所屬的 Minecraft server。
     * @property isValid 驗證情境是否仍屬於目前 session。
     */
    internal class Binding(
        val serverProvider: () -> MinecraftServer,
        val isValid: (GameEventContext) -> Boolean,
    )

    /** 原子發布的目前 session 原生伺服器綁定。 */
    private val activeBinding = AtomicReference<Binding?>(null)
}
