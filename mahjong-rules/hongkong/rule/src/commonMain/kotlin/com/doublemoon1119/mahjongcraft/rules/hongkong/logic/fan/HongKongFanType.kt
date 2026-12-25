package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan

/**
 * 香港麻將的番種，依番數由高到低宣告，成立結果也依此順序排列。
 *
 * 條件都成立的番種全部相加，總和以 [MAX_FAN] 為上限。單獨就達到上限的番種稱為例牌。
 *
 * @property fan 成立一次的番數。
 */
enum class HongKongFanType(val fan: Int) {
    /** 大四喜：四副風牌刻子或槓。 */
    BigFourWinds(10),

    /** 小四喜：三副風牌刻子或槓，第四種風牌作眼。 */
    SmallFourWinds(10),

    /** 全番子：只有字牌。 */
    AllHonors(10),

    /** 清么九：只有一、九的數牌。 */
    AllTerminals(10),

    /** 坎坎糊：手中四副刻子，沒有鳴牌也沒有槓。食別人的牌時只能用來完成眼。 */
    FourConcealedTriplets(10),

    /** 十八羅漢：四副槓。 */
    FourKongs(10),

    /** 天糊：莊家以起手的牌食糊。 */
    HeavenlyHand(10),

    /** 地糊：閒家以起手的牌食莊家打出的第一張牌。 */
    EarthlyHand(10),

    /** 十三么。 */
    ThirteenOrphans(10),

    /** 槓上槓自摸：連續開槓兩次以上，以最後補進的牌食糊。 */
    ConsecutiveKongWin(10),

    /** 九子連環：手中同花色的 1112345678999 加任一張同花色的牌。食別人的牌時，食糊前必須已湊齊這十三張。 */
    NineGates(10),

    /** 大花糊：八張花牌。 */
    BigFlowerWin(10),

    /** 清一色：只有一種花色的數牌。 */
    FullFlush(7),

    /** 大三元：三副三元牌刻子或槓。 */
    BigThreeDragons(5),

    /** 混一色：一種花色的數牌加字牌。 */
    HalfFlush(3),

    /** 對對糊：四副刻子或槓。 */
    AllTriplets(3),

    /** 小三元：兩副三元牌刻子或槓，第三種三元牌作眼。 */
    SmallThreeDragons(3),

    /** 小花糊：七張花牌。 */
    SmallFlowerWin(3),

    /** 平糊：四副順子。 */
    AllSequences(1),

    /** 花么：只有一、九與字牌的對對糊。 */
    MixedTerminals(1),

    /** 三元牌：一副三元牌刻子或槓。 */
    DragonTriplet(1),

    /** 圈風：一副圈風刻子或槓。 */
    PrevailingWind(1),

    /** 門風：一副門風刻子或槓。 */
    SeatWind(1),

    /** 門前清：沒有鳴牌也沒有槓。只在不使用花牌時計。 */
    ConcealedHand(1),

    /** 自摸。 */
    SelfDraw(1),

    /** 槓上自摸：以開槓後直接補進的牌食糊。 */
    KongReplacement(1),

    /** 搶槓：食別人用來開槓的牌。 */
    RobbingKong(1),

    /** 海底撈月：自摸牌牆的最後一張牌。 */
    LastWallTile(1),

    /** 一台花：集齊四季或四君子。 */
    FlowerSet(1),

    /** 門風花：一張與自己門風對應的花牌。 */
    SeatFlower(1),

    /** 無花：使用花牌，但沒有摸到花牌。 */
    NoFlowers(1),
    ;

    /** 是否為例牌，單獨就達到番數上限。 */
    val isLimit: Boolean get() = fan == MAX_FAN

    /** 番種的固定值。 */
    companion object {
        /** 一副牌的番數上限。 */
        const val MAX_FAN: Int = 10
    }
}
