package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import kotlin.uuid.Uuid

/**
 * 交易改變了目前不可用的場地，見 [VenueAvailability]；整筆交易沒有寫入。
 *
 * @property venueId 不可用的場地。
 */
class VenueUnavailableException(val venueId: Uuid) : IllegalStateException("Venue $venueId is unavailable")
