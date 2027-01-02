package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.InterpolationHandler
import net.minecraft.world.level.Level

/**
 * 本 mod 實體的共同基底，讓實體以相同的寫法宣告同步資料。
 *
 * - 原版宣告同步資料的方法在不同 Minecraft 版本有不同的簽章。實體改覆寫 [defineSyncedData]，由這個類別轉接到這個版本的
 *   原版方法。
 * - 用戶端收到新位置時要不要補間由 [skipsPositionTween] 決定，同樣由這個類別轉接。
 *
 * @param type 實體類型。
 * @param world 實體所屬世界。
 */
abstract class MahjongEntity(type: EntityType<*>, world: Level) :
    SavedEntity(type, world),
    InstanceSaveExclusion {
    /** 這個實例是否排除在區塊保存之外。 */
    private var excludedFromSave = false

    override fun excludeFromSave() {
        excludedFromSave = true
    }

    /** 被 [excludeFromSave] 排除的實例不隨區塊保存，其餘照常。 */
    override fun shouldBeSaved(): Boolean = !excludedFromSave && super.shouldBeSaved()

    final override fun defineSynchedData(builder: SynchedEntityData.Builder) {
        defineSyncedData(
            data = object : SyncedDataDefiner {
                override fun <T : Any> define(key: EntityDataAccessor<T>, value: T) {
                    builder.define(key, value)
                }
            },
        )
    }

    /** 用戶端收到新位置時是否直接停在新位置，不在上一個 tick 的位置與新位置之間做畫面補間。 */
    protected open val skipsPositionTween: Boolean get() = false

    /** 建構實體時也可能呼叫，所以第一次需要時才建立。 */
    private var directPlacement: InterpolationHandler? = null

    final override fun getInterpolation(): InterpolationHandler? = if (skipsPositionTween) {
        directPlacement ?: InterpolationHandler(this, 0).also { directPlacement = it }
    } else {
        null
    }

    /**
     * 宣告這個實體要同步到客戶端的資料。建立實體時呼叫一次。
     *
     * @param data 宣告同步資料用的對象。
     */
    protected abstract fun defineSyncedData(data: SyncedDataDefiner)
}
