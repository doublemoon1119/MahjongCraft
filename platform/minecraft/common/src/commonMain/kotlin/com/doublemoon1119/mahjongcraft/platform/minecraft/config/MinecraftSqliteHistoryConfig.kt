package com.doublemoon1119.mahjongcraft.platform.minecraft.config

/**
 * 牌譜存在 SQLite 資料庫時才有意義的設定。
 *
 * @property maxDiskMiB 資料庫主檔及 WAL／SHM 附屬檔的磁碟上限，必須為正 MiB。容量不足時停止新增並標記缺口，不阻擋對局。
 */
data class MinecraftSqliteHistoryConfig(
    val maxDiskMiB: Long = DEFAULT_MAX_DISK_MIB,
) {
    init {
        require(maxDiskMiB in MIN_MAX_DISK_MIB..MAX_MAX_DISK_MIB) {
            "history.sqlite.max-disk-mib must be between $MIN_MAX_DISK_MIB and $MAX_MAX_DISK_MIB, but was $maxDiskMiB"
        }
    }

    /** 以位元組表示的磁碟空間上限。 */
    val maxDiskBytes: Long
        get() = maxDiskMiB * BYTES_PER_MIB

    /** SQLite 牌譜設定的預設值與合法範圍。 */
    companion object {
        /** 一 MiB 包含的位元組數量。 */
        const val BYTES_PER_MIB: Long = 1_048_576

        /** 磁碟空間上限的預設值。 */
        const val DEFAULT_MAX_DISK_MIB: Long = 256

        /** 磁碟空間設定允許的最小 MiB 數量。 */
        const val MIN_MAX_DISK_MIB: Long = 1

        /** 磁碟空間設定允許的最大 MiB 數量，換算成位元組不會溢位。 */
        const val MAX_MAX_DISK_MIB: Long = Long.MAX_VALUE / BYTES_PER_MIB
    }
}
