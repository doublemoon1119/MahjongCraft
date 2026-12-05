package com.doublemoon1119.mahjongcraft.flow.server.game.service

import kotlin.uuid.Uuid

/**
 * 公告已結束對局的終局結果，讓結果開始送到該場的真人參與者。
 *
 * 由平台實作。終局提交只把結果固定在對局上；同步最終桌況之後由這裡公告，公告之前不送出終局結果。返回時已依規則送出或留待重試。
 */
fun interface MatchResultAnnouncer {
    /**
     * 公告一場對局的終局結果。場地已不是這一場或已公告過時不做任何事。
     *
     * @param venueId 場地。
     * @param matchId 結束的場次。
     */
    suspend fun announce(venueId: Uuid, matchId: Uuid)

    /** 預設實作。 */
    companion object {
        /** 不公告的實作，供不需要送出結果的對局執行環境（例如產生牌譜）使用。 */
        val NONE: MatchResultAnnouncer = MatchResultAnnouncer { _, _ -> }
    }
}
