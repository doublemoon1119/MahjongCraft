package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.SmoothedValue
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 本人自己拖曳出來的立牌順序。
 *
 * - 只改變本人看到的順序，不通知伺服器。其他人看到的立牌順序本來就與牌面無關。
 * - 拖曳中其他牌馬上讓位。拖曳的牌離開手牌時，拖曳就此結束，其餘的牌維持已經排好的順序。
 * - 之後才加入手牌的牌接在最右邊。整手都換成新的牌時不再使用原本的順序。
 *
 * 位置以格為單位，最左邊的立牌為 0，往右每張牌加 1。
 */
class HandRearrangement {
    /**
     * 正在拖曳的牌。
     *
     * @property tileId 牌的識別碼。
     * @property grabOffset 按住的位置離牌的中間幾格。
     * @property before 拖曳前自己排的順序，取消時恢復。原本沒有自己排過時為 null。
     * @property start 拖曳前看到的順序。
     * @property column 牌的中間現在在哪裡。
     */
    private class Drag(val tileId: Uuid, val grabOffset: Double, val before: List<Uuid>?, val start: List<Uuid>, var column: Double)

    /** 自己排的順序，包含剛離開、格位還留著的牌。沒有自己排過時為 null。 */
    private var order: List<Uuid>? = null

    /** 上一次排好的立牌，null 為保留格位的空格。 */
    var arranged: List<Uuid?> = emptyList()
        private set

    /** 正在拖曳的牌。沒有時為 null。 */
    private var drag: Drag? = null

    /** 讓位或放開的牌離自己的格位還有幾格，逐漸回到 0。 */
    private val shifts = mutableMapOf<Uuid, SmoothedValue>()

    /** 拿起的牌離開手牌多少，0 為在手牌中，1 為完全拿起。 */
    private val lifts = mutableMapOf<Uuid, SmoothedValue>()

    /** 立牌是否使用自己排的順序。 */
    val isArranged: Boolean get() = order != null

    /** 是否正在拖曳。 */
    val isDragging: Boolean get() = drag != null

    /** 拖曳中的牌，以及還在移回格位的牌。 */
    val movingIds: Set<Uuid> get() = shifts.keys + lifts.keys

    /**
     * 依自己排的順序排列立牌。每一幀都要呼叫。
     *
     * @param standing 伺服器排好的立牌，null 為保留格位的空格。
     * @return 要顯示的順序，張數與空格數不變。
     */
    fun arrange(standing: List<Uuid?>): List<Uuid?> {
        val present = standing.filterNotNull()
        val result = order?.let { arrange(it, standing, present) } ?: standing
        arranged = result
        if (drag?.let { it.tileId !in present } == true) drag = null
        shifts.keys.retainAll(present.toSet())
        lifts.keys.retainAll(present.toSet())
        return result
    }

    /** 依 [current] 排列 [standing]，並記下目前還有哪些牌。整手都是新的牌時不再使用原本的順序，回傳 null。 */
    private fun arrange(current: List<Uuid>, standing: List<Uuid?>, present: List<Uuid>): List<Uuid?>? {
        val held = present.toSet()
        if (current.none { it in held }) {
            order = null
            return null
        }
        var gaps = standing.size - present.size
        // 牌剛離開、其餘的牌還沒讓位時，空格留在那張牌原本的位置。
        val kept = current.filter { it in held || gaps-- > 0 }
        val updated = kept + (present - kept.toSet())
        order = updated
        return updated.map { it.takeIf(held::contains) }.let { it + List(standing.size - it.size) { null } }
    }

    /**
     * 開始拖曳一張立牌。
     *
     * @param tileId 牌的識別碼。
     * @param column 按住的位置。
     * @return 開始拖曳時為 true。不是立牌，或手牌正在讓位時為 false。
     */
    fun grab(tileId: Uuid, column: Double): Boolean {
        val index = arranged.indexOf(tileId)
        if (index < 0 || null in arranged || drag != null) return false
        // 還在移回格位的牌從當下的位置拿起。
        val center = index + shiftOf(tileId)
        val tiles = arranged.filterNotNull()
        drag = Drag(tileId = tileId, grabOffset = column - center, before = order, start = tiles, column = center)
        shifts -= tileId
        order = tiles
        return true
    }

