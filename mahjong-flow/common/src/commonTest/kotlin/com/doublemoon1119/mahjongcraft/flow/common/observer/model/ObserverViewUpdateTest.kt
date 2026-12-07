package com.doublemoon1119.mahjongcraft.flow.common.observer.model

import kotlin.test.Test
import kotlin.test.assertFailsWith

/** 驗證一次視圖送出至少包含一個元件，看不到的場地則一次取代全部元件。 */
class ObserverViewUpdateTest {
    @Test
    fun `an update includes at least one component`() {
        ObserverViewUpdate(ObserverView(ObserverBase.Vacant, automaticControl = null), includesBase = true, includesAutomaticControl = false)
        ObserverViewUpdate(ObserverView(ObserverBase.Vacant, automaticControl = null), includesBase = false, includesAutomaticControl = true)

        assertFailsWith<IllegalArgumentException> {
            ObserverViewUpdate(ObserverView(ObserverBase.Vacant, automaticControl = null), includesBase = false, includesAutomaticControl = false)
        }
    }

    @Test
    fun `a hidden view replaces every component`() {
        ObserverViewUpdate(ObserverView.HIDDEN, includesBase = true, includesAutomaticControl = true)

        assertFailsWith<IllegalArgumentException> { ObserverViewUpdate(ObserverView.HIDDEN, includesBase = true, includesAutomaticControl = false) }
        assertFailsWith<IllegalArgumentException> { ObserverViewUpdate(ObserverView.HIDDEN, includesBase = false, includesAutomaticControl = true) }
    }
}
