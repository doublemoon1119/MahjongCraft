package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.DisplayVerdict
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.dice.ActiveDiceRolls
import net.minecraft.nbt.CompoundTag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 投擲實體的確認規則與存檔欄位。 */
class DiceRollDisplayTest {
    private val venue = Uuid.random()
    private val match = Uuid.random()
    private val matches = mutableMapOf(venue to match)

    /** 投擲仍有效且未到截止時間：確認。 */
    @Test
    fun `an active roll before its deadline is confirmed`() {
        val rolls = ActiveDiceRolls { matches[it] }
        val rollKey = Uuid.random().also { rolls.registerFormal(it, venue, match) }

        assertEquals(DisplayVerdict.Confirm, DiceRollDisplay.verdict(rollKey, deadlineGameTime = 100L, gameTime = 99L, activeRolls = rolls))
    }

    /** 投擲已無效、剛好到截止時間或已過截止時間：移除。 */
    @Test
    fun `an invalid or expired roll is discarded`() {
        val rolls = ActiveDiceRolls { matches[it] }
        val active = Uuid.random().also { rolls.registerFormal(it, venue, match) }

        assertEquals(DisplayVerdict.Discard, DiceRollDisplay.verdict(Uuid.random(), deadlineGameTime = 100L, gameTime = 0L, activeRolls = rolls))
        assertEquals(DisplayVerdict.Discard, DiceRollDisplay.verdict(active, deadlineGameTime = 100L, gameTime = 100L, activeRolls = rolls))
        assertEquals(DisplayVerdict.Discard, DiceRollDisplay.verdict(active, deadlineGameTime = 100L, gameTime = 150L, activeRolls = rolls))
    }

    /** 缺少投擲識別碼或截止時間的遊戲管理實體一律移除。 */
    @Test
    fun `missing roll data is discarded`() {
        val rolls = ActiveDiceRolls { matches[it] }
        val active = Uuid.random().also { rolls.registerFormal(it, venue, match) }

        assertEquals(DisplayVerdict.Discard, DiceRollDisplay.verdict(null, deadlineGameTime = 100L, gameTime = 0L, activeRolls = rolls))
        assertEquals(DisplayVerdict.Discard, DiceRollDisplay.verdict(active, deadlineGameTime = null, gameTime = 0L, activeRolls = rolls))
    }

    /** 世界服務無法取得時等待；到了截止時間照樣移除。 */
    @Test
    fun `without world services the entity waits until its deadline`() {
        val rollKey = Uuid.random()

        assertEquals(DisplayVerdict.Wait, DiceRollDisplay.verdict(rollKey, deadlineGameTime = 100L, gameTime = 50L, activeRolls = null))
        assertEquals(DisplayVerdict.Discard, DiceRollDisplay.verdict(rollKey, deadlineGameTime = 100L, gameTime = 100L, activeRolls = null))
    }

    /** 投擲識別碼寫入後讀回同一個；沒有、清除或損壞時讀到 null。 */
    @Test
    fun `the roll key round-trips through the save data`() {
        val rollKey = Uuid.random()
        val nbt = CompoundTag()

        assertNull(DiceRollDisplay.readRollKey(nbt))
        DiceRollDisplay.writeRollKey(nbt, rollKey)
        assertEquals(rollKey, DiceRollDisplay.readRollKey(nbt))
        DiceRollDisplay.writeRollKey(nbt, null)
        assertNull(DiceRollDisplay.readRollKey(nbt))
        nbt.putString("DiceRollKey", "not a uuid")
        assertNull(DiceRollDisplay.readRollKey(nbt))
    }
}
