package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.ALL_FIELDS
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/**
 * [MahjongEntity] 的基底，讓實體以相同的寫法存讀資料與回應互動。
 *
 * 這些原版方法在不同 Minecraft 版本有不同的名稱或參數。實體改覆寫這裡的方法，由這個類別轉接到原版方法。
 *
 * @param type 實體類型。
 * @param world 實體所屬世界。
 */
abstract class SavedEntity(type: EntityType<*>, world: Level) : Entity(type, world) {
    /**
     * 從實體 NBT 還原自己的資料。
     *
     * @param nbt 要讀取的 NBT。
     */
    protected abstract fun readSavedData(nbt: CompoundTag)

    /**
     * 把自己的資料寫入實體 NBT。
     *
     * @param nbt 接收資料的 NBT。
     */
    protected abstract fun writeSavedData(nbt: CompoundTag)

    /** 是否擋住其他實體的移動。 */
    open fun blocksEntities(): Boolean = false

    /**
     * 受到傷害時呼叫。
     *
     * @param source 傷害來源。
     * @param amount 傷害量。
     * @return 傷害生效時為 true。
     */
    protected open fun takeDamage(source: DamageSource, amount: Float): Boolean {
        if (!isInvulnerableToBase(source)) markHurt()
        return false
    }

    /**
     * 玩家對這個實體按下使用鍵時呼叫。
     *
     * @param player 進行互動的玩家。
     * @param hand 玩家使用的手。
     * @return 互動結果。
     */
    protected open fun interactWith(player: Player, hand: InteractionHand): InteractionResult = InteractionResult.PASS

    /**
     * 實體的選取與碰撞範圍。父類別建構時就會呼叫，此時子類別的欄位還沒有初始化。
     *
     * @param position 實體的位置。
     * @return 範圍。
     */
    protected open fun boundsAt(position: Vec3): AABB = super.makeBoundingBox(position)

    /** 同步欄位是否已經建立。父類別建構期間還沒有。 */
    @Suppress("SENSELESS_COMPARISON")
    protected val hasSyncedFields: Boolean get() = entityData != null

    /** 判斷實體是否在畫面內時使用的範圍。畫的內容超出碰撞範圍時要覆寫。 */
    open fun visibleBounds(): AABB = boundingBox

    /**
     * 在實體的位置掉落物品。只在伺服器上有作用。
     *
     * @param stack 物品。
     */
    protected fun dropItem(stack: ItemStack) {
        (level() as? ServerLevel)?.let { spawnAtLocation(it, stack) }
    }

    @Suppress("DEPRECATION")
    final override fun readAdditionalSaveData(input: ValueInput) = readSavedData(input.read(ALL_FIELDS).orElseGet(::CompoundTag))

    @Suppress("DEPRECATION")
    final override fun addAdditionalSaveData(output: ValueOutput) = output.store(ALL_FIELDS, CompoundTag().also(::writeSavedData))

    final override fun canBeCollidedWith(other: Entity?): Boolean = blocksEntities()

    final override fun hurtServer(level: ServerLevel, source: DamageSource, damage: Float): Boolean = takeDamage(source, damage)

    final override fun interact(player: Player, hand: InteractionHand, location: Vec3): InteractionResult = interactWith(player, hand)

    final override fun makeBoundingBox(position: Vec3): AABB = boundsAt(position)
}
