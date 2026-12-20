package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.observeWhen
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import net.minecraft.world.entity.Entity
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.uuid.Uuid

/** 動作語音的聲音時間線的生成來源。 */
private const val ACTION_VOICE_SOURCE = "game-action-sound"

/**
 * 同 [observeWhen]，但世界要等 [trigger] 之後生成的動作語音都播完才停住。
 *
 * - 例如自摸：語音與和牌結算幾乎同時出現（相差一刻），只看結算時世界可能在語音播放前停住，語音就不會播。
 * - 動作語音的聲音時間線播放後自行移除，以此判斷已播放；停住時用戶端已收到語音。
 * - [condition] 成立時還沒有生成任何動作語音就照常停住，不多等，由 [observe] 檢查語音並記為失敗。
 *
 * @param tableId 牌桌識別碼。
 * @param subject 要觀察的對象，寫入檢查名稱。
 * @param condition 語音播完之後，伺服器上該停住的條件，在伺服器執行緒上判斷。
 * @param trigger 觸發那件事；失敗時回傳 false，失敗已記錄。
 * @param observe 觀察那件事；失敗時回傳 false，失敗已記錄。
 * @return 全部完成時為 true；失敗已記為檢查。
 */
internal suspend fun AutotestContext.observeAfterActionVoice(
    tableId: Uuid,
    subject: String,
    condition: (MinecraftServer) -> Boolean,
    trigger: suspend () -> Boolean,
    observe: suspend () -> Boolean,
): Boolean {
    val spawnFault = AutotestWorldServices.debug().spawnFault
    val voices = CopyOnWriteArrayList<Entity>()
    onServer { _ -> spawnFault.observeResults(tableId, ACTION_VOICE_SOURCE) { entity, spawned -> if (spawned) voices += entity } }
    try {
        return observeWhen(
            subject = subject,
            condition = { server -> voices.all(Entity::isRemoved) && condition(server) },
            trigger = trigger,
            observe = observe,
        )
    } finally {
        withContext(NonCancellable) { onServer { _ -> spawnFault.stopObserving(tableId, ACTION_VOICE_SOURCE) } }
    }
}
