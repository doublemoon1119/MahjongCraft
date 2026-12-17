package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.AuthoritativeStatePersistence
import com.doublemoon1119.mahjongcraft.platform.minecraft.participant.ResultNamesPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.participant.toResultNameDto
import kotlin.uuid.Uuid

/**
 * 各場對局結果聊天使用的名稱描述，在揭曉局結算與收下終局時記下，送出結果時一起送給還沒收過的連線。
 *
 * - 描述依對局保存的 AI 名單順序列出 AI，並附上該場已授權的角色描述。同一場只記第一次，之後成員或選角改變不影響已記下的描述。
 * - 每個場地可以同時保留多場的描述，以場次身分區分。結果交付不再保留一場時以 [forget] 移除；換伺服器工作階段時全部清掉。
 *
 * [describe] 可在任何執行緒呼叫；其他方法只在伺服器主執行緒使用。
 *
 * @property characters 讀取目前的角色選擇與各場固定的角色描述。沒有保存 session 時為 null。
 */
class ResultNameDescriptors internal constructor(private val characters: () -> AiCharacterMetadata?) {
    /**
     * 從權威狀態保存讀取角色描述。
     *
     * @param persistence 該場已授權的角色描述。
     */
    constructor(persistence: AuthoritativeStatePersistence) : this({ persistence.characterSnapshot()?.characters })

    /** 以場地與場次身分索引的描述。 */
    private val descriptors = mutableMapOf<Uuid, MutableMap<ResultMatchKey, ResultNamesPayload>>()

    /**
     * 以對局保存的 AI 名單順序與目前的角色描述建立名稱描述，不記下。
     *
     * @param game 對局。
     * @return 名稱描述。
     */
    fun describe(game: Game): ResultNamesPayload {
        val aiPlayerIds = game.aiPlayerIds.toList()
        val characters = characters()?.matchPlayers(game.matchId).orEmpty()
        return ResultNamesPayload(
            aiPlayerIds = aiPlayerIds.map(Uuid::toString),
            players = aiPlayerIds.mapNotNull { id -> characters[id]?.toResultNameDto(id.toString()) },
        )
    }

    /**
     * 記下指定場次對局目前的名稱描述。同一場已記下時不變。
     *
     * @param key 場次身分。
     * @param game 記下當下的對局。
     */
    fun remember(key: ResultMatchKey, game: Game) {
        if (find(game.id, key) != null) return
        pin(game.id, key, describe(game))
    }

    /**
     * 記下一場已凍結的名稱描述。同一場已記下時不變。
     *
     * @param venueId 場地。
     * @param key 場次身分。
     * @param payload 名稱描述。
     */
    fun pin(venueId: Uuid, key: ResultMatchKey, payload: ResultNamesPayload) {
        descriptors.getOrPut(venueId) { mutableMapOf() }.getOrPut(key) { payload }
    }

    /**
     * 取得指定場次的名稱描述。
     *
     * @param venueId 場地。
     * @param key 場次身分。
     * @return 描述。沒有記下時為 `null`。
     */
    fun find(venueId: Uuid, key: ResultMatchKey): ResultNamesPayload? = descriptors[venueId]?.get(key)

    /**
     * 移除指定場次的名稱描述。
     *
     * @param venueId 場地。
     * @param key 場次身分。
     */
    fun forget(venueId: Uuid, key: ResultMatchKey) {
        val matches = descriptors[venueId] ?: return
        matches -= key
        if (matches.isEmpty()) descriptors -= venueId
    }

    /** 清除所有描述。換伺服器工作階段時呼叫。 */
    fun clear() {
        descriptors.clear()
    }

    /** 保存數量與預設描述。 */
    companion object {
        /** 每條連線記下已收過名稱描述的場數，與客戶端保存名稱描述的場數相同。 */
        const val CAPACITY = 64

        /**
         * 只有 AI 名單、沒有角色描述的名稱描述。客戶端以預設名稱顯示 AI。
         *
         * @param aiPlayerIds 對局的 AI，依對局保存的順序。
         * @return 名稱描述。
         */
        fun withoutCharacters(aiPlayerIds: List<Uuid>): ResultNamesPayload = ResultNamesPayload(aiPlayerIds = aiPlayerIds.map(Uuid::toString), players = emptyList())
    }
}
