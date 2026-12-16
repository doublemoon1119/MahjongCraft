package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import kotlin.uuid.Uuid

/**
 * 案例開始時讀到的房間，用來判斷之後讀到的房間是不是同一間、有沒有別人的場次回到過這間房。
 *
 * 對局結束回到房間時，房間的上一場換成結束的那一場，設定換成那一場的設定。案例記下自己每一場回到房間時會帶回的設定，
 * 房間的設定與記下的不同時表示之後還有人改過設定，不算案例的房間。
 *
 * @property instanceId 案例開始時房間的實例識別碼。房間解散後重開會換一個。
 * @property lastMatchId 案例開始時房間記下的上一場。
 * @property config 案例開始時房間的設定，也是收拾時要換回的設定。
 */
internal class CaseRoomBaseline(val instanceId: Uuid, val lastMatchId: Uuid?, val config: GameConfig) {
    /**
     * 房間仍是案例開始時的樣子：同一間、沒有任何一場回到過、設定沒變。
     *
     * @param room 目前的房間。
     * @return 沒有變時為 true。
     */
    fun isUntouched(room: Room?): Boolean = room != null && room.admission.instanceId == instanceId && room.lastMatchId == lastMatchId && room.gameConfig == config

    /**
     * 房間是案例開始時那一間，最後回到房間的是案例自己的場次，而且設定仍是那一場帶回的設定。
     *
     * @param room 目前的房間。
     * @param returnConfigs 案例的場次各自回到房間時會帶回的設定，見 [returnConfig]。
     * @return 是案例的場次回到這間房、之後沒人改過設定時為 true。
     */
    fun cameBackFromCase(room: Room?, returnConfigs: Map<Uuid, GameConfig>): Boolean {
        val lastMatchId = room?.lastMatchId ?: return false
        return room.admission.instanceId == instanceId && returnConfigs[lastMatchId] == room.gameConfig
    }

    /**
     * 案例可以在這間房開局：房間沒變，或案例自己的場次回到這間房之後沒人改過。其他情況（換了房間、別人的場次回到過、
     * 有人改過設定）不開，否則收拾時可能把案例開始時的設定蓋掉不屬於案例的變更。
     *
     * @param room 目前的房間。
     * @param returnConfigs 案例的場次各自回到房間時會帶回的設定。
     * @return 可以開局時為 true。
     */
    fun allowsStart(room: Room?, returnConfigs: Map<Uuid, GameConfig>): Boolean = isUntouched(room) || cameBackFromCase(room, returnConfigs)

    companion object {
        /**
         * 以案例開始時讀到的房間建立。收拾時換回的是步驟開始時記下的設定，所以兩者必須相同。
         *
         * @param room 案例開始時的房間。
         * @param stepConfig 步驟開始時記下的設定。
         * @return 這間房的基準。房間的設定與 [stepConfig] 不同（步驟開始之後有人改過）時為 null。
         */
        fun of(room: Room, stepConfig: GameConfig): CaseRoomBaseline? = CaseRoomBaseline(
            instanceId = room.admission.instanceId,
            lastMatchId = room.lastMatchId,
            config = room.gameConfig,
        ).takeIf { room.gameConfig == stepConfig }

        /**
         * 對局結束回到房間時，房間會帶回的設定。對局中不會改變。
         *
         * @param game 對局。
         * @return 帶回的設定。
         */
        fun returnConfig(game: Game): GameConfig = GameConfig(ruleConfig = game.tableState.config, flowConfig = game.flowConfig)
    }
}
