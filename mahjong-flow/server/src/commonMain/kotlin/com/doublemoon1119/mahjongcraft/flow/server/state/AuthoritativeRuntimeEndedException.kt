package com.doublemoon1119.mahjongcraft.flow.server.state

/**
 * 這個執行階段的權威寫入已結束：租約已撤銷，或存檔容器已凍結。寫入沒有發布任何狀態。
 */
class AuthoritativeRuntimeEndedException : IllegalStateException("The authoritative runtime has ended")
