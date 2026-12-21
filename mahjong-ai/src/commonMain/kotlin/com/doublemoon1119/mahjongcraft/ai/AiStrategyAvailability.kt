package com.doublemoon1119.mahjongcraft.ai

/** 一個策略識別碼能不能用在指定的規則。 */
enum class AiStrategyAvailability {
    /** 已登記，而且適用這條規則。 */
    AVAILABLE,

    /** 已登記，但只適用其他規則。 */
    NOT_FOR_RULE,

    /** 沒有登記。 */
    UNKNOWN,
}
