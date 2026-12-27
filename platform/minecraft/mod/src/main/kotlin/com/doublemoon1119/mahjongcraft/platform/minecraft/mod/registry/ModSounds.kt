package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MahjongAnimationSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.RegisteredEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.SettlementSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.WinShowcaseSounds
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.GuobiaoGameActionVoiceSoundIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.HongKongGameActionVoiceSoundIds
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiGameActionVoiceSoundIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.SichuanGameActionVoiceSoundIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.TaiwanGameActionVoiceSoundIds
import net.minecraft.core.registries.Registries
import net.minecraft.sounds.SoundEvent

/** MahjongCraft 內建聲音事件的集中登記點。可直接播放的實例在 [register] 登記完成後才能讀取。 */
object ModSounds {
    /** 登記完成後可讀取 [tileDiscardLand] 的項目。 */
    private lateinit var tileDiscardLandEntry: RegisteredEntry<SoundEvent>

    /** 登記完成後可讀取 [diceLand] 的項目。 */
    private lateinit var diceLandEntry: RegisteredEntry<SoundEvent>

    /** 登記完成後可讀取 [scoringStickPlace] 的項目。 */
    private lateinit var scoringStickPlaceEntry: RegisteredEntry<SoundEvent>

    /** 登記完成後可讀取 [rulerPlace] 的項目。 */
    private lateinit var rulerPlaceEntry: RegisteredEntry<SoundEvent>

    /** 登記完成後可讀取 [choiceOffered] 的項目。 */
    private lateinit var choiceOfferedEntry: RegisteredEntry<SoundEvent>

    /** 出現可以選擇的動作時的提示音。 */
    val choiceOffered: SoundEvent
        get() = choiceOfferedEntry.get()

    /** 自由放置麻將牌時播放的落桌聲音。 */
    val tileDiscardLand: SoundEvent
        get() = tileDiscardLandEntry.get()

    /** 自由放置骰子時播放的落桌聲音。 */
    val diceLand: SoundEvent
        get() = diceLandEntry.get()

    /** 自由放置點棒時播放的接觸聲音。 */
    val scoringStickPlace: SoundEvent
        get() = scoringStickPlaceEntry.get()

    /** 放下牌尺時播放的接觸聲音。 */
    val rulerPlace: SoundEvent
        get() = rulerPlaceEntry.get()

    /**
     * 登記全部自訂聲音事件並保存自由物品互動需要的實例。
     *
     * @param registrar 寫入登記表的方式。
     */
    fun register(registrar: ModRegistrar) {
        tileDiscardLandEntry = registrar.registerSound(MahjongAnimationSounds.TILE_DISCARD_LAND)
        registrar.registerSound(MahjongAnimationSounds.TILE_MELD_LAND)
        registrar.registerSound(MahjongAnimationSounds.DRAW_TILE_LAND)
        registrar.registerSound(MahjongAnimationSounds.TILE_HAND_TURN)
        registrar.registerSound(MahjongAnimationSounds.WALL_STACK_LAND)
        registrar.registerSound(MahjongAnimationSounds.DEAL_BATCH)
        registrar.registerSound(MahjongAnimationSounds.WALL_REVEAL)
        diceLandEntry = registrar.registerSound(MahjongAnimationSounds.DICE_LAND)
        scoringStickPlaceEntry = registrar.registerSound(MahjongAnimationSounds.SCORING_STICK_PLACE)
        rulerPlaceEntry = registrar.registerSound(MahjongAnimationSounds.RULER_PLACE)
        registrar.registerSound(MahjongAnimationSounds.WIN_LIGHTNING, fixedRange = LIGHTNING_RANGE)
        registrar.registerSound(MahjongAnimationSounds.TRIDENT_HIT_GROUND)
        SettlementSounds.ALL.forEach { registrar.registerSound(it) }
        WinShowcaseSounds.ALL.forEach { registrar.registerSound(it) }
        choiceOfferedEntry = registrar.registerSound(DecisionSounds.CHOICE_OFFERED)
        RiichiGameActionVoiceSoundIds.ALL.forEach { registrar.registerSound(it) }
        TaiwanGameActionVoiceSoundIds.ALL.forEach { registrar.registerSound(it) }
        SichuanGameActionVoiceSoundIds.ALL.forEach { registrar.registerSound(it) }
        GuobiaoGameActionVoiceSoundIds.ALL.forEach { registrar.registerSound(it) }
        HongKongGameActionVoiceSoundIds.ALL.forEach { registrar.registerSound(it) }
    }

    /**
     * 依完整 namespaced ID 建立並登記聲音事件。
     *
     * @param soundId 要登記的聲音事件完整 ID。
     * @param fixedRange 指定時使用的固定最大可聽距離。省略時使用一般聲音事件範圍。
     * @return 登記完成後可讀取事件實例的項目。
     */
    private fun ModRegistrar.registerSound(soundId: String, fixedRange: Float? = null): RegisteredEntry<SoundEvent> {
        val id = resourceId(soundId)
        return register(registry = Registries.SOUND_EVENT, id = id) {
            fixedRange?.let { SoundEvent.createFixedRangeEvent(id, it) } ?: SoundEvent.createVariableRangeEvent(id)
        }
    }

    /** 胡牌閃電聲音的最大可聽距離。 */
    private const val LIGHTNING_RANGE: Float = 16.0f
}
