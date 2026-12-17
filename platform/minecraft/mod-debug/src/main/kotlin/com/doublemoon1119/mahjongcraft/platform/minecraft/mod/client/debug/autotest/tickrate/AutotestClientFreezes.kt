package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate

import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.registerConnectionReceiver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestFreezeNotices
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player

/**
 * 用戶端處理到伺服器「世界凍結」通知的次數，供觀察暫停確認用戶端已套用某一次凍結；沒有原版凍結的版本也在這裡記下用戶端
 * 是否凍結。
 *
 * - 只在用戶端世界從未凍結改為凍結時加一；刻速改變等其他狀態通知不算。
 * - 伺服器在凍結那一刻之前送出的狀態都排在這個通知之前，所以次數增加時，用戶端已處理完凍結之前的狀態。
 * - 有原版凍結的版本由原版的凍結封包呼叫 [onTickingState]；沒有的版本由 [AutotestFreezeNotices] 的通知呼叫 [onNotice]。
 * - [onNotice] 記下凍結的連線；用戶端換了連線就不再算凍結。版本轉接的 mixin 以 [levelFrozen] 與 [entityFrozen] 停住用戶端
 *   世界的時間與實體，和原版凍結一樣：玩家與載著玩家的實體照常。
 */
object AutotestClientFreezes {
    /** 次數。只在用戶端執行緒寫入。 */
    @Volatile
    private var count = 0L

    /** 以 [onNotice] 凍結的連線；沒有凍結時為 null。只在用戶端執行緒寫入。 */
    @Volatile
    private var frozenConnection: Any? = null

    /** 是否已呼叫過 [install]。 */
    private var installing = false

    /**
     * 在用戶端收送方式安裝之後登記通知的接收器（見 [ClientModPackets.afterInstalled]）。只登記一次，由各載入器的用戶端進入點
     * 在加入任何伺服器之前呼叫。
     *
     * @param json 線路序列化設定。
     */
    @Synchronized
    fun install(json: NetworkJson) {
        if (installing) return
        installing = true
        ClientModPackets.afterInstalled {
            AutotestFreezeNotices.channel.registerConnectionReceiver(json) { connection, notice -> onNotice(connection, notice.frozen) }
        }
    }

    /**
     * 用戶端套用伺服器的凍結狀態之前（用戶端執行緒）。
     *
     * @param wasFrozen 套用之前是否凍結。
     * @param frozen 要套用的狀態。
     */
    @JvmStatic
    fun onTickingState(wasFrozen: Boolean, frozen: Boolean) {
        if (!wasFrozen && frozen) count++
    }

    /**
     * 收到 [AutotestFreezeNotices] 的通知（用戶端執行緒）。
     *
     * @param connection 收到通知的連線。
     * @param frozen 世界是否凍結。
     */
    fun onNotice(connection: Any, frozen: Boolean) {
        onTickingState(frozenOn(connection), frozen)
        frozenConnection = if (frozen) connection else null
    }

    /**
     * 連線是否以 [onNotice] 凍結。
     *
     * @param connection 連線。
     * @return 凍結時為 true。
     */
    fun frozenOn(connection: Any?): Boolean = connection != null && connection === frozenConnection

    /** @return 目前連線的世界是否以 [onNotice] 凍結（用戶端執行緒）。 */
    @JvmStatic
    fun levelFrozen(): Boolean = frozenOn(Minecraft.getInstance().connection)

    /**
     * 實體是否因目前連線的凍結而停住（用戶端執行緒）。
     *
     * @param entity 用戶端世界的實體。
     * @return 世界凍結，而且實體不是玩家、也沒有載著玩家時為 true。
     */
    @JvmStatic
    fun entityFrozen(entity: Entity): Boolean = levelFrozen() && entity !is Player && entity.indirectPassengers.none { it is Player }

    /** @return 目前的次數。 */
    fun count(): Long = count
}
