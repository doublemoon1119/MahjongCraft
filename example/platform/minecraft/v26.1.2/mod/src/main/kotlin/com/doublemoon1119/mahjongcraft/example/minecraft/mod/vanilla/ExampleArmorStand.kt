package com.doublemoon1119.mahjongcraft.example.minecraft.mod.vanilla

import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.minecraft.world.phys.Vec3

/**
 * 沿用原版盔甲座外觀與姿態的人偶基底：不提供原版的裝備編輯，各版本的原版方法都由這個類別轉接。
 *
 * @param type 實體類型。
 * @param world 實體所屬世界。
 */
abstract class ExampleArmorStand(type: EntityType<out ArmorStand>, world: Level) : ArmorStand(type, world) {
    /**
     * 受到傷害時呼叫。用戶端也可能呼叫。
     *
     * @param source 傷害來源。
     * @return 傷害生效時為 true。
     */
    protected abstract fun takeDamage(source: DamageSource): Boolean

    /**
     * 從存檔還原自己的資料。
     *
     * @param nbt 要讀取的資料。
     */
    protected abstract fun readData(nbt: CompoundTag)

    /**
     * 把自己的資料寫入存檔。這時 [nbt] 已經有原版的資料，可以覆蓋。
     *
     * @param nbt 接收資料的 NBT。
     */
    protected abstract fun writeData(nbt: CompoundTag)

    /** 成功坐上載具後呼叫。 */
    protected abstract fun onStartedRiding()

    /**
     * 在實體的位置掉落物品。只在伺服器執行。
     *
     * @param stack 要掉落的物品。
     */
    protected fun dropItem(stack: ItemStack) {
        (level() as? ServerLevel)?.let { spawnAtLocation(it, stack) }
    }

    /** 不提供裝備編輯。命名牌仍可沿物品的互動流程命名。 */
    final override fun interact(player: Player, hand: InteractionHand, location: Vec3): InteractionResult = InteractionResult.PASS

    final override fun hurtServer(level: ServerLevel, source: DamageSource, damage: Float): Boolean = takeDamage(source)

    final override fun startRiding(entityToRide: Entity, force: Boolean, sendEventAndTriggers: Boolean): Boolean = super.startRiding(entityToRide, force, sendEventAndTriggers).also { if (it) onStartedRiding() }

    @Suppress("DEPRECATION")
    final override fun addAdditionalSaveData(output: ValueOutput) {
        super.addAdditionalSaveData(output)
        output.store(ALL_FIELDS, CompoundTag().also(::writeData))
    }

    @Suppress("DEPRECATION")
    final override fun readAdditionalSaveData(input: ValueInput) {
        super.readAdditionalSaveData(input)
        readData(input.read(ALL_FIELDS).orElseGet(::CompoundTag))
    }
}
