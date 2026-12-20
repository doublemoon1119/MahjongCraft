package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

/**
 * 用戶端連線時回報給伺服器的 MahjongCraft 版本。
 *
 * 平常回報實際的版本。開發工具可以暫時換成別的版本，測試伺服器拒絕版本不同的連線；只影響之後開始的連線。
 *
 * @property actual 實際安裝的完整版本。
 */
class ReportedClientVersion(private val actual: String) {
    /** 暫時回報的版本；沒有設定時為 null。 */
    @Volatile
    private var replacement: String? = null

    /** 目前要回報的完整版本。 */
    val version: String
        get() = replacement ?: actual

    /**
     * 暫時回報別的版本。
     *
     * @param version 要回報的版本；null 時恢復回報實際的版本。
     */
    fun replace(version: String?) {
        replacement = version
    }
}
