package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension

import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.ExtensionCallFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import java.util.concurrent.ConcurrentHashMap

/**
 * 把第三方擴充在遊戲進行中的呼叫失敗記成 warn。
 *
 * 同一個擴充點的同一個實作只記第一次失敗。有些呼叫每個畫面都會發生，例如結算面板的欄位，重複記錄只會塞滿記錄檔。
 */
class LoggingExtensionCallFailureReporter : ExtensionCallFailureReporter {
    /** 擴充呼叫失敗的專用 logger。 */
    private val logger = mahjongCraftLogger(LoggingExtensionCallFailureReporter::class)

    /** 已記錄過的擴充點與實作。 */
    private val reported = ConcurrentHashMap.newKeySet<Pair<String, String>>()

    override fun callFailed(extensionPoint: String, registrationId: String, cause: Throwable) {
        if (!reported.add(extensionPoint to registrationId)) return
        logger.warn(
            "MahjongCraft {} {} failed and the default is used instead; later failures of it are not logged. Update or remove the mod that registered it.",
            extensionPoint,
            registrationId,
            cause,
        )
    }
}
