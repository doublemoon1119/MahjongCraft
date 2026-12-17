package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.participant.ResultNamesPayload

/**
 * 客戶端收到的局結算與終局結果，決定哪些要印成聊天。只在客戶端主執行緒使用。
 *
 * - 狀態屬於收包的那條連線。收到另一條連線的封包時，先清掉舊連線的全部狀態。
 * - 局結算分兩包到達：身分包記成待配對，緊接著的正文包與它配成一筆後清掉待配對。沒有待配對身分的正文丟棄。
 * - 同一場的局結算只印比印過的更大的序號；同一場的終局只印一次。重送不會重印。
 * - 名稱描述與去重紀錄各保留最近 [CAPACITY] 場，不因桌子顯示、回房或移除而清除。
 */
class ClientResultInbox {
    /** 目前狀態所屬的連線。 */
    private var connection: Any? = null

    /** 等待正文的局結算身分。 */
    private var pendingRound: RoundResultKey? = null

    /** 各場印過的最大局結算序號，依第一次收到的順序排列。 */
    private val printedRounds = LinkedHashMap<ResultMatchKey, Int>()

    /** 印過終局的場次，依收到的順序排列。 */
    private val printedMatches = LinkedHashSet<ResultMatchKey>()

    /** 各場的名稱描述，依收到的順序排列。 */
    private val names = LinkedHashMap<ResultMatchKey, ResultNamesPayload>()

    /**
     * 記下一筆局結算的身分，等待緊接著的正文。
     *
     * @param connection 收包的連線。
     * @param key 局結算的身分。取代還沒配對的舊身分。
     */
    fun receiveRoundIdentity(connection: Any, key: RoundResultKey) {
        switchTo(connection)
        pendingRound = key
    }

    /**
     * 收到局結算正文，與待配對的身分配成一筆。不論是否要印，待配對的身分都會清掉。
     *
     * @param connection 收包的連線。
     * @return 要印的局結算身分。沒有待配對身分或已印過時為 `null`。
     */
    fun receiveRoundBody(connection: Any): RoundResultKey? {
        switchTo(connection)
        val key = pendingRound ?: return null
        pendingRound = null
        val printed = printedRounds[key.match]
        if (printed != null && key.sequence <= printed) return null
        printedRounds.remove(key.match)
        printedRounds[key.match] = key.sequence
        trim(printedRounds.keys)
        return key
    }

    /**
     * 收到終局結果。
     *
     * @param connection 收包的連線。
     * @param key 終局所屬的場次身分。
     * @return 這一場的終局還沒印過時為 `true`。
     */
    fun receiveMatch(connection: Any, key: ResultMatchKey): Boolean {
        switchTo(connection)
        if (!printedMatches.add(key)) return false
        trim(printedMatches)
        return true
    }

    /**
     * 記下一場的名稱描述。
     *
     * @param connection 收包的連線。
     * @param key 場次身分。
     * @param payload 名稱描述。
     */
    fun receiveNames(connection: Any, key: ResultMatchKey, payload: ResultNamesPayload) {
        switchTo(connection)
        names.remove(key)
        names[key] = payload
        trim(names.keys)
    }

    /**
     * 取得一場的名稱描述。
     *
     * @param key 場次身分。
     * @return 名稱描述。沒有收到或已淘汰時為 `null`。
     */
    fun names(key: ResultMatchKey): ResultNamesPayload? = names[key]

    /** 清除所有狀態。連線結束時呼叫。 */
    fun clear() {
        connection = null
        pendingRound = null
        printedRounds.clear()
        printedMatches.clear()
        names.clear()
    }

    /**
     * 收到另一條連線的封包時，清掉舊連線的狀態。
     *
     * @param connection 收包的連線。
     */
    private fun switchTo(connection: Any) {
        if (this.connection === connection) return
        clear()
        this.connection = connection
    }

    /**
     * 只保留最近 [CAPACITY] 場。
     *
     * @param keys 依收到順序排列的場次。
     */
    private fun trim(keys: MutableSet<ResultMatchKey>) {
        while (keys.size > CAPACITY) keys.remove(keys.first())
    }

    /** 保存數量。 */
    companion object {
        /** 名稱描述與去重紀錄各自保留的場數，與伺服器記下每條連線已收過名稱描述的場數相同。 */
        const val CAPACITY = 64
    }
}
