package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.development.ClientResultObserver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.development.ClientResultObservers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.registerConnectionReceiver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestMarkerChannel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultPayloadDto
import net.minecraft.client.multiplayer.ClientPacketListener

/**
 * 客戶端收到的局結算與結果標記，依收到的順序記下，供自動測試判斷一段期間內收到了什麼。
 *
 * - 只在 [startRecording] 到 [stopRecording] 之間記錄。
 * - 局結算的身分與內容在接收器套用時記下，聊天訊息在交給聊天欄之後記下，標記在接收器處理時記下，全部在客戶端主執行緒。
 * - 讀取與記錄以這個物件同步。
 */
object AutotestClientResultLog : ClientResultObserver {
    /** 是否已呼叫過 [install]。 */
    private var installing = false

    /** 是否已登記接收器與觀察者。 */
    private var installed = false

    /** 是否正在記錄。 */
    private var recording = false

    /** 記下的事件，依收到的順序。 */
    private val events = mutableListOf<AutotestClientResultEvent>()

    /**
     * 登記局結算的觀察者，並在客戶端收送方式安裝之後登記標記的接收器（見 [ClientModPackets.afterInstalled]）。只登記一次，
     * 由各載入器的客戶端進入點在加入任何伺服器之前呼叫，不論這次執行是否跑自動測試。
     *
     * @param json 線路序列化設定。
     * @param observers 客戶端的局結算觀察者登記。
     */
    @Synchronized
    fun install(json: NetworkJson, observers: ClientResultObservers) {
        if (installing) return
        installing = true
        observers.register(this)
        ClientModPackets.afterInstalled {
            AutotestMarkerChannel.channel.registerConnectionReceiver(json) { connection, marker -> append(AutotestClientResultEvent.Marker(connection, marker)) }
            markInstalled()
        }
    }

    /** 標記接收器已登記。 */
    @Synchronized
    private fun markInstalled() {
        installed = true
    }

    /**
     * 開始記錄，清掉之前的事件。
     *
     * @return 目前的位置，之後的事件都在它之後。
     * @throws IllegalStateException 接收器與觀察者還沒登記時，之後收不到任何標記。
     */
    @Synchronized
    internal fun startRecording(): Int {
        check(installed) { "The result marker receiver is not installed on this client" }
        recording = true
        events.clear()
        return 0
    }

    /** 停止記錄並清掉事件。 */
    @Synchronized
    internal fun stopRecording() {
        recording = false
        events.clear()
    }

    /**
     * 目前的位置。
     *
     * @return 下一個事件的位置。
     */
    @Synchronized
    internal fun cursor(): Int = events.size

    /**
     * 從 [cursor] 起記下的事件。
     *
     * @param cursor 起點。
     * @return 呼叫當下的副本。
     */
    @Synchronized
    internal fun eventsSince(cursor: Int): List<AutotestClientResultEvent> = events.drop(cursor)

    override fun roundIdentityReceived(connection: ClientPacketListener, key: RoundResultKey) = append(AutotestClientResultEvent.Identity(connection, key))

    override fun roundBodyReceived(connection: ClientPacketListener, key: RoundResultKey?, body: RoundResultPayloadDto) = append(
        event = AutotestClientResultEvent.Body(connection = connection, key = key, gameId = body.gameId, kind = body.kind, outcomeId = body.outcomeId),
    )

    override fun roundLineShown(connection: ClientPacketListener, key: RoundResultKey) = append(AutotestClientResultEvent.Line(connection, key))

    /**
     * 記錄中時記下一個事件。
     *
     * @param event 事件。
     */
    @Synchronized
    private fun append(event: AutotestClientResultEvent) {
        if (recording) events += event
    }
}

/** [AutotestClientResultLog] 記下的事件。 */
internal sealed interface AutotestClientResultEvent {
    /** 收到事件的連線。 */
    val connection: ClientPacketListener

    /**
     * 收到局結算的身分。
     *
     * @property key 局結算。
     */
    data class Identity(override val connection: ClientPacketListener, val key: RoundResultKey) : AutotestClientResultEvent

    /**
     * 收到局結算的內容。
     *
     * @property key 配對到的局結算。沒有配對到身分時為 null。
     * @property gameId 正文所屬的場地。
     * @property kind 正文的結算種類。
     * @property outcomeId 正文的結果識別碼，例如流局的理由。
     */
    data class Body(
        override val connection: ClientPacketListener,
        val key: RoundResultKey?,
        val gameId: String,
        val kind: RoundResultKindDto,
        val outcomeId: String,
    ) : AutotestClientResultEvent

    /**
     * 局結算的聊天訊息已交給聊天欄。
     *
     * @property key 局結算。
     */
    data class Line(override val connection: ClientPacketListener, val key: RoundResultKey) : AutotestClientResultEvent

    /**
     * 收到結果標記。
     *
     * @property marker 標記。
     */
    data class Marker(override val connection: ClientPacketListener, val marker: AutotestMarker) : AutotestClientResultEvent
}
