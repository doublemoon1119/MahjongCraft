package com.doublemoon1119.mahjongcraft.format.protocol.model

import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [MeldType] 的網路 DTO。 */
@Serializable
@SerialName("meld_type")
sealed interface MeldTypeDto {
    /** 吃牌形成的面子。 */
    @Serializable
    @SerialName("chi")
    data object Chi : MeldTypeDto

    /** 碰牌形成的面子。 */
    @Serializable
    @SerialName("pon")
    data object Pon : MeldTypeDto

    /** 以其他玩家的牌完成的明槓。 */
    @Serializable
    @SerialName("open_kan")
    data object OpenKan : MeldTypeDto

    /** 以手牌完成的暗槓。 */
    @Serializable
    @SerialName("closed_kan")
    data object ClosedKan : MeldTypeDto

    /** 將既有碰子加牌升級為槓。 */
    @Serializable
    @SerialName("added_kan")
    data object AddedKan : MeldTypeDto

    /**
     * Extension 網路 DTO。
     *
     * @property typeId 擴充類型識別碼。
     */
    @Serializable
    @SerialName("extension")
    data class Extension(val typeId: String) : MeldTypeDto
}
