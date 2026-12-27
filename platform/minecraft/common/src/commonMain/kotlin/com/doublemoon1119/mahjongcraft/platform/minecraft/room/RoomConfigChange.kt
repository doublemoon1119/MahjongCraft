package com.doublemoon1119.mahjongcraft.platform.minecraft.room

/** 房主以指令要求的一次房間設定修改。文字是指令輸入的內容，尚未確認有效。 */
sealed interface RoomConfigChange {
    /**
     * 換成另一條規則。
     *
     * @property token 規則的簡短文字或完整 ID。
     */
    data class Rule(val token: String) : RoomConfigChange

    /**
     * 換成目前規則的另一個玩法。
     *
     * @property token 玩法的簡短文字或完整 ID。
     */
    data class Variant(val token: String) : RoomConfigChange

    /**
     * 修改目前規則的一個設定。
     *
     * @property token 設定的簡短文字或完整 ID。
     * @property values 要設定的值，依輸入順序排列。只有多選的設定可以有多個。
     */
    data class Setting(val token: String, val values: List<String>) : RoomConfigChange

    /** 回到目前規則的預設值，保留玩法。 */
    data object Reset : RoomConfigChange
}
