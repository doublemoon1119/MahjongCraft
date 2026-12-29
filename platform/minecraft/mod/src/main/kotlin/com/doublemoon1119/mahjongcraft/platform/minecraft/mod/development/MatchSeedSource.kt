package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room

/** 開局沒有指定種子時決定對局種子，例如自動測試讓每次執行都打相同的牌局。正式遊戲不登記。 */
fun interface MatchSeedSource {
    /**
     * 決定接下來這一場的種子。
     *
     * @param room 要開局的房間。
     * @return 種子；null 時不決定，以安全亂數產生。
     */
    fun seedFor(room: Room): MatchSeed?
}
