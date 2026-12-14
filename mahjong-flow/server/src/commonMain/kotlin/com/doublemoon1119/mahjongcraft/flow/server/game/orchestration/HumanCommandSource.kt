package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

/** 真人玩家被採用的命令由誰決定，見 [HumanCommandObserver]。 */
enum class HumanCommandSource {
    /** 玩家自己送出，例如點選手牌打出。 */
    PLAYER,

    /** 平台替玩家送出的機械動作，例如伺服器替真人自動摸牌。 */
    SERVER_ACTION,

    /** 玩家啟用的自動操作，例如自動摸切。 */
    AUTOMATIC_CONTROL,

    /** 逾時或離線時伺服器的代打，包括替他提交的規則選擇。 */
    FORCED,
}
