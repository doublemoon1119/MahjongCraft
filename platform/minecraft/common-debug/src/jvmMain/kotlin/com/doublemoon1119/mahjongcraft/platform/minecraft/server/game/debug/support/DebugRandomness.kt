package com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.support

import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/**
 * 開發工具使用的亂數。平常每次不同；自動測試以 [fix] 固定之後，每次執行依序得到相同的內容。
 *
 * - 內容由標籤、用途與這個用途第幾次取用決定，因此同一個標籤內每次取用仍彼此不同，例如兩場對局的牌張識別碼不會重複。
 * - 用途分開計數：載入情境或抽亂數不影響之後開局的種子。同一個用途以取用的順序為準。
 * - 固定後一直有效，直到換標籤或 [release]。可在任何執行緒呼叫。
 */
object DebugRandomness {
    /** 固定時的標籤與取用次數；沒有固定時為 null。 */
    @Volatile
    private var numbering: Numbering? = null

    /**
     * 從這裡開始固定亂數，取用次數重新起算。
     *
     * @param label 標籤，例如自動測試的步驟。不同標籤的內容不同；同一個標籤重新固定會重複之前的內容。
     */
    fun fix(label: String) {
        numbering = Numbering(label)
    }

    /** 恢復成每次不同。 */
    fun release() {
        numbering = null
    }

    /**
     * 固定時取下一次開局的候選種子，依序嘗試。一次開局只取用一次，嘗試幾個候選不影響之後的開局。
     *
     * @return 依序決定、彼此不同的候選，沒有盡頭；沒有固定時為 null。
     */
    fun fixedStartSeeds(): Sequence<MatchSeed>? = numbering?.let { fixed ->
        val start = fixed.starts.getAndIncrement()
        generateSequence(0) { it + 1 }.map { attempt -> MatchSeed.fromByteArray(fixed.contents("start/$start/$attempt")) }
    }

    /**
     * 取下一個種子，供情境等不是正式開局的牌局使用。
     *
     * @return 固定時依序決定的種子，否則為新產生的種子。
     */
    fun matchSeed(): MatchSeed = numbering?.let { MatchSeed.fromByteArray(it.contents("match/${it.matches.getAndIncrement()}")) } ?: MatchSeed.generate()

    /**
     * 取下一個亂數來源。
     *
     * @return 固定時依序決定的來源，否則為系統的亂數來源。
     */
    fun random(): Random = numbering?.let { Random(ByteBuffer.wrap(it.contents("random/${it.randoms.getAndIncrement()}")).long) } ?: Random.Default

    /**
     * 一次固定。
     *
     * @property label 標籤。
     */
    private class Numbering(private val label: String) {
        /** 開局取用過的次數。 */
        val starts = AtomicInteger()

        /** 其他種子取用過的次數。 */
        val matches = AtomicInteger()

        /** 亂數來源取用過的次數。 */
        val randoms = AtomicInteger()

        /**
         * 算出一次取用的內容。
         *
         * @param use 用途與第幾次取用。
         * @return 長度與 [MatchSeed.SIZE_BYTES] 相同的內容。
         */
        fun contents(use: String): ByteArray = MessageDigest.getInstance("SHA-256").digest("mahjongcraft:debug/$label/$use".encodeToByteArray())
    }
}
