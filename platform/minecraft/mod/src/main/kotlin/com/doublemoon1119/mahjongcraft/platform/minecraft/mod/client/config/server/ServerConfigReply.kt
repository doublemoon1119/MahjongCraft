package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.server

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigResponse

/** 一筆伺服器設定要求的結果。 */
internal sealed interface ServerConfigReply {
    /**
     * 伺服器已回覆。
     *
     * @property response 伺服器的回覆。
     */
    data class Received(val response: ServerConfigResponse) : ServerConfigReply

    /** 要求送不出去，或等不到回覆。不知道伺服器有沒有套用。 */
    data object Missing : ServerConfigReply
}
