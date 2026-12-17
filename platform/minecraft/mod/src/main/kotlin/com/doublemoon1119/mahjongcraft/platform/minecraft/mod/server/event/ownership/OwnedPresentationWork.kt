package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationEntryContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationServerThread

/**
 * 會掛起的對局呈現工作在開始確認歸屬之後可用的環境。每一段寫入經 [effect]，在效果區段內重新確認歸屬。
 *
 * @param W 呈現佇列擷取的伺服器執行緒型別。
 * @property context 項目的佇列環境。
 * @property owned 取得確認過的對局。不屬於這份工作時回傳 null。
 */
class OwnedPresentationWork<W : PresentationServerThread> internal constructor(
    private val context: PresentationEntryContext<W>,
    private val owned: () -> Game?,
) {
    /** 項目所屬 session 擷取的伺服器。 */
    val world: W get() = context.world

    /**
     * 在效果區段內確認場地仍屬於這份工作，再以確認時取得的對局執行 [block]。
     *
     * @param block 不掛起的寫入，收到確認過的對局。
     * @return 已執行時為 true。佇列已關閉或已截止，或場地已不屬於這份工作時為 false。
     */
    fun effect(block: (Game) -> Unit): Boolean {
        var game: Game? = null
        return context.effect(condition = { owned()?.also { game = it } != null }) { block(checkNotNull(game)) }
    }
}
