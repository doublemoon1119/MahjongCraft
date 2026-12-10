package com.doublemoon1119.mahjongcraft.flow.server.state

/**
 * 一個執行階段的場地寫入租約。每個 [AuthoritativeStateStore] 實例一個，下一個執行階段的 store 帶新的租約。
 *
 * 寫入證明綁定取得它時的租約，store 只接受屬於自己租約的證明，見 [VenueWriteProof]。
 */
internal class VenueWriteLease
