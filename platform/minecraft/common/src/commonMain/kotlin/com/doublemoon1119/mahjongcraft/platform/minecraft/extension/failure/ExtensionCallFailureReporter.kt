package com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure

/** 回報第三方擴充在遊戲進行中的呼叫失敗。失敗已隔離，呼叫端改用預設的結果繼續。 */
fun interface ExtensionCallFailureReporter {
    /**
     * 回報一次呼叫失敗。
     *
     * @param extensionPoint 失敗的擴充點，例如 `win settlement detail formatter`。
     * @param registrationId 失敗的實作登記時使用的識別碼。
     * @param cause 呼叫丟出的失敗。
     */
    fun callFailed(extensionPoint: String, registrationId: String, cause: Throwable)

    /** [NONE] 所在的伴生物件。 */
    companion object {
        /** 不記錄失敗的回報器。 */
        val NONE: ExtensionCallFailureReporter = ExtensionCallFailureReporter { _, _, _ -> }
    }
}
