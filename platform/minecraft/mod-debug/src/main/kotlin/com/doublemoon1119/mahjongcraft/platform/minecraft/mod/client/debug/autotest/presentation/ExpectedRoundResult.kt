package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestClientResultEvent
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultKindDto
import net.minecraft.client.multiplayer.ClientPacketListener

/**
 * 客戶端應該正好收到的一筆流局結算。
 *
 * @property key 伺服器收下的局結算。
 * @property connection 案例開始時客戶端的連線。
 * @property gameId 這筆結算所屬的場地。
 * @property reasonId 這一局的流局理由。
 */
internal class ExpectedRoundResult(
    val key: RoundResultKey,
    val connection: ClientPacketListener?,
    val gameId: String,
    val reasonId: String,
) {
    /**
     * 事件是否正好是這筆結算的身分、配對到它而且屬於這個場地、這個流局理由的正文、它的聊天訊息，依序、都在 [connection] 上。
     *
     * @param events 事件，依收到的順序。
     * @return 符合時為 true。
     */
    fun matches(events: List<AutotestClientResultEvent>): Boolean {
        if (events.size != 3 || events.any { it.connection !== connection }) return false
        val (identity, body, line) = events
        return identity is AutotestClientResultEvent.Identity &&
            identity.key == key &&
            body is AutotestClientResultEvent.Body &&
            body.key == key &&
            body.gameId == gameId &&
            body.kind == RoundResultKindDto.DRAW &&
            body.outcomeId == reasonId &&
            line is AutotestClientResultEvent.Line &&
            line.key == key
    }
}
