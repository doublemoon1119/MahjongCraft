package com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0

import com.doublemoon1119.mahjongcraft.flow.common.game.event.PublicGameActionIds

/**
 * 所有規則共用的核心動作識別碼，與規則擴充動作使用同一套命名空間慣例。
 *
 * 公開事件也有的動作直接使用 [PublicGameActionIds] 的識別碼。
 */
object BuiltInGameActionIds {
    /** 吃。 */
    const val CHI: String = PublicGameActionIds.CHI

    /** 碰。 */
    const val PON: String = PublicGameActionIds.PON

    /** 明槓。 */
    const val KAN_OPEN: String = PublicGameActionIds.KAN_OPEN

    /** 暗槓。 */
    const val KAN_CLOSED: String = PublicGameActionIds.KAN_CLOSED

    /** 加槓。 */
    const val KAN_ADDED: String = PublicGameActionIds.KAN_ADDED

    /** 榮和。 */
    const val RON: String = PublicGameActionIds.RON

    /** 自摸。 */
    const val TSUMO: String = PublicGameActionIds.TSUMO

    /** 跳過。 */
    const val PASS: String = "mahjongcraft:pass"

    /** 捨牌。 */
    const val DISCARD: String = PublicGameActionIds.DISCARD

    /** 不屬於上列任何一種的動作。 */
    const val UNKNOWN: String = "mahjongcraft:action"
}
