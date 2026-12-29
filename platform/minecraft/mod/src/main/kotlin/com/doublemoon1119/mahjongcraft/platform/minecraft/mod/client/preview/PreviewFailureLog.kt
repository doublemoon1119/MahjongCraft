package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.preview

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import net.minecraft.ReportedException
import org.slf4j.Logger

/**
 * 隔離擴充建立或繪製預覽時的失敗，同一來源連續發生的相同錯誤只記錄一次。
 *
 * @property failures 判斷哪些失敗可以隔離。
 * @property logger 記錄失敗的對象。
 */
internal class PreviewFailureLog(private val failures: ExtensionFailurePolicy, private val logger: Logger) {
    /** 各來源最近一次記錄的錯誤。 */
    private val reported = mutableMapOf<String, String>()

    /**
     * 記錄一次失敗。不能隔離的失敗直接丟出。
     *
     * @param sourceId 失敗的來源，例如能力或物件種類的識別碼。
     * @param cause 接到的失敗。Minecraft 包裝過的失敗以原本的原因判斷能否隔離。
     * @param message 記錄的訊息，以 `{}` 帶入 [sourceId]。
     */
    fun report(sourceId: String, cause: Throwable, message: String) {
        val root = (cause as? ReportedException)?.cause ?: cause
        if (!failures.isIsolatableInSynchronousCall(root)) throw root
        val signature = "${cause::class.qualifiedName}:${cause.message}"
        if (reported.put(sourceId, signature) != signature) logger.warn(message, sourceId, cause)
    }

    /** 忘掉記錄過的錯誤，之後相同的錯誤會再記錄一次。 */
    fun clear() {
        reported.clear()
    }
}
