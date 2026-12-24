package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft

/** 國標麻將房間設定欄位與選項的完整 ID。選項放在所屬欄位的路徑底下。 */
object GuobiaoGameConfigIds {
    /** 局數欄位。 */
    const val GAME_LENGTH: String = "mahjongcraft:guobiao/config/game_length"

    /** 打 1 局的選項。 */
    const val GAME_LENGTH_1: String = "mahjongcraft:guobiao/config/game_length/1"

    /** 打 4 局的選項。 */
    const val GAME_LENGTH_4: String = "mahjongcraft:guobiao/config/game_length/4"

    /** 打 8 局的選項。 */
    const val GAME_LENGTH_8: String = "mahjongcraft:guobiao/config/game_length/8"

    /** 打 16 局的選項。 */
    const val GAME_LENGTH_16: String = "mahjongcraft:guobiao/config/game_length/16"

    /** 起和番數欄位。 */
    const val MINIMUM_FAN: String = "mahjongcraft:guobiao/config/minimum_fan"

    /** 使用花牌欄位。 */
    const val USE_FLOWER_TILES: String = "mahjongcraft:guobiao/config/use_flower_tiles"

    /** 可以不補花欄位。 */
    const val OPTIONAL_FLOWER_REPLACEMENT: String = "mahjongcraft:guobiao/config/optional_flower_replacement"
}
