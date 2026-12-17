package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterActionIds
import net.minecraft.world.phys.Vec3

/**
 * 一次已成立的出牌：牌從手牌區飛進牌河。
 *
 * - 位置都是旁人看得到的牌的位置；起點只透露從手牌的哪個位置打出，不含牌面。
 * - adapter 可用來把手伸向起點或終點，也可以只揮手。
 *
 * @property from 這張牌打出前在手牌區的位置。
 * @property to 這張牌落進牌河後的位置。
 */
class AiCharacterDiscardAction(
    val from: Vec3,
    val to: Vec3,
) : AiCharacterAction {
    override val id: String = AiCharacterActionIds.DISCARD

    override fun equals(other: Any?): Boolean = other is AiCharacterDiscardAction && from == other.from && to == other.to

    override fun hashCode(): Int = HASH_MULTIPLIER * from.hashCode() + to.hashCode()

    override fun toString(): String = "AiCharacterDiscardAction(from=$from, to=$to)"

    private companion object {
        /** 合併兩個欄位雜湊值的乘數。 */
        const val HASH_MULTIPLIER = 31
    }
}
