package com.doublemoon1119.mahjongcraft.platform.fabric.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ReportedClientVersion
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.LoaderPlatform
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.minecraft.client.gui.screens.DisconnectedScreen
import org.koin.core.context.GlobalContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * 用戶端回報不同的 MahjongCraft 版本時，Fabric 的伺服器在登入時拒絕；恢復實際版本後可以照常進入。
 *
 * - 在拋棄式的新世界進行：整合伺服器走與一般伺服器相同的登入查詢。
 * - 拒絕時應顯示斷線畫面，文字含伺服器的版本與用戶端回報的版本；進入世界算失敗。
 * - 被拒絕的這次登入，伺服器不得讓玩家進入：整個嘗試期間沒有玩家加入。
 * - 不論結果，離開前都恢復回報實際的版本。
 * - 這個步驟離開其他步驟共用的測試世界、不再回去，所以排在最後。只有 Fabric 由本 mod 自己比對版本，其他載入器的拒絕由
 *   載入器的頻道協商負責，以單元測試確認。
 */
internal object AutotestVersionMismatchStep : AutotestStep {
    override val id: String = "version-mismatch"

    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.NONE

    /** 測試時用戶端回報的版本，不會是實際發布的版本。 */
    private const val REPORTED_VERSION: String = "0.0.0-autotest"

    /** 版本不同、被拒絕時開啟的拋棄式世界。 */
    private const val REFUSED_LEVEL_ID: String = "mahjongcraft-autotest-version-refused"

    /**
     * 恢復實際版本後開啟的拋棄式世界。與 [REFUSED_LEVEL_ID] 分開：被拒絕的世界的整合伺服器可能在用戶端回到選單後還在
     * 結束，仍鎖著存檔。
     */
    private const val ACCEPTED_LEVEL_ID: String = "mahjongcraft-autotest-version-accepted"

    /** 拒絕的嘗試期間是否記錄玩家加入。 */
    @Volatile
    private var countingJoins: Boolean = false

    /** 拒絕的嘗試期間加入的玩家數。 */
    private val joinsWhileRefused = AtomicInteger()

    /** 是否已登記加入的監聽器。Fabric 的事件無法取消登記，只登記一次。 */
    private val joinListenerRegistered = AtomicBoolean(false)

    override suspend fun run(context: AutotestContext) {
        if (joinListenerRegistered.compareAndSet(false, true)) {
            ServerPlayConnectionEvents.JOIN.register { _, _, _ -> if (countingJoins) joinsWhileRefused.incrementAndGet() }
        }
        val client = context.client
        val koin = GlobalContext.get()
        val reported = koin.get<ReportedClientVersion>()
        val serverVersion = koin.get<LoaderPlatform>().modVersion
        if ((client.level != null || client.singleplayerServer != null) && !leave(context, "Left the shared test world")) return
        try {
            reported.replace(REPORTED_VERSION)
            joinsWhileRefused.set(0)
            countingJoins = true
            AutotestWorld.createAndEnter(client, REFUSED_LEVEL_ID)
            val result = context.awaitWithLifetime(operation = "Waiting for the login to be refused", lifetime = { null }) {
                val screen = client.screen
                when {
                    screen is DisconnectedScreen -> AutotestWaitOutcome.Ready(screen.narrationMessage.string)
                    client.level != null && client.player != null -> AutotestWaitOutcome.Failed("Entered the world while reporting $REPORTED_VERSION")
                    else -> AutotestWaitOutcome.Pending("Screen ${screen?.javaClass?.simpleName}")
                }
            }
            val text = (result as? AutotestWaitResult.Ready)?.value
            context.check("A different client version is refused at login", text != null, (result as? AutotestWaitResult.Failed)?.reason)
            if (text != null) {
                context.check(
                    name = "The refusal shows the server's and the client's versions",
                    passed = serverVersion in text && REPORTED_VERSION in text,
                    detail = text,
                )
            }
        } finally {
            reported.replace(null)
            withContext(NonCancellable) { if (client.level != null || client.singleplayerServer != null) leave(context, "Left the refused world") }
            countingJoins = false
        }
        context.check("The server let no player join during the refused login", joinsWhileRefused.get() == 0, "${joinsWhileRefused.get()} joined")
        if (!context.waitToEnterWorld("Entered a world with the real version", AutotestWorld.createAndEnter(client, ACCEPTED_LEVEL_ID))) return
        leave(context, "Left the world entered with the real version")
    }

    /**
     * 離開目前的世界，等整合伺服器確實結束。
     *
     * @param context 自動測試的環境。
     * @param name 檢查名稱。
     * @return 離開時為 true。
     */
    private suspend fun leave(context: AutotestContext, name: String): Boolean {
        AutotestWorld.saveAndQuit(context.client)
        return context.waitToLeaveWorld(name)
    }
}
