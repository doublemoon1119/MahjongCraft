package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 改變自己的對局數據公開與分享狀態的動作。 */
@Serializable
enum class StatisticsSharingActionDto {
    /** 在聊天室分享目前的條件。 */
    @SerialName("share")
    SHARE,

    /** 停止分享，先前的分享立即失效。 */
    @SerialName("stop_sharing")
    STOP_SHARING,

    /** 改為所有玩家都能查看。 */
    @SerialName("make_public")
    MAKE_PUBLIC,

    /** 改為只有自己能查看，先前的分享立即失效。 */
    @SerialName("make_private")
    MAKE_PRIVATE,
}
