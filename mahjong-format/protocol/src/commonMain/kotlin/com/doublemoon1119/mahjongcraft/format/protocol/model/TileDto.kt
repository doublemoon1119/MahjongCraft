package com.doublemoon1119.mahjongcraft.format.protocol.model

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [Tile] 的網路 DTO。地區限定牌種（如花牌）一律以 [Extension] 承載穩定牌種 ID。
 */
@Serializable
@SerialName("tile")
sealed interface TileDto {
    /**
     * 數字牌的網路 DTO，包含花色與牌面數值。
     *
     * @property suit 牌的花色。
     * @property value 數字牌的牌面數值。
     */
    @Serializable
    @SerialName("numeric")
    data class Numeric(val suit: SuitDto, val value: Int) : TileDto

    /**
     * Extension 網路 DTO。
     *
     * @property typeId 擴充類型識別碼。
     */
    @Serializable
    @SerialName("extension")
    data class Extension(val typeId: String) : TileDto

    /** 風牌與三元牌的 DTO 變體。 */
    @Serializable
    @SerialName("honor")
    sealed interface Honor : TileDto {
        /** 東風。 */
        @Serializable
        @SerialName("east")
        data object East : Honor

        /** 南風。 */
        @Serializable
        @SerialName("south")
        data object South : Honor

        /** 西風。 */
        @Serializable
        @SerialName("west")
        data object West : Honor

        /** 北風。 */
        @Serializable
        @SerialName("north")
        data object North : Honor

        /** 紅中。 */
        @Serializable
        @SerialName("red")
        data object Red : Honor

        /** 發財。 */
        @Serializable
        @SerialName("green")
        data object Green : Honor

        /** 白板。 */
        @Serializable
        @SerialName("white")
        data object White : Honor
    }
}
