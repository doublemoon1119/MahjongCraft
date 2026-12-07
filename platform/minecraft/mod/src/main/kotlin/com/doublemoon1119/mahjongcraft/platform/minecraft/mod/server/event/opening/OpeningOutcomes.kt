package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

/** 一個開局的座位項目的結果。 */
internal enum class SeatOutcome {
    /** 這個開局沒有座位項目。 */
    None,

    /** 玩家已傳送到座位。 */
    Succeeded,

    /** 開始時場地已不是這個開局，沒有傳送。 */
    Skipped,

    /** 傳送時丟出例外。 */
    Failed,

    /** 項目被取消或放棄，沒有執行完。 */
    Cancelled,
}

/** 一個開局的牌牆項目的結果。擲骰與發牌依它決定時間錨點與發牌方式。 */
internal sealed interface WallOutcome {
    /**
     * 實體牌牆已開始呈現。
     *
     * @property time 牌牆開始呈現的遊戲時間。
     */
    data class Started(val time: Long) : WallOutcome

    /**
     * 這個開局沒有實體牌牆，桌上的牌牆已清除。
     *
     * @property time 清除完成的遊戲時間。
     */
    data class NoWall(val time: Long) : WallOutcome

    /**
     * 牌牆沒有呈現：失敗、放棄或沒有執行完。
     *
     * @property time 牌牆項目執行中失敗時的遊戲時間。結算時才補上的失敗沒有時間，為 null，由使用者取自己開始時的世界時間。
     */
    data class Failed(val time: Long?) : WallOutcome
}

/** 一個開局的擲骰項目的結果。只設定一次。 */
internal enum class DiceOutcome {
    /** 擲骰呈現已排完。 */
    Succeeded,

    /** 沒有擲骰呈現：略過、失敗、取消或放棄。 */
    Failed,
}
