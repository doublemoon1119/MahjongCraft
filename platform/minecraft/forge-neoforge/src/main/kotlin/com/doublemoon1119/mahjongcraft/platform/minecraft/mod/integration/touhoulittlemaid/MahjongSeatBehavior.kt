package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.MahjongRooms
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.RoomMembership
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.ai.behavior.Behavior
import net.minecraft.world.entity.ai.behavior.BehaviorUtils
import net.minecraft.world.entity.ai.memory.MemoryModuleType
import net.minecraft.world.entity.schedule.Activity
import java.util.Collections
import java.util.WeakHashMap

/**
 * 女僕打麻將的入座與離座，每隻女僕各有一個。
 *
 * - 有自己還在進行的對局時，先回到自己的席位；沒有時，在工作時段找最近、走得到的等人席位。
 * - 換工作模式或進入睡眠時段時起身。中途離開對局的處理由伺服器設定決定。
 * - 坐下後遲遲沒有加入房間，例如房間已經解散，也會起身另外找。
 */
internal class MahjongSeatBehavior : Behavior<EntityMaid>(emptyMap()) {
    /** 距離下次檢查的 tick 數。 */
    private var cooldown = 0

    /** 坐著但沒有參加房間的連續檢查次數。 */
    private var checksWithoutRoom = 0

    override fun checkExtraStartConditions(level: ServerLevel, maid: EntityMaid): Boolean {
        if (cooldown > 0) {
            cooldown--
            return false
        }
        // 錯開同時載入的女僕，避免集中在同一個 tick 查詢。
        cooldown = CHECK_INTERVAL + maid.random.nextInt(CHECK_SPREAD)
        return true
    }

    override fun start(level: ServerLevel, maid: EntityMaid, gameTime: Long) = TouhouLittleMaidIntegration.calls.call(Unit) {
        val playable = MaidParticipantProvider.canPlay(maid)
        if (!playable && !maid.isPassenger) return@call
        val membership = MahjongRooms.findMembership(maid)
        when {
            !playable -> if (isAtTable(maid, membership)) leave(maid)
            maid.isPassenger -> stay(maid, membership)
            else -> findSeat(maid, membership)
        }
    }

    /**
     * 女僕是否坐在麻將桌的席位上。
     *
     * @param maid 正在騎乘的女僕。
     * @param membership 她參加的房間或對局。
     * @return 坐在席位上時為 true。坐在其他模組的座位或載具上時為 false。
     */
    private fun isAtTable(maid: EntityMaid, membership: RoomMembership?): Boolean {
        if (membership == null) return maid in seated
        // 等待中的成員一定坐在席位上，離座就會退出房間。
        val seat = membership.seat ?: return true
        // 正在騎乘時不會坐到別的席位，結果只表示是否已坐在這個席位。
        return MahjongRooms.trySit(maid, seat)
    }

    /**
     * 坐著時的檢查：對局中增加好感度，一直沒有加入房間時起身。
     *
     * @param maid 正在騎乘的女僕。
     * @param membership 她參加的房間或對局。
     */
    private fun stay(maid: EntityMaid, membership: RoomMembership?) {
        if (membership != null) {
            checksWithoutRoom = 0
            if (membership.seat != null && isAtTable(maid, membership)) MaidFavorability.playing(maid)
        } else if (maid in seated && ++checksWithoutRoom >= MAX_CHECKS_WITHOUT_ROOM) {
            leave(maid)
        }
    }

    /**
     * 從席位上起身。
     *
     * @param maid 坐在席位上的女僕。
     */
    private fun leave(maid: EntityMaid) {
        checksWithoutRoom = 0
        seated -= maid
        maid.stopRiding()
    }

    /**
     * 找席位，夠近時坐下，否則走過去。
     *
     * @param maid 沒有騎乘的女僕。
     * @param membership 她參加的房間或對局。
     */
    private fun findSeat(maid: EntityMaid, membership: RoomMembership?) {
        seated -= maid
        if (!maid.canBrainMoving() || maid.brain.hasMemoryValue(MemoryModuleType.WALK_TARGET)) return
        val seat = if (membership != null) membership.seat?.takeIf { canReach(maid, it) } else findVacantSeat(maid)
        if (seat == null) return
        if (isNear(maid, seat)) {
            if (MahjongRooms.trySit(maid, seat)) {
                checksWithoutRoom = 0
                seated += maid
            }
        } else {
            BehaviorUtils.setWalkAndLookTargetMemories(maid, positionOf(seat), WALK_SPEED, CLOSE_ENOUGH)
            cooldown = WALKING_CHECK_INTERVAL
        }
    }

    /**
     * 工作範圍內最近、走得到的等人席位。只在工作時段尋找。
     *
     * @param maid 女僕。
     * @return 席位。沒有時為 null。
     */
    private fun findVacantSeat(maid: EntityMaid): SeatRequest? {
        if (maid.scheduleDetail != Activity.WORK) return null
        val area = maid.task.searchDimension(maid)
        return MahjongRooms.findVacancies(maid, MahjongRooms.MAX_SEARCH_DISTANCE)
            .map { it.seat }
            .filter { area.contains(it.seat.x, it.seat.y, it.seat.z) }
            .firstOrNull { canReach(maid, it) }
    }

    /**
     * 女僕能不能在活動範圍內走到席位旁。
     *
     * @param maid 女僕。
     * @param seat 席位。
     * @return 已在旁邊，或走得到時為 true。
     */
    private fun canReach(maid: EntityMaid, seat: SeatRequest): Boolean {
        val pos = positionOf(seat)
        return maid.isWithinRestriction(pos) && (isNear(maid, seat) || maid.navigation.createPath(pos, CLOSE_ENOUGH)?.canReach() == true)
    }

    /**
     * 女僕是否已近到可以坐下。
     *
     * @param maid 女僕。
     * @param seat 席位。
     * @return 可以坐下時為 true。
     */
    private fun isNear(maid: EntityMaid, seat: SeatRequest): Boolean = maid.distanceToSqr(seat.seat.x, seat.seat.y, seat.seat.z) <= SIT_DISTANCE * SIT_DISTANCE

    /**
     * 席位所在的方塊。
     *
     * @param seat 席位。
     * @return 方塊座標。
     */
    private fun positionOf(seat: SeatRequest): BlockPos = BlockPos.containing(seat.seat.x, seat.seat.y, seat.seat.z)

    private companion object {
        /** 由這個行為帶去坐下、還沒起身的女僕。換工作模式會重建行為，因此不存在行為中。 */
        val seated: MutableSet<EntityMaid> = Collections.newSetFromMap(WeakHashMap())

        /** 兩次檢查的最短間隔，單位為 tick。 */
        const val CHECK_INTERVAL = 20

        /** 間隔的隨機增加量，單位為 tick。 */
        const val CHECK_SPREAD = 10

        /** 走向席位後再次檢查的間隔，單位為 tick。不短於空席查詢的間隔。 */
        const val WALKING_CHECK_INTERVAL = 20

        /** 坐著卻沒有加入房間時，起身前的檢查次數。 */
        const val MAX_CHECKS_WITHOUT_ROOM = 5

        /** 走路速度，與車萬女僕的其他工作模式相同。 */
        const val WALK_SPEED = 0.6f

        /** 走到距離席位幾格時停下。 */
        const val CLOSE_ENOUGH = 1

        /** 可以坐下的距離，單位為格。 */
        const val SIT_DISTANCE = 2.0
    }
}