    /**
     * 把拖曳中的牌移到新的位置，越過的牌往另一邊讓位。沒有在拖曳時沒有作用。
     *
     * @param column 游標的位置。
     */
    fun dragTo(column: Double) {
        val current = drag ?: return
        current.column = (column - current.grabOffset).coerceIn(-EDGE_ALLOWANCE, arranged.lastIndex + EDGE_ALLOWANCE)
        val tiles = arranged.filterNotNull()
        // 有牌剛離開時先等其餘的牌讓位。
        if (tiles.size != arranged.size) return
        val from = tiles.indexOf(current.tileId)
        val to = current.column.roundToInt().coerceIn(tiles.indices)
        if (from == to) return
        val moved = tiles.toMutableList().apply { add(to, removeAt(from)) }
        val previous = tiles.withIndex().associate { (index, id) -> id to index }
        moved.forEachIndexed { index, id ->
            val distance = previous.getValue(id) - index
            if (id != current.tileId && distance != 0) shifts.getOrPut(id) { SmoothedValue(SHIFT_RATE) }.shift(distance.toDouble())
        }
        order = moved
        arranged = moved
    }

    /**
     * 放開拖曳中的牌，移回它的格位。
     *
     * @return 順序與拖曳前不同時為 true。
     */
    fun release(): Boolean {
        val current = drag ?: return false
        settle(current)
        val now = order.orEmpty()
        // 拖曳中摸進或離開的牌不算改變順序。
        val changed = now.filter { it in current.start } != current.start.filter { it in now }
        if (!changed) order = current.before
        return changed
    }

    /** 取消拖曳，恢復拖曳前的順序。沒有在拖曳時沒有作用。 */
    fun cancel() {
        val current = drag ?: return
        settle(current)
        order = current.before
    }

    /** 結束拖曳，牌從當下的位置移回格位。 */
    private fun settle(current: Drag) {
        shifts[current.tileId] = SmoothedValue(SHIFT_RATE, initial = current.column - arranged.indexOf(current.tileId))
        drag = null
    }

    /** 不再使用自己排的順序，例如重新開啟自動整理手牌時。 */
    fun clear() {
        order = null
        drag = null
        shifts.clear()
        lifts.clear()
    }

    /**
     * 往格位前進一段時間。
     *
     * @param elapsed 經過的時間。
     */
    fun advance(elapsed: Duration) {
        val held = drag?.tileId
        if (held != null) lifts.getOrPut(held) { SmoothedValue(LIFT_RATE) }
        lifts.forEach { (id, lift) -> lift.advance(if (id == held) 1.0 else 0.0, elapsed) }
        shifts.values.forEach { it.advance(0.0, elapsed) }
        lifts.entries.removeAll { (id, lift) -> id != held && abs(lift.value) < SETTLED_LIMIT }
        shifts.entries.removeAll { (_, shift) -> abs(shift.value) < SETTLED_LIMIT }
    }

    /**
     * 一張牌離自己的格位幾格，往右為正。
     *
     * @param tileId 牌的識別碼。
     * @return 格數。已經在格位上時為 0。
     */
    fun shiftOf(tileId: Uuid): Double {
        val current = drag
        return if (current?.tileId == tileId) current.column - arranged.indexOf(tileId) else shifts[tileId]?.value ?: 0.0
    }

    /**
     * 一張牌被拿起多少。
     *
     * @param tileId 牌的識別碼。
     * @return 0 為在手牌中，1 為完全拿起。
     */
    fun liftOf(tileId: Uuid): Double = lifts[tileId]?.value ?: 0.0

    private companion object {
        /** 讓位與放開後移回格位的快慢。 */
        const val SHIFT_RATE: Double = 22.0

        /** 拿起與放下的快慢。 */
        const val LIFT_RATE: Double = 25.0

        /** 拖曳的牌最多可以超出手牌兩端幾格。 */
        const val EDGE_ALLOWANCE: Double = 0.4

        /** 離停好的位置不到這麼多時，已經看不出差別。 */
        const val SETTLED_LIMIT: Double = 0.002
    }
}
