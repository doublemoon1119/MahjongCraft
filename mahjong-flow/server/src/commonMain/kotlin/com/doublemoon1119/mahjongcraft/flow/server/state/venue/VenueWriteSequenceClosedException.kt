package com.doublemoon1119.mahjongcraft.flow.server.state.venue

/** 場地寫入序列已關閉，本次寫入沒有執行。 */
internal class VenueWriteSequenceClosedException : IllegalStateException("Venue write sequence is closed")
