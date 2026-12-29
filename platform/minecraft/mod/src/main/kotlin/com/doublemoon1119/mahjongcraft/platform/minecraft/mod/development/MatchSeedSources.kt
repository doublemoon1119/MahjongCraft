package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import java.util.concurrent.CopyOnWriteArrayList

/** 登記的 [MatchSeedSource]，使用依登記順序第一個決定的種子。沒有登記時不決定。 */
class MatchSeedSources : MatchSeedSource {
    /** 依登記順序詢問的來源。 */
    private val sources = CopyOnWriteArrayList<MatchSeedSource>()

    /**
     * 登記一個來源。
     *
     * @param source 要登記的來源。
     */
    fun register(source: MatchSeedSource) {
        sources += source
    }

    override fun seedFor(room: Room): MatchSeed? = sources.firstNotNullOfOrNull { it.seedFor(room) }
}
