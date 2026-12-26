package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

/**
 * 離開滑鼠模式的原因。
 *
 * @property messageKey 要告訴玩家的訊息翻譯鍵。不需要說明時為 null。
 * @property movesCamera 鏡頭是否平順地回到玩家的視角。玩家已經不在原地時直接切回去。
 */
enum class MouseModeLeaveReason(val messageKey: String?, val movesCamera: Boolean) {
    /** 玩家自己離開。 */
    PLAYER(messageKey = null, movesCamera = true),

    /** 對局結束。 */
    MATCH_ENDED(messageKey = null, movesCamera = true),

    /** 走到摸不到自己手牌的地方。 */
    TOO_FAR(messageKey = MinecraftMouseModeKeys.LEFT_TOO_FAR, movesCamera = true),

    /** 受到傷害。 */
    HURT(messageKey = MinecraftMouseModeKeys.LEFT_HURT, movesCamera = true),

    /** 被傳送到遠處或另一個維度。 */
    TELEPORTED(messageKey = MinecraftMouseModeKeys.LEFT_TOO_FAR, movesCamera = false),

    /** 死亡。 */
    DIED(messageKey = null, movesCamera = false),
}
