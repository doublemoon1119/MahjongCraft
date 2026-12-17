package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

/**
 * 等待期間世界怎麼前進，見 [waitUntil]。
 */
internal sealed interface WorldPace {
    /** 世界照常運行，等條件成立。 */
    data object Running : WorldPace

    /**
     * 世界停在觀察暫停中：條件不成立時推進一刻再停住，見 [stepHeldWorldUntil]。
     *
     * @property subject 要觀察的對象，寫入等待紀錄與失敗原因。
     * @property maxTicks 最多推進的刻數。
     */
    data class Held(val subject: String, val maxTicks: Long) : WorldPace
}
