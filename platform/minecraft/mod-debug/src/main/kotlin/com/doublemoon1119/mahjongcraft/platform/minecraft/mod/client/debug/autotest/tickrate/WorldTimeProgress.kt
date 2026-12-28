package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate

/**
 * 用戶端世界的遊戲時間分幾次往前：第一次觀察為起點，之後每次觀察到的時間比上次大就算一次。
 *
 * 用戶端落後時一幀會補上許多刻，所以前進的刻數不代表過了幾幀；一幀補上的刻在兩次觀察之間只算一次。
 */
internal class WorldTimeProgress {
    private var last: Long? = null

    /** 看到時間往前的次數。 */
    var advances = 0
        private set

    /**
     * 觀察一次。
     *
     * @param gameTime 世界的遊戲時間；不在世界中時為 null，這次不算。
     * @return 到目前為止看到時間往前的次數。
     */
    fun observe(gameTime: Long?): Int {
        val time = gameTime ?: return advances
        val previous = last
        last = time
        if (previous != null && time > previous) advances++
        return advances
    }
}
