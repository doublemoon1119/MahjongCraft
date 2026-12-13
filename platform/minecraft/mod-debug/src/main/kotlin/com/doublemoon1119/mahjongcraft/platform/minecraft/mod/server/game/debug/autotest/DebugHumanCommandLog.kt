package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AdoptedHumanCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.HumanCommandObserver
import kotlin.uuid.Uuid

/**
 * 讓自動測試讀取一場對局中被採用的真人命令與它們的來源。
 *
 * - 依場次記錄，保留最近 [MAX_MATCHES] 場；更早的場次被捨棄。
 * - 回報在交易鎖內同步發生（見 [HumanCommandObserver]），所以回房之後讀到的紀錄已包含這一場的每一次採用。
 */
internal class DebugHumanCommandLog : HumanCommandObserver {
    /** 各場次的紀錄，依最早記錄的順序。 */
    private val byMatch = object : LinkedHashMap<Uuid, MutableList<AdoptedHumanCommand>>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Uuid, MutableList<AdoptedHumanCommand>>?): Boolean = size > MAX_MATCHES
    }

    @Synchronized
    override fun onAdopted(command: AdoptedHumanCommand) {
        byMatch.getOrPut(command.matchId) { mutableListOf() } += command
    }

    /**
     * 一場對局中被採用的真人命令。
     *
     * @param matchId 場次。
     * @return 依採用順序的命令；沒有紀錄時為空。
     */
    @Synchronized
    fun commands(matchId: Uuid): List<AdoptedHumanCommand> = byMatch[matchId]?.toList().orEmpty()

    /** [MAX_MATCHES] 所在的伴生物件。 */
    private companion object {
        /** 保留紀錄的場次數。 */
        const val MAX_MATCHES = 16
    }
}
