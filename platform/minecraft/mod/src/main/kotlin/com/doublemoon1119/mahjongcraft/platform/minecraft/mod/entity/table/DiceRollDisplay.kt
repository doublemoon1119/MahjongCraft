package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table

import com.doublemoon1119.mahjongcraft.flow.api.extension.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.DisplayVerdict
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ServerConfirmedDisplayEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.dice.ActiveDiceRolls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.server.level.ServerLevel
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid

/**
 * 骰子與點數面板（[ServerConfirmedDisplayEntity]）屬於一次投擲：確認規則、執行期間查詢與存檔欄位。
 *
 * - 確認的依據是 [ActiveDiceRolls]，透過與 [ManagedEntityOwnership] 相同的世界執行期間查詢取得。
 * - 截止時間先於有效性判斷：到了截止時間一律移除，世界服務無法取得時也一樣。
 */
internal object DiceRollDisplay {
    /** 投擲識別碼的存檔鍵。 */
    private const val NBT_KEY_ROLL_KEY = "DiceRollKey"

    /**
     * 判斷投擲實體這個 tick 的處理。
     *
     * @param rollKey 所屬投擲。缺少或損壞時為 null。
     * @param deadlineGameTime 實體自己的截止時間。缺少時為 null。
     * @param gameTime 目前的世界時間。
     * @param activeRolls 仍有效的投擲。世界執行期間的服務無法取得時為 null。
     * @return 處理方式。
     */
    fun verdict(rollKey: Uuid?, deadlineGameTime: Long?, gameTime: Long, activeRolls: ActiveDiceRolls?): DisplayVerdict = when {
        rollKey == null || deadlineGameTime == null || gameTime >= deadlineGameTime -> DisplayVerdict.Discard
        activeRolls == null -> DisplayVerdict.Wait
        activeRolls.isActive(rollKey) -> DisplayVerdict.Confirm
        else -> DisplayVerdict.Discard
    }

    /**
     * 取得實體所在伺服器的 [ActiveDiceRolls]。
     *
     * @param level 實體所在的伺服器世界。
     * @return 仍有效的投擲。沒有開啟中的存檔或不在可處理業務的階段時為 null。
     */
    fun activeRolls(level: ServerLevel): ActiveDiceRolls? = GlobalContext.get().get<WorldRuntimeHolder>().find(level.server, WorldEntryKind.BUSINESS)?.services?.activeDiceRolls

    /**
     * 讀取投擲識別碼。
     *
     * @param nbt 實體存檔。
     * @return 識別碼。缺少、型別錯誤或內容無效時為 null。
     */
    fun readRollKey(nbt: CompoundTag): Uuid? {
        if (!nbt.contains(NBT_KEY_ROLL_KEY, Tag.TAG_STRING.toInt())) return null
        return try {
            parseCanonicalUuid(nbt.getString(NBT_KEY_ROLL_KEY))
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /**
     * 寫入或清除投擲識別碼。
     *
     * @param nbt 實體存檔。
     * @param rollKey 投擲識別碼。null 時移除欄位。
     */
    fun writeRollKey(nbt: CompoundTag, rollKey: Uuid?) {
        if (rollKey == null) nbt.remove(NBT_KEY_ROLL_KEY) else nbt.putString(NBT_KEY_ROLL_KEY, rollKey.toString())
    }
}
