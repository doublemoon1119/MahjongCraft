package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.showcase

/** 宣傳截圖載入的 debug 場景名稱，不含命名空間與規則前綴。 */
internal object ShowcaseScenarios {
    /** 打到中盤、牌河有牌、對家立直的場景。 */
    const val MIDGAME = "showcase_midgame"

    /** 同一桌剛摸到和牌張的場景。 */
    const val WIN = "showcase_tsumo"

    /** 與中盤相同的牌河，四家都有像樣的手牌，兩家聽牌，旁觀時使用。 */
    const val SPECTATE = "showcase_spectate"
}
