package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

/** 牌譜回放畫面上按住滑鼠進行中的拖曳。同一時間最多只有一種。 */
internal enum class HistoryReplayDrag {
    /** 自由視角下左鍵轉動場景。 */
    SCENE,

    /** 某一家的視角下右鍵轉動鏡頭。 */
    TURN,

    /** 自由視角放大後右鍵平移場景。 */
    PAN,

    /** 拖曳進度條換步。 */
    PROGRESS,

    /** 拖曳交易列表的捲軸。 */
    LIST_BAR,
}
