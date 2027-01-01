package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.hasTag
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readString
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import kotlin.uuid.Uuid

/** 實體所屬場次 UUID 的 NBT 讀寫。 */
object ManagedMatchNbt {
    /**
     * 讀取場次 UUID。
     *
     * @param nbt 含場次 UUID 欄位的 NBT compound。
     * @return 有效 UUID。欄位缺少、型別錯誤或內容無效時為 `null`。
     */
    fun read(nbt: CompoundTag): Uuid? {
        if (!nbt.hasTag(NBT_KEY_MANAGED_MATCH_ID, Tag.TAG_STRING)) return null
        return try {
            parseCanonicalUuid(nbt.readString(NBT_KEY_MANAGED_MATCH_ID))
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /**
     * 寫入或清除場次 UUID。
     *
     * @param nbt 寫入目標 NBT compound。
     * @param matchId 所屬場次 UUID。`null` 會移除欄位。
     */
    fun write(nbt: CompoundTag, matchId: Uuid?) {
        if (matchId == null) {
            nbt.remove(NBT_KEY_MANAGED_MATCH_ID)
        } else {
            nbt.putString(NBT_KEY_MANAGED_MATCH_ID, matchId.toString())
        }
    }

    /** 所屬場次 UUID 的固定保存鍵。 */
    private const val NBT_KEY_MANAGED_MATCH_ID = "ManagedMatchId"
}
