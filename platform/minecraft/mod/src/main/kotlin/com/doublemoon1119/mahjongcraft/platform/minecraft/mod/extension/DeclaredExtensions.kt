package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension

import com.doublemoon1119.mahjongcraft.extension.MahjongExtensionRegistrationException
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.MinecraftMahjongExtensionRegistrationException
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.DeclaredExtension
import org.slf4j.Logger

/**
 * 逐一載入 mod 宣告的擴充，載入失敗的擴充跳過，不影響其他擴充與遊戲啟動。
 *
 * - 類別不存在、沒有實作要求的型別、無法連結（例如依賴的 MahjongCraft API 版本不同）或建立時丟出例外，都只跳過該擴充，
 *   並寫一次錯誤記錄，指出擴充與宣告它的 mod。
 * - 無法隔離的失敗依 [ExtensionFailurePolicy] 原樣往外傳，例如記憶體不足。載入器與反射會把建構時的失敗包在其他例外中，
 *   因此逐層檢查原因，任一層無法隔離就丟出那一層。
 * - 載入成功的擴充之後登記時失敗，仍依擴充登記的規則中止啟動。
 */
internal object DeclaredExtensions {
    /**
     * 依宣告順序載入擴充。
     *
     * @param T 擴充實作的型別。
     * @param declared 依載入器順序排列的宣告。
     * @param failurePolicy 判斷載入失敗能否跳過。
     * @param logger 寫出跳過原因的記錄器。
     * @return 載入成功的擴充，依宣告順序排列。
     */
    fun <T : Any> loadEach(declared: List<DeclaredExtension<T>>, failurePolicy: ExtensionFailurePolicy, logger: Logger): List<LoadedExtension<T>> = declared.mapNotNull { declaration ->
        try {
            LoadedExtension(declaration.modId, declaration.load())
        } catch (cause: Throwable) {
            causes(cause).firstOrNull { !failurePolicy.isIsolatable(it) }?.let { throw it }
            logger.error(
                "Skipped MahjongCraft extension {} declared by mod {}; the game continues without it. Update or remove that mod.",
                declaration.name,
                declaration.modId,
                cause,
            )
            null
        }
    }

    /**
     * 找出登記失敗的擴充由哪個 mod 宣告，供啟動失敗的記錄使用。
     *
     * - 多個 mod 宣告相同識別碼的擴充時，列出所有這些 mod。
     * - 讀取識別碼本身失敗的擴充略過，不取代原本的失敗。
     *
     * @param T 擴充實作的型別。
     * @param cause 登記時丟出的失敗。
     * @param extensions 已載入的擴充與宣告它們的 mod。
     * @param idOf 讀取擴充的識別碼。
     * @return 「擴充與 mod」的說明；不是擴充登記失敗或不是第三方擴充時為空字串。
     */
    fun <T : Any> failedExtensionSource(cause: Throwable, extensions: List<LoadedExtension<T>>, idOf: (T) -> String): String {
        val extensionId = when (cause) {
            is MahjongExtensionRegistrationException -> cause.extensionId
            is MinecraftMahjongExtensionRegistrationException -> cause.extensionId
            is NativeMahjongExtensionRegistrationException -> cause.extensionId
            else -> return ""
        }
        val mods = extensions.filter { extension -> runCatching { idOf(extension.instance) }.getOrNull() == extensionId }.map { it.modId }.distinct()
        return when (mods.size) {
            0 -> ""
            1 -> ": extension $extensionId declared by mod ${mods.single()} failed to register. Update or remove that mod."
            else -> ": extension $extensionId, declared by mods ${mods.joinToString()}, failed to register. Update or remove those mods."
        }
    }

    /**
     * 列出 [failure] 與它的各層原因，最多 [MAX_CAUSE_DEPTH] 層。
     *
     * @param failure 最外層的失敗。
     * @return 由外而內的失敗。
     */
    private fun causes(failure: Throwable): Sequence<Throwable> = generateSequence(failure) { current -> current.cause?.takeIf { it !== current } }.take(MAX_CAUSE_DEPTH)

    /** 檢查原因的最多層數，避免原因形成循環時無限檢查。 */
    private const val MAX_CAUSE_DEPTH = 16
}
