package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import kotlin.math.asin
import kotlin.math.sin
import kotlin.uuid.Uuid

/**
 * 一群牌一起移動時，每張牌跟著移動多少。
 *
 * 剛加入的牌從 0 漸漸到 1，離開的牌從當下漸漸回到 0，因此加入與離開都不會跳一下。第一次就在裡面的牌，以及加入時還看不到的牌直接是 1。
 *
 * @property durationTicks 從 0 到 1，以及從離開到不再跟著移動需要的 tick 數。
 */
class TileGroupMembership(private val durationTicks: Double = DEFAULT_DURATION_TICKS) {
    /**
     * 一張牌的狀態。
     *
     * @property progress 加入的進度，0 到 1，還沒有做緩動。
     */
    private class Member(var progress: Double) {
        /** 離開後經過的 tick 數。還在裡面時為 null。 */
        var departedTicks: Double? = null

        /** 開始離開時跟著移動多少。 */
        var departureWeight: Double = 0.0
    }

    /** 還跟著移動的牌。 */
    private val members = mutableMapOf<Uuid, Member>()

    /** 上一次更新的時間。還沒有更新過時為 null。 */
    private var lastTime: Double? = null

    /** 還跟著移動的牌，包含正在離開的。 */
    val tileIds: Set<Uuid> get() = members.keys

    /**
     * 更新到指定的時間。
     *
     * @param inside 現在在裡面的牌。
     * @param time 世界時間，包含部分 tick。
     * @param unseen [inside] 之中現在看不到的牌，直接完全跟著移動。
     */
    fun update(inside: Set<Uuid>, time: Double, unseen: Set<Uuid> = emptySet()) {
        val ticks = lastTime?.let { (time - it).coerceAtLeast(0.0) }
        lastTime = time
        inside.forEach { tileId ->
            val member = members.getOrPut(tileId) { Member(progress = if (ticks == null) 1.0 else 0.0) }
            if (member.departedTicks != null) {
                // 離開到一半又回來時，從當下的程度繼續。
                member.progress = progressAt(weightOf(member))
                member.departedTicks = null
            }
            member.progress = if (tileId in unseen) 1.0 else (member.progress + (ticks ?: 0.0) / durationTicks).coerceAtMost(1.0)
        }
        if (ticks == null) return
        members.entries.removeAll { (tileId, member) -> tileId !in inside && depart(member, ticks) >= durationTicks }
    }

    /**
     * 讓一張不在裡面的牌繼續離開。
     *
     * @param member 牌的狀態。
     * @param ticks 這次經過的 tick 數。
     * @return 離開後經過的 tick 數。
     */
    private fun depart(member: Member, ticks: Double): Double {
        if (member.departedTicks == null) member.departureWeight = weightOf(member)
        return ((member.departedTicks ?: 0.0) + ticks).also { member.departedTicks = it }
    }

    /**
     * 一張牌跟著移動多少。
     *
     * @param tileId 牌的識別碼。
     * @return 0 為完全不跟著移動，1 為完全跟著移動。
     */
    fun weightOf(tileId: Uuid): Double = members[tileId]?.let(::weightOf) ?: 0.0

    /**
     * 正在離開的牌離開多久了。
     *
     * @param tileId 牌的識別碼。
     * @return tick 數。還在裡面時為 0，已經完全離開時為離開需要的 tick 數。
     */
    fun departedTicks(tileId: Uuid): Double = members[tileId]?.let { it.departedTicks ?: 0.0 } ?: durationTicks

    /**
     * 正在離開的牌開始離開時跟著移動多少。剛摸到就鳴出的牌還沒有完全加入，小於 1。
     *
     * @param tileId 牌的識別碼。
     * @return 0 到 1。已經完全離開時為 0。
     */
    fun departureWeightOf(tileId: Uuid): Double = members[tileId]?.let { if (it.departedTicks == null) weightOf(it) else it.departureWeight } ?: 0.0

    /** 清除全部的牌，下一次更新時在裡面的牌直接是 1。 */
    fun clear() {
        members.clear()
        lastTime = null
    }

    /** 一張牌跟著移動多少，見 [weightOf]。 */
    private fun weightOf(member: Member): Double = member.departedTicks
        ?.let { member.departureWeight * eased((1.0 - it / durationTicks).coerceAtLeast(0.0)) }
        ?: eased(member.progress)

    /** 頭尾放慢的進度。 */
    private fun eased(progress: Double): Double = progress * progress * (3 - 2 * progress)

    /** 緩動後等於 [weight] 的進度，與 [eased] 相反。 */
    private fun progressAt(weight: Double): Double = 0.5 - sin(asin((1 - 2 * weight).coerceIn(-1.0, 1.0)) / 3)

    private companion object {
        /** 預設從 0 到 1 需要的 tick 數。 */
        const val DEFAULT_DURATION_TICKS: Double = HandDeparturePath.DURATION_TICKS
    }
}
