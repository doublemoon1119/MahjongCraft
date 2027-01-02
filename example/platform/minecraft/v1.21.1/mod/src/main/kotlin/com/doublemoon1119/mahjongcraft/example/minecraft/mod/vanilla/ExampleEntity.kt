package com.doublemoon1119.mahjongcraft.example.minecraft.mod.vanilla

import net.minecraft.nbt.CompoundTag
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level

/**
 * 範例實體的基底：子類別只處理自己的資料、傷害與互動，各版本的原版方法都由這個類別轉接。範例的實體不需要同步到用戶端的資料。
 *
 * @param type 實體類型。
 * @param world 實體所屬世界。
 */
abstract class ExampleEntity(type: EntityType<*>, world: Level) : Entity(type, world) {
    /**
     * 從存檔還原自己的資料。預設沒有資料。
     *
     * @param nbt 要讀取的資料。
     */
    protected open fun readData(nbt: CompoundTag) = Unit

    /**
     * 把自己的資料寫入存檔。預設沒有資料。
     *
     * @param nbt 接收資料的 NBT。
     */
    protected open fun writeData(nbt: CompoundTag) = Unit

    /**
     * 受到傷害時呼叫。預設不受影響。
     *
     * @param source 傷害來源。
     * @return 傷害生效時為 true。
     */
    protected open fun takeDamage(source: DamageSource): Boolean = false

    /**
     * 玩家以右鍵互動時呼叫。預設不處理。
     *
     * @param player 互動的玩家。
     * @param hand 使用的手。
     * @return 互動的結果。
     */
    protected open fun interactWith(player: Player, hand: InteractionHand): InteractionResult = InteractionResult.PASS

    /**
     * 在實體的位置掉落物品。只在伺服器執行。
     *
     * @param stack 要掉落的物品。
     */
    protected fun dropItem(stack: ItemStack) {
        spawnAtLocation(stack)
    }

    final override fun hurt(source: DamageSource, amount: Float): Boolean = takeDamage(source)

    final override fun interact(player: Player, hand: InteractionHand): InteractionResult = interactWith(player, hand)

    final override fun readAdditionalSaveData(nbt: CompoundTag) = readData(nbt)

    final override fun addAdditionalSaveData(nbt: CompoundTag) = writeData(nbt)

    final override fun defineSynchedData(builder: SynchedEntityData.Builder) = Unit
}
