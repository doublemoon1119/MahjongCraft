@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.dice.ActiveDiceRolls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.server.level.ServerLevel
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid

/**
 * 屬於一次投擲、只在伺服器確認那次投擲仍有效後才顯示的實體：遊戲管理的骰子與點數面板。
 *
 * - 生成時由呈現者確認；從存檔或卸載區塊載入、或伺服器停止追蹤後再追蹤時是未確認，由實體 tick 確認或移除，見 [DiceRollDisplay]。
 * - 客戶端不繪製未確認的實體。
 */
internal interface DiceRollDisplayEntity {
    /** 伺服器停止追蹤這個實體時把它設回未確認。只標記同步資料，不會立即送給仍在觀看的玩家。 */
    fun resetDisplayConfirmation()
}

/** 一個投擲實體在這次伺服器 tick 的處理。 */
internal enum class DiceRollVerdict {
    /** 投擲仍有效、未到截止時間：確認並照常推進。 */
    Confirm,

    /** 投擲已無效、已到截止時間或資料不完整：移除，不推進。 */
    Discard,

    /** 世界執行期間的服務無法取得：不確認也不推進，等之後的 tick。 */
    Wait,
}

/**
 * 投擲實體的確認規則、執行期間查詢與存檔欄位。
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
    fun verdict(rollKey: Uuid?, deadlineGameTime: Long?, gameTime: Long, activeRolls: ActiveDiceRolls?): DiceRollVerdict = when {
        rollKey == null || deadlineGameTime == null || gameTime >= deadlineGameTime -> DiceRollVerdict.Discard
        activeRolls == null -> DiceRollVerdict.Wait
        activeRolls.isActive(rollKey) -> DiceRollVerdict.Confirm
        else -> DiceRollVerdict.Discard
    }

    /**
     * 取得實體所在伺服器的 [ActiveDiceRolls]。
     *
     * @param level 實體所在的伺服器世界。
     * @return 仍有效的投擲。沒有開啟中的存檔或不在可處理業務的階段時為 null。
     */
    fun activeRolls(level: ServerLevel): ActiveDiceRolls? = GlobalContext.get().get<WorldRuntimeHolder>().find(level.server, WorldEntryKind.BUSINESS)?.services?.activeDiceRolls

    /**
     * 以程序層級的監聽在伺服器停止追蹤實體時重設確認，不經世界範圍的事件與准入，所以不依賴世界服務是否可用。
     *
     * @param events 載入器的伺服器事件。
     */
    fun installTrackingReset(events: ServerEvents) {
        events.onEntityUnload { entity, _ -> (entity as? DiceRollDisplayEntity)?.resetDisplayConfirmation() }
    }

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
