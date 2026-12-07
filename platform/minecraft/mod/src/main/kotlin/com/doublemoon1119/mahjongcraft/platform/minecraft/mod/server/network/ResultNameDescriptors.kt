package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.ResultNamesPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.toResultNameDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.AuthoritativeStatePersistence
import kotlin.uuid.Uuid

/**
 * 各場對局結果聊天使用的名稱描述，在揭曉局結算與公告終局時記下，送出結果時一起送給還沒收過的連線。
 *
 * - 描述取自記下當下的對局：AI 的座位順序與該場已授權的角色描述。同一場只記第一次，之後成員或選角改變不影響已記下的描述。
 * - 每個場地只保留最近一場的描述。清理延後到下一次記下任何場地的描述時：
 *   - 場地記下別場時換掉舊的一場。場地開了新的一場但還沒記下時，舊描述保留，查詢時以場次身分區分。
 *   - 已不存在的場地的描述在下一次記下時清掉。
 *
 * 只在伺服器主執行緒使用。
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

    /**
     * 一個場地最近一場的描述。
     *
     * @property key 場次身分。
     * @property payload 名稱描述。
     */
    private class Entry(val key: ResultMatchKey, val payload: ResultNamesPayload)

    /** 以場地索引的描述。 */
    private val descriptors = mutableMapOf<Uuid, Entry>()

    /**
     * 記下場地上一場對局的名稱描述。同一場已記下時不變；同時清掉已不存在的場地的描述。
     *
     * @param key 場次身分。
     * @param game 記下當下的對局。
     * @param venueIds 目前存在的場地。
     */
    fun remember(key: ResultMatchKey, game: Game, venueIds: Set<Uuid>) {
        descriptors.keys.retainAll(venueIds + game.id)
        if (descriptors[game.id]?.key == key) return
        val aiPlayerIds = game.aiPlayerIds.toList()
        val characters = characters()?.matchPlayers(game.matchId).orEmpty()
        val payload = ResultNamesPayload(
            aiPlayerIds = aiPlayerIds.map(Uuid::toString),
            players = aiPlayerIds.mapNotNull { id -> characters[id]?.toResultNameDto(id.toString()) },
        )
        descriptors[game.id] = Entry(key, payload)
    }

    /**
     * 取得場地上一場對局的名稱描述。
     *
     * @param venueId 場地。
     * @param key 場次身分。
     * @return 描述。沒有記下或場地已換成別場時為 `null`。
     */
    fun find(venueId: Uuid, key: ResultMatchKey): ResultNamesPayload? = descriptors[venueId]?.takeIf { it.key == key }?.payload

    /** 清除所有描述。換伺服器工作階段時呼叫。 */
    fun clear() {
        descriptors.clear()
    }

    /** 保存數量。 */
    companion object {
        /** 每條連線記下已收過名稱描述的場數，與客戶端保存名稱描述的場數相同。 */
        const val CAPACITY = 64
    }
}
