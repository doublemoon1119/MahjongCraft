package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.RemovedMatchClearListener
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

/** 讓自動測試確認一場被移除的對局確實執行了清除。記下這次存檔開啟後每一次清除的場地與場次。 */
internal class DebugRemovedMatchClears : RemovedMatchClearListener {
    /** 已清除的場地與場次。 */
    private val cleared: MutableSet<Pair<Uuid, Uuid>> = ConcurrentHashMap.newKeySet()

    override fun cleared(venueId: Uuid, matchId: Uuid) {
        cleared += venueId to matchId
    }

    /**
     * 這一場是否已清除。
     *
     * @param venueId 場地。
     * @param matchId 場次。
     * @return 已清除時為 true。
     */
    fun wasCleared(venueId: Uuid, matchId: Uuid): Boolean = (venueId to matchId) in cleared
}
