package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** [CenterReservationRelease] 的釋放一次與重擺重試測試。 */
class CenterReservationReleaseTest {
    /** 重擺拋出例外時步驟失敗；重試只重擺，不再釋放；完成後不再重擺。 */
    @Test
    fun `a throwing repaint is retried without releasing again`() {
        var releases = 0
        var fail = true
        var repaints = 0
        val step = CenterReservationRelease(
            release = {
                releases++
                true
            },
            repaint = {
                repaints++
                if (fail) error("repaint threw")
            },
        )

        assertFailsWith<IllegalStateException> { step.run() }
        fail = false
        step.run()
        step.run()

        assertEquals(1, releases)
        assertEquals(2, repaints)
    }

    /** 釋放後桌中央不需要重擺時不重擺。 */
    @Test
    fun `no repaint when the release needs none`() {
        var repaints = 0
        val step = CenterReservationRelease(release = { false }, repaint = { repaints++ })

        step.run()
        step.run()

        assertEquals(0, repaints)
    }
}
