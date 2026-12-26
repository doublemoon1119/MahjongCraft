package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration

/** 大牌演出使用的聲音 ID。預設引用原版的聲音，資源包可以單獨替換。 */
object WinShowcaseSounds {
    /** 煙火升空的聲音。 */
    const val FIREWORK_LAUNCH: String = "mahjongcraft:win_showcase.firework_launch"

    /** 點火的聲音。 */
    const val IGNITION: String = "mahjongcraft:win_showcase.ignition"

    /** 引信燃燒的聲音。 */
    const val FUSE: String = "mahjongcraft:win_showcase.fuse"

    /** 爆炸的聲音。 */
    const val EXPLOSION: String = "mahjongcraft:win_showcase.explosion"

    /** 牌型名稱出現時的聲音。 */
    const val TITLE_REVEAL: String = "mahjongcraft:win_showcase.title_reveal"

    /** 全部聲音事件的完整 ID。 */
    val ALL: List<String> = listOf(FIREWORK_LAUNCH, IGNITION, FUSE, EXPLOSION, TITLE_REVEAL)
}
