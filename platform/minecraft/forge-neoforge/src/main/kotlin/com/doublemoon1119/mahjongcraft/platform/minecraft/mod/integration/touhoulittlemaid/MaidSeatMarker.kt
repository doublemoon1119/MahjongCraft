package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid

/**
 * 記住女僕為了打麻將坐下的座位，用來分辨她是不是坐在其他座位或載具上。
 *
 * 記在女僕身上並隨她存檔，區塊重新載入後仍然有效。只在伺服器主執行緒使用。
 */
internal object MaidSeatMarker {
    /** 女僕身上記錄座位 UUID 的鍵。 */
    private const val SEAT_KEY = "MahjongCraftSeat"

    /**
     * 女僕是否還坐在記下的座位上。
     *
     * @param maid 女僕。
     * @return 還坐著時為 true。
     */
    fun isSeated(maid: EntityMaid): Boolean {
        val vehicle = maid.vehicle ?: return false
        val data = maid.persistentData
        return data.hasUUID(SEAT_KEY) && data.getUUID(SEAT_KEY) == vehicle.uuid
    }

    /**
     * 記下女僕目前坐的座位。
     *
     * @param maid 為了打麻將坐著的女僕。
     */
    fun remember(maid: EntityMaid) {
        maid.vehicle?.let { maid.persistentData.putUUID(SEAT_KEY, it.uuid) }
    }

    /**
     * 清除記錄，之後的起身就不會被當成要留在座位上。
     *
     * @param maid 正要從麻將桌起身的女僕。
     */
    fun forget(maid: EntityMaid) = maid.persistentData.remove(SEAT_KEY)

    /**
     * 女僕已經起身時清除記錄，之後再坐上同一個座位就不算是為了打麻將。
     *
     * @param maid 女僕。
     */
    fun forgetIfStanding(maid: EntityMaid) {
        if (!maid.isPassenger) forget(maid)
    }
}
