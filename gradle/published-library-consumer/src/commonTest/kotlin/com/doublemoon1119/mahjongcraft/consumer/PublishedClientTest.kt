package com.doublemoon1119.mahjongcraft.consumer

import com.doublemoon1119.mahjongcraft.flow.client.observer.ClientVenueContent
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomSnapshot
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.test.Test
import kotlin.test.assertNull

/** 以發布的函式庫使用用戶端流程的型別，包含它引用自其他函式庫的型別。用戶端流程是平台 API，使用者要明確同意。 */
@OptIn(MahjongCraftPlatformApi::class)
class PublishedClientTest {
    /** 沒有房間的桌子不提供房間快照。 */
    @Test
    fun aVacantVenueHasNoRoom() {
        assertNull(roomOf(ClientVenueContent.Vacant))
    }

    /**
     * 取得桌子內容中的房間快照。
     *
     * @param content 桌子的內容。
     * @return 房間快照。不是等待階段的房間時為 null。
     */
    private fun roomOf(content: ClientVenueContent): RoomSnapshot? = (content as? ClientVenueContent.Room)?.room
}
