package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.development

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultPayloadDto
import net.minecraft.client.multiplayer.ClientPacketListener

/**
 * 開發工具觀察客戶端收到的局結算。都在客戶端主執行緒、收包的連線仍是目前的連線時呼叫，依連線上的收包順序。
 *
 * - 呼叫時不可丟錯，也不可改變收到的內容。
 */
interface ClientResultObserver {
    /**
     * 收到一筆局結算的身分。
     *
     * @param connection 收包的連線。
     * @param key 身分。
     */
    fun roundIdentityReceived(connection: ClientPacketListener, key: RoundResultKey)

    /**
     * 收到一筆局結算的正文，在配對與顯示之前。
     *
     * @param connection 收包的連線。
     * @param key 配對到的身分。沒有可配對的身分時為 null，正文不顯示。
     * @param body 收到的正文。
     */
    fun roundBodyReceived(connection: ClientPacketListener, key: RoundResultKey?, body: RoundResultPayloadDto)

    /**
     * 一筆局結算的聊天訊息已交給聊天欄顯示。
     *
     * @param connection 收包的連線。
     * @param key 身分。
     */
    fun roundLineShown(connection: ClientPacketListener, key: RoundResultKey)
}
