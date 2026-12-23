package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan

/**
 * 國標麻將的番種。
 *
 * 包含 1998 年規則的 81 個番種，以及補充細則增加的明暗槓。
 * 依番數由高到低宣告，成立結果也依此順序排列。
 *
 * @property fan 成立一次的番數。
 */
enum class GuobiaoFanType(val fan: Int) {
    /** 大四喜：四副風刻。 */
    BigFourWinds(88),

    /** 大三元：中、發、白三副刻子。 */
    BigThreeDragons(88),

    /** 綠一色：只由二、三、四、六、八條和發組成。 */
    AllGreen(88),

    /** 九蓮寶燈：同花色的 1112345678999 門清，聽全部九種牌。 */
    NineGates(88),

    /** 四槓。 */
    FourKongs(88),

    /** 連七對：同花色、點數相連的七個對子。 */
    SevenShiftedPairs(88),

    /** 十三么。 */
    ThirteenOrphans(88),

    /** 清么九：只有一、九的數牌。 */
    AllTerminals(64),

    /** 小四喜：三副風刻，第四種風作雀頭。 */
    LittleFourWinds(64),

    /** 小三元：兩副箭刻，第三種箭牌作雀頭。 */
    LittleThreeDragons(64),

    /** 字一色。 */
    AllHonors(64),

    /** 四暗刻。 */
    FourConcealedPungs(64),

    /** 一色雙龍會：同花色兩副老少副，五作雀頭。 */
    PureTerminalChows(64),

    /** 一色四同順。 */
    QuadrupleChow(48),

    /** 一色四節高。 */
    FourPureShiftedPungs(48),

    /** 一色四步高。 */
    FourPureShiftedChows(32),

    /** 三槓。 */
    ThreeKongs(32),

    /** 混么九：只有一、九的數牌與字牌，兩者都有。 */
    AllTerminalsAndHonors(32),

    /** 七對。 */
    SevenPairs(24),

    /** 七星不靠：七種字牌各一張，加上七張不靠的數牌。 */
    GreaterHonorsAndKnittedTiles(24),

    /** 全雙刻：由二、四、六、八的刻子與雀頭組成。 */
    AllEvenPungs(24),

    /** 清一色。 */
    FullFlush(24),

    /** 一色三同順。 */
    PureTripleChow(24),

    /** 一色三節高。 */
    PureShiftedPungs(24),

    /** 全大：只有七、八、九。 */
    UpperTiles(24),

    /** 全中：只有四、五、六。 */
    MiddleTiles(24),

    /** 全小：只有一、二、三。 */
    LowerTiles(24),

    /** 清龍：同花色的一到九。 */
    PureStraight(16),

    /** 三色雙龍會：兩種花色各一副老少副，第三種花色的五作雀頭。 */
    ThreeSuitedTerminalChows(16),

    /** 一色三步高。 */
    PureShiftedChows(16),

    /** 全帶五：每副牌與雀頭都有五。 */
    AllFives(16),

    /** 三同刻。 */
    TriplePung(16),

    /** 三暗刻。 */
    ThreeConcealedPungs(16),

    /** 全不靠。 */
    LesserHonorsAndKnittedTiles(12),

    /** 組合龍：三種花色分別為一四七、二五八、三六九。 */
    KnittedStraight(12),

    /** 大於五：只有六到九。 */
    UpperFour(12),

    /** 小於五：只有一到四。 */
    LowerFour(12),

    /** 三風刻。 */
    BigThreeWinds(12),

    /** 花龍：三種花色的三副順子連成一到九。 */
    MixedStraight(8),

    /** 推不倒：只由圖案上下顛倒後相同的牌組成。 */
    ReversibleTiles(8),

    /** 三色三同順。 */
    MixedTripleChow(8),

    /** 三色三節高。 */
    MixedShiftedPungs(8),

    /** 無番和：除花牌外沒有任何番種。 */
    ChickenHand(8),

    /** 妙手回春：自摸牌牆最後一張牌。 */
    LastTileDraw(8),

    /** 海底撈月：和別人打出的最後一張牌。 */
    LastTileClaim(8),

    /** 槓上開花。 */
    OutWithReplacementTile(8),

    /** 搶槓和。 */
    RobbingTheKong(8),

    /** 碰碰和。 */
    AllPungs(6),

    /** 混一色。 */
    HalfFlush(6),

    /** 三色三步高。 */
    MixedShiftedChows(6),

    /** 五門齊：三種花色、風牌與箭牌都有。 */
    AllTypes(6),

    /** 全求人：四副牌都來自別人，並和別人打出的牌。 */
    MeldedHand(6),

    /** 雙暗槓。 */
    TwoConcealedKongs(6),

    /** 雙箭刻。 */
    TwoDragonPungs(6),

    /** 明暗槓：一副明槓與一副暗槓。 */
    MeldedAndConcealedKongs(5),

    /** 全帶么：每副牌與雀頭都有一、九或字牌。 */
    OutsideHand(4),

    /** 不求人：沒有吃、碰、明槓並自摸。 */
    FullyConcealedHand(4),

    /** 雙明槓。 */
    TwoMeldedKongs(4),

    /** 和絕張：和牌前，同一種牌的另外三張已經亮在桌面上。 */
    LastTile(4),

    /** 箭刻。 */
    DragonPung(2),

    /** 圈風刻。 */
    PrevalentWind(2),

    /** 門風刻。 */
    SeatWind(2),

    /** 門前清：沒有吃、碰、明槓，和別人打出的牌。 */
    ConcealedHand(2),

    /** 平和：四副順子加數牌雀頭，或組合龍加一副順子與數牌雀頭。 */
    AllChows(2),

    /** 四歸一：四張相同的牌都在手中，但沒有開槓。 */
    TileHog(2),

    /** 雙同刻：兩副點數相同的刻子。 */
    DoublePung(2),

    /** 雙暗刻。 */
    TwoConcealedPungs(2),

    /** 暗槓。 */
    ConcealedKong(2),

    /** 斷么。 */
    AllSimples(2),

    /** 一般高：同花色兩副相同的順子。 */
    PureDoubleChow(1),

    /** 喜相逢：兩種花色、點數相同的兩副順子。 */
    MixedDoubleChow(1),

    /** 連六：同花色六張相連的兩副順子。 */
    ShortStraight(1),

    /** 老少副：同花色的一二三與七八九。 */
    TwoTerminalChows(1),

    /** 么九刻：一、九或風牌的刻子。 */
    PungOfTerminalsOrHonors(1),

    /** 明槓。 */
    MeldedKong(1),

    /** 缺一門：正好缺少一種花色。 */
    OneVoidedSuit(1),

    /** 無字。 */
    NoHonors(1),

    /** 邊張：只聽一種牌，以三和一二三，或以七和七八九。 */
    EdgeWait(1),

    /** 坎張：只聽一種牌，和順子的中間張。 */
    ClosedWait(1),

    /** 單釣將：只聽一種牌，和雀頭。 */
    SingleWait(1),

    /** 自摸。 */
    SelfDrawn(1),

    /** 花牌。 */
    FlowerTile(1),
}
