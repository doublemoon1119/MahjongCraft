package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.result

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey

/** [DebugResultMarkers] 送出標記之前要等交付排出的結果。 */
internal sealed interface DebugResultMarkerTarget {
    /**
     * 一筆局結算。
     *
     * @property key 局結算。
     */
    data class Round(val key: RoundResultKey) : DebugResultMarkerTarget

    /**
     * 一場的終局。
     *
     * @property match 場次。
     */
    data class MatchFinal(val match: ResultMatchKey) : DebugResultMarkerTarget
}
