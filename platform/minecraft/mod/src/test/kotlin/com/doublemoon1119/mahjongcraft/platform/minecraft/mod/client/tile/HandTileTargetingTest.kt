package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile

import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 驗證本地牌張位移後的射線命中、遮擋與互動距離。 */
class HandTileTargetingTest {

    /** 只檢查顯示後的包圍盒，舊位置不再可選。 */
    @Test
    fun `translated box is selected while old position is not`() {
        val start = Vec3(0.0, 0.5, 0.0)
        val end = Vec3(5.0, 0.5, 0.0)

        assertEquals("new", findNearestHandTileTarget(start, end, listOf("new" to AABB(2.0, 0.0, -0.5, 3.0, 1.0, 0.5)))?.payload)
        assertNull(findNearestHandTileTarget(start, end, listOf("old" to AABB(0.0, 2.0, -0.5, 1.0, 3.0, 0.5))))
    }

    /** 最近物件優先，且不能選取遮擋物後方的牌。 */
    @Test
    fun `nearer candidate wins and block distance occludes`() {
        val start = Vec3(0.0, 0.5, 0.0)
        val end = Vec3(5.0, 0.5, 0.0)
        val candidates = listOf(
            "near" to AABB(1.0, 0.0, -0.5, 2.0, 1.0, 0.5),
            "far" to AABB(3.0, 0.0, -0.5, 4.0, 1.0, 0.5),
        )

        assertEquals("near", findNearestHandTileTarget(start, end, candidates)?.payload)
        assertNull(findNearestHandTileTarget(start, end, candidates, occlusionDistanceSquared = 0.5 * 0.5))
    }

    /** 候選即使在射線上，也不能越過原本有效的命中距離。 */
    @Test
    fun `candidate beyond maximum distance is not selected`() {
        val start = Vec3(0.0, 0.5, 0.0)
        val end = Vec3(5.0, 0.5, 0.0)

        assertNull(
            actual = findNearestHandTileTarget(
                start = start,
                end = end,
                candidates = listOf("far" to AABB(3.0, 0.0, -0.5, 4.0, 1.0, 0.5)),
                maximumDistanceSquared = 2.0 * 2.0,
            ),
        )
    }

    /** 射線沒有命中候選時，舊位置上已移走的牌改成方塊命中，其他原版命中照用。 */
    @Test
    fun `an empty old position falls back to the block instead of the moved tile`() {
        assertEquals("block", resolve(original = "moved tile", originalMoved = true, candidates = emptyList()))
        assertEquals("other entity", resolve(original = "other entity", originalMoved = false, candidates = emptyList()))
    }

    /** 候選比退回結果近時選候選，比退回結果遠時照用退回結果。 */
    @Test
    fun `a candidate wins only when it is not beyond the fallback`() {
        val near = listOf("tile" to AABB(1.0, 0.0, -0.5, 2.0, 1.0, 0.5))
        val far = listOf("tile" to AABB(4.0, 0.0, -0.5, 4.5, 1.0, 0.5))

        assertEquals("hit tile", resolve(original = "other entity", originalMoved = false, candidates = near))
        assertEquals("other entity", resolve(original = "other entity", originalMoved = false, candidates = far))
    }

    /**
     * 以字串代替選取結果解析：原版與方塊命中都在距起點 3 格處，命中的候選轉成 `hit` 開頭的字串。
     *
     * @param original 原版命中。
     * @param originalMoved 原版命中的是已移走的牌時為 true。
     * @param candidates 候選與包圍盒。
     * @return 選取結果。
     */
    private fun resolve(original: String, originalMoved: Boolean, candidates: List<Pair<String, AABB>>): String? = resolveHandTileTarget(
        start = Vec3(0.0, 0.5, 0.0),
        end = Vec3(5.0, 0.5, 0.0),
        candidates = candidates,
        original = original,
        blockTarget = "block",
        originalMoved = originalMoved,
        occlusionDistanceSquared = Double.POSITIVE_INFINITY,
        distanceSquared = { FALLBACK_DISTANCE * FALLBACK_DISTANCE },
        toResult = { target -> "hit ${target.payload}" },
    )

    /** 沒有候選時安全回傳未命中。 */
    @Test
    fun `empty candidates are safe`() {
        assertNull(findNearestHandTileTarget<String>(Vec3.ZERO, Vec3(1.0, 0.0, 0.0), emptyList()))
    }

    private companion object {
        /** 測試中原版與方塊命中到起點的距離（格）。 */
        const val FALLBACK_DISTANCE = 3.0
    }
}
