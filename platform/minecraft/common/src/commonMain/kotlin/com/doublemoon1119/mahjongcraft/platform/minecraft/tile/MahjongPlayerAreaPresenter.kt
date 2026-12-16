package com.doublemoon1119.mahjongcraft.platform.minecraft.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.MahjongWinCelebrationPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.MahjongWinCelebrationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.WinCelebrationInstallRecorder
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongPlayerAreaLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongPlayerAreaPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongInitialDealPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallPresenter
import kotlin.uuid.Uuid

/**
 * 將權威手牌／摸牌位／副露呈現於 Minecraft 世界的版本 adapter 邊界。
 *
 * 每次呼叫提供立牌、摸牌與副露的完整狀態，使實作能一併計算彼此及角落物件之間所需的空間。
 *
 * - 三者裡每一張牌的 UUID 都跟牌牆結構座標裡的同一張牌相同，因為這些牌是從牌牆摸來或鳴來的，不是另外複製的新牌。
 * - 實作因此不建立新 entity，而是找到 [MahjongTileWallPresenter] 已經生成的既有 entity，直接改標記、改姿態、移動位置。
 *   比照 [MahjongTileWallPresenter] 的 best-effort 慣例。
 * - 規則桌面物件的 entity 由 [TablePropPresenter] 管理。
 * - 手牌平移由呼叫端以 [MahjongPlayerAreaLayout] 算好放進呈現資料。
 */
interface MahjongPlayerAreaPresenter {
    /**
     * 呈現開局發牌動畫：依 [MahjongInitialDealPresentation.dealBatchSizes] 分批，每批同時對所有座位
     * 執行「牌從牌山原位小幅起飛→頂點瞬間重新排列到手牌列上空、面朝下→落下到最終手牌位置」的動畫，
     * 播完後牌維持面朝下姿態靜置在最終手牌位置——翻牌動畫是後續獨立的一步，不在這個方法的職責內。
     *
     * - 有實體牌牆時不建立新 entity，領走 [MahjongTileWallPresenter] 已生成好的既有牌牆 entity。
     * - 沒有實體牌牆時，先移除桌上不屬於這次發牌的管理中牌，這次發牌的牌已存在就沿用，缺的直接在手牌位置生成。
     *
     * @param presentation 開局發牌動畫的完整呈現資料。
     * @return 玩家區域呈現結果。
     */
    fun presentInitialDeal(presentation: MahjongInitialDealPresentation): MahjongPlayerAreaPresentationResult

    /**
     * 呈現胡牌慶祝演出第一階段的「強制理牌 → （自摸牌單獨倒下 →）等待 → 立牌一起倒下」序列——不含
     * 降臨特效本身（那是獨立的粒子排程器職責，見 `WinCelebrationEffectScheduler`），但回傳算好的
     * 「立牌全部倒下完成」絕對 game time，供呼叫端接續排定特效開始時機、並延長胡的那張牌的動畫佇列
     * （`TablePresentationBusyTracker` 忙碌窗口），理由見 [MahjongWinCelebrationResult] KDoc。
     *
     * 不建立新 entity，只移動既有 entity。姿態轉換一律透過既有動畫步驟表達，不直接
     * 賦值姿態欄位。
     *
     * @param presentation 胡牌慶祝演出所需的呈現資料。
     * @param recorder 在改動牌的動畫佇列之前，記下要動到的牌與最晚的結束時間。
     * @return 動畫完成時間與可接續安排特效的結果。
     */
    fun presentWinCelebration(
        presentation: MahjongWinCelebrationPresentation,
        recorder: WinCelebrationInstallRecorder = WinCelebrationInstallRecorder.NONE,
    ): MahjongWinCelebrationResult

    /**
     * 清除這一場的正式手牌／摸牌位／副露用牌。
     *
     * 只移除擁有者是 [matchId] 的 entity；別場的 entity 留給它們自己的擁有者判斷移除。
     *
     * @param tableId 麻將桌 UUID。
     * @param matchId 要清除的場次。
     * @param tableLocation 麻將桌目前位置。
     * @return 實際移除的 entity 數量。
     */
    fun clear(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation): Int

    /**
     * 清除這張桌子的全部正式手牌／摸牌位／副露用牌。
     *
     * 不分場次移除這張桌子的全部 entity。只在桌子本身確定被拆除或替換時使用。
     *
     * @param tableId 麻將桌 UUID。
     * @param tableLocation 麻將桌目前位置。
     * @return 實際移除的 entity 數量。
     */
    fun clearTable(tableId: Uuid, tableLocation: TableLocation): Int
}
