package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readLong
import net.minecraft.nbt.CompoundTag

/**
 * [MahjongTileEntity.nonBlockingPresentationUntilGameTime]（「動畫不阻塞全桌」豁免的絕對到期 game
 * time）在 entity NBT 中的讀寫。
 *
 * 這個欄位必須跟著世界存檔往返：牌的動畫佇列本身就是持久化的，若豁免沒有一起存下來，重啟後還沒播完
 * 的中途胡牌收尾動畫就會突然開始阻塞全桌。抽成獨立物件的唯一理由是**可測試性**——實體化一個
 * [MahjongTileEntity] 需要註冊表裡的 `EntityType` 與一個 `Level`，本專案沒有 Minecraft bootstrap 的
 * 測試基礎建設，因此讀寫規則本身抽出來才能被直接覆蓋（見 `NonBlockingPresentationLeaseCodecTest`）。
 */
internal object NonBlockingPresentationLeaseCodec {
    /** NBT key。 */
    const val NBT_KEY: String = "NonBlockingPresentationUntilGameTime"

    /** 沒有豁免時的欄位值。 */
    const val NO_LEASE: Long = 0L

    /**
     * 把豁免到期時間寫進 [nbt]。
     *
     * @param nbt 目的 NBT compound。
     * @param untilGameTime 豁免 lease 的絕對到期時間。
     */
    fun write(nbt: CompoundTag, untilGameTime: Long) {
        nbt.putLong(NBT_KEY, untilGameTime)
    }

    /**
     * 從 [nbt] 讀回豁免到期時間。欄位不存在或型別不符時回傳 [NO_LEASE]。
     *
     * @param nbt 含豁免到期欄位的 NBT compound。
     * @return 豁免的絕對到期時間。缺少欄位時使用 [NO_LEASE]。
     */
    fun read(nbt: CompoundTag): Long = nbt.readLong(NBT_KEY)
}
