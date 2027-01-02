# Data Packs

A data pack can add advancements about mahjong, or change the ones of the mod, without any code. An advancement can give
the usual rewards of Minecraft, such as experience, loot or running a function. It is granted once per player, so a data
pack cannot react to every single win; that needs a mod (see
[Game Event Hooks](../../docs/contributing/event-hooks.md)).

There are two triggers:

| Trigger | Use it for |
| --- | --- |
| [`mahjongcraft:mahjong_achievement`](#something-just-happened) | Something that just happened, such as a self-draw win, optionally after a number of times |
| [`mahjongcraft:player_statistics`](#match-data) | Totals from Match Data, such as 50 wins with ippatsu or 10 first places in riichi mahjong |

## Where the files go

Put each advancement in `data/<your namespace>/<folder>/<name>.json`. The folder and the icon differ between the
Minecraft versions; the triggers are the same.

| Minecraft | Folder | Icon |
| --- | --- | --- |
| 1.20.1 | `advancements` | `"icon": { "item": "minecraft:lantern" }` |
| 1.21.1 and 26.1.2 | `advancement` | `"icon": { "id": "minecraft:lantern" }` |

A complete file for Minecraft 1.21.1 and 26.1.2, granted after 50 wins with ippatsu:

```json
{
  "parent": "mahjongcraft:riichi/root",
  "display": {
    "icon": { "id": "minecraft:clock" },
    "title": "Right on Time",
    "description": "Win with ippatsu 50 times",
    "frame": "challenge"
  },
  "criteria": {
    "achieved": {
      "trigger": "mahjongcraft:player_statistics",
      "conditions": {
        "rules": ["mahjongcraft:riichi", "mahjongcraft:riichi_three_player"],
        "patterns": ["mahjongcraft:riichi/yaku/ippatsu"],
        "at_least": 50
      }
    }
  },
  "rewards": { "experience": 100 }
}
```

### Badges in Match Data

Match Data shows the challenge and goal advancements a player has as badges. An advancement becomes a badge when its
`frame` is `challenge` or `goal` and it belongs to the tab of the selected rule or to the general mahjong tab, so its
topmost parent is one of these:

| Tab | Shown for |
| --- | --- |
| `mahjongcraft:mahjong/root` | Every rule |
| `mahjongcraft:riichi/root` | Riichi mahjong, with four and with three players |
| `mahjongcraft:taiwan/root` | Taiwan mahjong |
| `mahjongcraft:sichuan/root` | Sichuan mahjong |
| `mahjongcraft:guobiao/root` | Guobiao mahjong |
| `mahjongcraft:hongkong/root` | Hong Kong mahjong |

### Changing an advancement of the mod

A file with the same path as one of the mod replaces it. For example,
`data/mahjongcraft/advancement/riichi/ten_yakuman_wins.json` (`advancements` in 1.20.1) replaces the advancement for 10
yakuman wins. Copy the original from the mod's JAR and change what you need. Players who already have the advancement
keep it.

## Something just happened

`mahjongcraft:mahjong_achievement` is checked right when something happens at the table.

| Field | Meaning |
| --- | --- |
| `achievements` | One or more [outcomes](#outcomes). All of them must happen at the same moment. |
| `rule` | Optional. Only this [rule](#rules) counts. |
| `statistic` and `at_least` | Optional, always together. One of the [statistics of Minecraft](#statistics) must have reached this number, including what just happened. |

A self-draw win in Taiwan mahjong:

```json
{
  "trigger": "mahjongcraft:mahjong_achievement",
  "conditions": {
    "achievements": ["mahjongcraft:self_draw_win"],
    "rule": "mahjongcraft:taiwan"
  }
}
```

500 wins in any rule:

```json
{
  "trigger": "mahjongcraft:mahjong_achievement",
  "conditions": {
    "achievements": ["mahjongcraft:win"],
    "statistic": "mahjongcraft:wins",
    "at_least": 500
  }
}
```

- The statistics count every rule together, even when `rule` is set. Use Match Data to count one rule.
- The player must be online at that moment. After a match is changed with debug tools, the rest of it does not count.

## Match Data

`mahjongcraft:player_statistics` checks the totals behind the Match Data screen.

| Field | Meaning |
| --- | --- |
| `rules` | One or more [rules](#rules) |
| `counts` | Optional. [Counts](#counts) that every rule has, such as matches or deal-ins |
| `ranks` | Optional. Matches finished at these ranks: `[1]` for first places, `[1, 2]` for first and second places |
| `patterns` | Optional. Wins with these [win patterns](#win-patterns), such as yaku |
| `items` | Optional. Other [totals of a rule](#totals) |
| `at_least` | The number to reach |

At least one of `counts`, `ranks`, `patterns` and `items` is needed. **Everything listed is added up**, over all listed
rules. A win with two of the listed patterns counts twice. To require several things at once, use several criteria in one
advancement.

50 first places in Sichuan mahjong:

```json
{
  "trigger": "mahjongcraft:player_statistics",
  "conditions": {
    "rules": ["mahjongcraft:sichuan"],
    "ranks": [1],
    "at_least": 50
  }
}
```

100 rounds with a deal-in in riichi mahjong, for four and three players together:

```json
{
  "trigger": "mahjongcraft:player_statistics",
  "conditions": {
    "rules": ["mahjongcraft:riichi", "mahjongcraft:riichi_three_player"],
    "counts": ["dealt_in_rounds"],
    "at_least": 100
  }
}
```

100 yakuman wins:

```json
{
  "trigger": "mahjongcraft:player_statistics",
  "conditions": {
    "rules": ["mahjongcraft:riichi", "mahjongcraft:riichi_three_player"],
    "items": ["mahjongcraft:riichi/statistics/yakuman_wins"],
    "at_least": 100
  }
}
```

- Only completed matches count, so the condition is checked shortly after a match ends, not during it. It is also checked
  when a player joins the server.
- Matches added from the match history count too.
- Matches changed with debug tools do not count.
- New matches are only added while the server records match data: `[statistics]` in the server settings, on by default.

## IDs

IDs of rules, outcomes, patterns and totals added by other mods work as well. When a condition has an unknown statistic
or count, the server skips that advancement and writes an error to its log. Other misspelled IDs are not reported. In
`rules`, `patterns` and `items` they add nothing to the total; in `achievements` and `rule` they keep the condition from
ever coming true.

### Rules

| ID | Name |
| --- | --- |
| `mahjongcraft:riichi` | Riichi mahjong, four players |
| `mahjongcraft:riichi_three_player` | Riichi mahjong, three players |
| `mahjongcraft:taiwan` | Taiwan mahjong |
| `mahjongcraft:sichuan` | Sichuan mahjong |
| `mahjongcraft:guobiao` | Guobiao mahjong |
| `mahjongcraft:hongkong` | Hong Kong mahjong |

### Statistics

For `statistic`. Minecraft shows them in its statistics screen.

| ID | Counts |
| --- | --- |
| `mahjongcraft:matches_completed` | Completed matches |
| `mahjongcraft:first_places` | First places |
| `mahjongcraft:wins` | Wins |
| `mahjongcraft:self_draw_wins` | Self-draw wins |
| `mahjongcraft:discard_wins` | Wins on a tile of another player, including robbing a kan |
| `mahjongcraft:deal_ins` | Deal-ins |
| `mahjongcraft:exhaustive_draws` | Exhaustive draws |

### Counts

For `counts`. These are names, not IDs.

| Name | Counts |
| --- | --- |
| `matches` | Completed matches |
| `rounds` | Rounds played |
| `won_rounds` | Rounds with at least one win |
| `self_drawn_rounds` | Rounds with a self-draw win |
| `dealt_in_rounds` | Rounds in which another player won on your tile |

### Totals

For `items`. The first two exist in every rule.

| ID | Total |
| --- | --- |
| `mahjongcraft:statistics/call_rate` | Rounds with a chi, pon or open kan |
| `mahjongcraft:statistics/win_turn` | Sum of the turns on which you won |
| `mahjongcraft:riichi/statistics/riichi_rate` | Rounds in which you declared riichi |
| `mahjongcraft:riichi/statistics/win_points` | Sum of the points of all wins, without honba and riichi sticks |
| `mahjongcraft:riichi/statistics/yakuman_wins` | Wins with a yakuman, not counting counted yakuman |
| `mahjongcraft:riichi/statistics/busted_rate` | Matches that ended with you busted |
| `mahjongcraft:taiwan/statistics/win_tai` | Sum of the tai of all wins, without tai that only the dealer pays |

### Outcomes

For `achievements`.

#### Every rule

| ID | When |
| --- | --- |
| `mahjongcraft:match_completed` | Completed a match |
| `mahjongcraft:first_place` | Finished a match in first place |
| `mahjongcraft:last_place` | Finished a match in last place |
| `mahjongcraft:win` | Won a hand |
| `mahjongcraft:self_draw_win` | Won by self-draw |
| `mahjongcraft:discard_win` | Won on a tile of another player, including robbing a kan |
| `mahjongcraft:deal_in` | Another player won on your tile |
| `mahjongcraft:double_deal_in` | Two players won on your discard |
| `mahjongcraft:triple_deal_in` | Three players won on your discard |
| `mahjongcraft:exhaustive_draw` | The round ended because the wall ran out |

#### Riichi mahjong outcomes

For four and three players.

| ID | When |
| --- | --- |
| `mahjongcraft:riichi/match_completed` | Completed a match |
| `mahjongcraft:riichi/riichi_win` | Won after declaring riichi |
| `mahjongcraft:riichi/ippatsu` | Won with ippatsu |
| `mahjongcraft:riichi/nagashi_mangan` | Achieved Mangan at Draw (nagashi mangan) |
| `mahjongcraft:riichi/busted` | Busted |
| `mahjongcraft:riichi/busted_far` | Busted with a final score of -30000 or lower |
| `mahjongcraft:riichi/busted_in_east_one` | Busted in East 1 |
| `mahjongcraft:riichi/counted_yakuman_exact` | Won with exactly 13 han without a yakuman |
| `mahjongcraft:riichi/counted_yakuman_over` | Won with 14 han or more without a yakuman |
| `mahjongcraft:riichi/yakuman` | Won with any yakuman |
| `mahjongcraft:riichi/double_yakuman` | Won with a yakuman that counts double |
| `mahjongcraft:riichi/multiple_yakuman` | Won with two or more yakuman at once |
| `mahjongcraft:riichi/yakuman/kokushi_musou` | Won with Thirteen Orphans |
| `mahjongcraft:riichi/yakuman/churen_poto` | Won with Nine Gates |
| `mahjongcraft:riichi/yakuman/tsuuiisou` | Won with All Honors |
| `mahjongcraft:riichi/yakuman/ryuuiisou` | Won with All Green |
| `mahjongcraft:riichi/yakuman/suuankou` | Won with Four Concealed Triplets |
| `mahjongcraft:riichi/yakuman/suukantsu` | Won with Four Quads |
| `mahjongcraft:riichi/yakuman/shousuushii` | Won with Four Little Winds |
| `mahjongcraft:riichi/yakuman/daisangen` | Won with Big Three Dragons |
| `mahjongcraft:riichi/yakuman/chinroutou` | Won with All Terminals |
| `mahjongcraft:riichi/yakuman/tenhou` | Won with Blessing of Heaven |
| `mahjongcraft:riichi/yakuman/chiihou` | Won with Blessing of Earth |
| `mahjongcraft:riichi/yakuman/kokushi_musou_13_wait` | Won with Thirteen-wait Thirteen Orphans |
| `mahjongcraft:riichi/yakuman/junsei_churen_poto` | Won with True Nine Gates |
| `mahjongcraft:riichi/yakuman/suuankou_tanki` | Won with Single-wait Four Concealed Triplets |
| `mahjongcraft:riichi/yakuman/daisuushii` | Won with Four Big Winds |

#### Taiwan mahjong outcomes

| ID | When |
| --- | --- |
| `mahjongcraft:taiwan/match_completed` | Completed a match |
| `mahjongcraft:taiwan/all_exposed` | Won with All Melded |
| `mahjongcraft:taiwan/full_flush` | Won with Full Flush |
| `mahjongcraft:taiwan/five_concealed_triplets` | Won with Five Concealed Triplets |
| `mahjongcraft:taiwan/big_dragons` | Won with Big Three Dragons |
| `mahjongcraft:taiwan/big_winds` | Won with Big Four Winds |
| `mahjongcraft:taiwan/all_honors` | Won with All Honors |
| `mahjongcraft:taiwan/heavenly_win` | Won with Heavenly Win |
| `mahjongcraft:taiwan/earthly_win` | Won with Earthly Win |
| `mahjongcraft:taiwan/human_win` | Won with Human Win |
| `mahjongcraft:taiwan/eight_flowers` | Won with Eight Flowers |
| `mahjongcraft:taiwan/seven_flowers` | Won with Seven-Flower Claim |

#### Sichuan mahjong outcomes

A combined pattern also gives the outcomes of its parts: Full Flush Seven Pairs gives `full_flush` and `seven_pairs` too.

| ID | When |
| --- | --- |
| `mahjongcraft:sichuan/match_completed` | Completed a match |
| `mahjongcraft:sichuan/full_flush` | Won with Full Flush |
| `mahjongcraft:sichuan/seven_pairs` | Won with Seven Pairs |
| `mahjongcraft:sichuan/terminals_in_all_sets` | Won with Terminals in All Sets |
| `mahjongcraft:sichuan/two_five_eight_all_pungs` | Won with 2-5-8 All Pungs |
| `mahjongcraft:sichuan/full_flush_all_pungs` | Won with Full Flush All Pungs |
| `mahjongcraft:sichuan/full_flush_seven_pairs` | Won with Full Flush Seven Pairs |
| `mahjongcraft:sichuan/dragon_seven_pairs` | Won with seven pairs and a root |
| `mahjongcraft:sichuan/heavenly_win` | Won with Heavenly Win |
| `mahjongcraft:sichuan/earthly_win` | Won with Earthly Win |

#### Guobiao mahjong outcomes

| ID | When |
| --- | --- |
| `mahjongcraft:guobiao/match_completed` | Completed a match |
| `mahjongcraft:guobiao/big_four_winds` | Won with Big Four Winds |
| `mahjongcraft:guobiao/big_three_dragons` | Won with Big Three Dragons |
| `mahjongcraft:guobiao/all_green` | Won with All Green |
| `mahjongcraft:guobiao/nine_gates` | Won with Nine Gates |
| `mahjongcraft:guobiao/four_kongs` | Won with Four Kongs |
| `mahjongcraft:guobiao/seven_shifted_pairs` | Won with Seven Shifted Pairs |
| `mahjongcraft:guobiao/thirteen_orphans` | Won with Thirteen Orphans |
| `mahjongcraft:guobiao/full_flush` | Won with Full Flush |
| `mahjongcraft:guobiao/greater_honors_and_knitted_tiles` | Won with Greater Honors and Knitted Tiles |
| `mahjongcraft:guobiao/knitted_straight` | Won with Knitted Straight |
| `mahjongcraft:guobiao/chicken_hand` | Won with Chicken Hand |

#### Hong Kong mahjong outcomes

| ID | When |
| --- | --- |
| `mahjongcraft:hongkong/match_completed` | Completed a match |
| `mahjongcraft:hongkong/big_four_winds` | Won with Big Four Winds |
| `mahjongcraft:hongkong/all_honors` | Won with All Honors |
| `mahjongcraft:hongkong/all_terminals` | Won with All Terminals |
| `mahjongcraft:hongkong/four_concealed_triplets` | Won with Four Concealed Triplets |
| `mahjongcraft:hongkong/four_kongs` | Won with Four Kongs |
| `mahjongcraft:hongkong/thirteen_orphans` | Won with Thirteen Orphans |
| `mahjongcraft:hongkong/nine_gates` | Won with Nine Gates |
| `mahjongcraft:hongkong/big_flower_win` | Won with Big Flower Win |
| `mahjongcraft:hongkong/full_flush` | Won with Full Flush |
| `mahjongcraft:hongkong/big_three_dragons` | Won with Big Three Dragons |
| `mahjongcraft:hongkong/small_flower_win` | Won with Small Flower Win |

### Win patterns

For `patterns`. A win counts for the patterns listed in its settlement.

#### Riichi yaku

For four and three players. Dora are not yaku and are not counted. A yakuman win lists only its yakuman, not riichi,
ippatsu or other yaku. The last ones in the list are optional and need to be turned on in the room settings.

| ID | Name |
| --- | --- |
| `mahjongcraft:riichi/yaku/tanyao` | All Simples |
| `mahjongcraft:riichi/yaku/pinfu` | Pinfu |
| `mahjongcraft:riichi/yaku/iipeikou` | Pure Double Sequence |
| `mahjongcraft:riichi/yaku/riichi` | Riichi |
| `mahjongcraft:riichi/yaku/double_riichi` | Double Riichi |
| `mahjongcraft:riichi/yaku/ippatsu` | Ippatsu |
| `mahjongcraft:riichi/yaku/rinshan_kaihou` | After a Kan |
| `mahjongcraft:riichi/yaku/haitei` | Under the Sea |
| `mahjongcraft:riichi/yaku/houtei` | Under the River |
| `mahjongcraft:riichi/yaku/chankan` | Robbing a Kan |
| `mahjongcraft:riichi/yaku/menzen_tsumo` | Fully Concealed Hand |
| `mahjongcraft:riichi/yaku/toitoi` | All Triplets |
| `mahjongcraft:riichi/yaku/sanankou` | Three Concealed Triplets |
| `mahjongcraft:riichi/yaku/sankantsu` | Three Quads |
| `mahjongcraft:riichi/yaku/sanshoku_doukou` | Triple Triplets |
| `mahjongcraft:riichi/yaku/sanshoku_doujun` | Mixed Triple Sequence |
| `mahjongcraft:riichi/yaku/chanta` | Half Outside Hand |
| `mahjongcraft:riichi/yaku/junchan` | Fully Outside Hand |
| `mahjongcraft:riichi/yaku/honitsu` | Half Flush |
| `mahjongcraft:riichi/yaku/ryanpeikou` | Twice Pure Double Sequence |
| `mahjongcraft:riichi/yaku/ittsuu` | Pure Straight |
| `mahjongcraft:riichi/yaku/honroutou` | All Terminals and Honors |
| `mahjongcraft:riichi/yaku/chinitsu` | Full Flush |
| `mahjongcraft:riichi/yaku/shousangen` | Little Three Dragons |
| `mahjongcraft:riichi/yaku/chiitoitsu` | Seven Pairs |
| `mahjongcraft:riichi/yaku/round_wind` | Prevalent Wind |
| `mahjongcraft:riichi/yaku/seat_wind` | Seat Wind |
| `mahjongcraft:riichi/yaku/white_dragon` | White Dragon |
| `mahjongcraft:riichi/yaku/green_dragon` | Green Dragon |
| `mahjongcraft:riichi/yaku/red_dragon` | Red Dragon |
| `mahjongcraft:riichi/yaku/kokushi_musou` | Thirteen Orphans |
| `mahjongcraft:riichi/yaku/churen_poto` | Nine Gates |
| `mahjongcraft:riichi/yaku/tsuuiisou` | All Honors |
| `mahjongcraft:riichi/yaku/ryuuiisou` | All Green |
| `mahjongcraft:riichi/yaku/suuankou` | Four Concealed Triplets |
| `mahjongcraft:riichi/yaku/suukantsu` | Four Quads |
| `mahjongcraft:riichi/yaku/shousuushii` | Four Little Winds |
| `mahjongcraft:riichi/yaku/daisangen` | Big Three Dragons |
| `mahjongcraft:riichi/yaku/chinroutou` | All Terminals |
| `mahjongcraft:riichi/yaku/tenhou` | Blessing of Heaven |
| `mahjongcraft:riichi/yaku/chiihou` | Blessing of Earth |
| `mahjongcraft:riichi/yaku/kokushi_musou_13_wait` | Thirteen-wait Thirteen Orphans |
| `mahjongcraft:riichi/yaku/junsei_churen_poto` | True Nine Gates |
| `mahjongcraft:riichi/yaku/suuankou_tanki` | Single-wait Four Concealed Triplets |
| `mahjongcraft:riichi/yaku/daisuushii` | Four Big Winds |
| `mahjongcraft:riichi/yaku/tsubame_gaeshi` | Swallow's Return |
| `mahjongcraft:riichi/yaku/kanburi` | Kan Discard Ron |
| `mahjongcraft:riichi/yaku/shiiaru_raotai` | Twelve Called Tiles |
| `mahjongcraft:riichi/yaku/uumen_chii` | All Five Kinds |
| `mahjongcraft:riichi/yaku/sanrenkou` | Three Consecutive Triplets |
| `mahjongcraft:riichi/yaku/isshoku_sanjun` | Pure Triple Sequence |
| `mahjongcraft:riichi/yaku/iipin_moyue` | One Pin from the Sea |
| `mahjongcraft:riichi/yaku/chuupin_raoyui` | Nine Pin from the River |
| `mahjongcraft:riichi/yaku/renhou` | Blessing of Man |
| `mahjongcraft:riichi/yaku/daisharin` | Big Wheels |
| `mahjongcraft:riichi/yaku/daichikurin` | Bamboo Forest |
| `mahjongcraft:riichi/yaku/daisuurin` | Numerous Neighbours |
| `mahjongcraft:riichi/yaku/ishi_no_ue_ni_mo_sannen` | Three Years on a Stone |
| `mahjongcraft:riichi/yaku/daichisei` | Big Seven Stars |

#### Taiwan tai patterns

The tai for being the dealer and for dealer streaks are not counted.

| ID | Name |
| --- | --- |
| `mahjongcraft:taiwan/tai/concealed_hand` | Concealed Hand |
| `mahjongcraft:taiwan/tai/self_draw` | Self-Drawn |
| `mahjongcraft:taiwan/tai/fully_concealed_hand` | Fully Concealed Self-Draw |
| `mahjongcraft:taiwan/tai/seat_wind` | Seat Wind |
| `mahjongcraft:taiwan/tai/round_wind` | Round Wind |
| `mahjongcraft:taiwan/tai/dragon` | Dragon Triplet |
| `mahjongcraft:taiwan/tai/seat_flower` | Seat Flower |
| `mahjongcraft:taiwan/tai/flower_set` | Flower Set |
| `mahjongcraft:taiwan/tai/single_wait` | Single Wait |
| `mahjongcraft:taiwan/tai/robbing_kong` | Robbing the Kong |
| `mahjongcraft:taiwan/tai/replacement_win` | Win on Replacement |
| `mahjongcraft:taiwan/tai/last_draw` | Last Tile Draw |
| `mahjongcraft:taiwan/tai/all_sequences` | All Sequences |
| `mahjongcraft:taiwan/tai/three_concealed_triplets` | Three Concealed Triplets |
| `mahjongcraft:taiwan/tai/four_concealed_triplets` | Four Concealed Triplets |
| `mahjongcraft:taiwan/tai/five_concealed_triplets` | Five Concealed Triplets |
| `mahjongcraft:taiwan/tai/all_exposed` | All Melded |
| `mahjongcraft:taiwan/tai/all_triplets` | All Triplets |
| `mahjongcraft:taiwan/tai/little_dragons` | Little Three Dragons |
| `mahjongcraft:taiwan/tai/big_dragons` | Big Three Dragons |
| `mahjongcraft:taiwan/tai/half_flush` | Half Flush |
| `mahjongcraft:taiwan/tai/full_flush` | Full Flush |
| `mahjongcraft:taiwan/tai/little_winds` | Little Four Winds |
| `mahjongcraft:taiwan/tai/big_winds` | Big Four Winds |
| `mahjongcraft:taiwan/tai/all_honors` | All Honors |
| `mahjongcraft:taiwan/tai/declared_ready` | Declared Ready |
| `mahjongcraft:taiwan/tai/heavenly_ready` | Heavenly Ready |
| `mahjongcraft:taiwan/tai/earthly_ready` | Earthly Ready |
| `mahjongcraft:taiwan/tai/human_win` | Human Win |
| `mahjongcraft:taiwan/tai/earthly_win` | Earthly Win |
| `mahjongcraft:taiwan/tai/heavenly_win` | Heavenly Win |
| `mahjongcraft:taiwan/tai/eight_flowers` | Eight Flowers |
| `mahjongcraft:taiwan/tai/seven_flowers` | Seven-Flower Claim |

#### Sichuan fan

Roots are not counted. A combined pattern is listed on its own: Full Flush Seven Pairs does not count as Full Flush or Seven
Pairs as well.

| ID | Name |
| --- | --- |
| `mahjongcraft:sichuan/fan/plain` | Plain Win |
| `mahjongcraft:sichuan/fan/all_pungs` | All Pungs |
| `mahjongcraft:sichuan/fan/full_flush` | Full Flush |
| `mahjongcraft:sichuan/fan/seven_pairs` | Seven Pairs |
| `mahjongcraft:sichuan/fan/terminals_in_all_sets` | Terminals in All Sets |
| `mahjongcraft:sichuan/fan/two_five_eight_all_pungs` | 2-5-8 All Pungs |
| `mahjongcraft:sichuan/fan/full_flush_all_pungs` | Full Flush All Pungs |
| `mahjongcraft:sichuan/fan/full_flush_seven_pairs` | Full Flush Seven Pairs |
| `mahjongcraft:sichuan/fan/win_after_kan` | Win After a Kan |
| `mahjongcraft:sichuan/fan/win_on_kan_discard` | Win on a Kan Discard |
| `mahjongcraft:sichuan/fan/robbing_kan` | Robbing a Kan |
| `mahjongcraft:sichuan/fan/last_tile` | Last Tile |
| `mahjongcraft:sichuan/fan/golden_single_wait` | Golden Single Wait |
| `mahjongcraft:sichuan/fan/self_draw` | Self-Draw Bonus |
| `mahjongcraft:sichuan/fan/heavenly_win` | Heavenly Win |
| `mahjongcraft:sichuan/fan/earthly_win` | Earthly Win |

#### Guobiao fan

| ID | Name |
| --- | --- |
| `mahjongcraft:guobiao/fan/big_four_winds` | Big Four Winds |
| `mahjongcraft:guobiao/fan/big_three_dragons` | Big Three Dragons |
| `mahjongcraft:guobiao/fan/all_green` | All Green |
| `mahjongcraft:guobiao/fan/nine_gates` | Nine Gates |
| `mahjongcraft:guobiao/fan/four_kongs` | Four Kongs |
| `mahjongcraft:guobiao/fan/seven_shifted_pairs` | Seven Shifted Pairs |
| `mahjongcraft:guobiao/fan/thirteen_orphans` | Thirteen Orphans |
| `mahjongcraft:guobiao/fan/all_terminals` | All Terminals |
| `mahjongcraft:guobiao/fan/little_four_winds` | Little Four Winds |
| `mahjongcraft:guobiao/fan/little_three_dragons` | Little Three Dragons |
| `mahjongcraft:guobiao/fan/all_honors` | All Honors |
| `mahjongcraft:guobiao/fan/four_concealed_pungs` | Four Concealed Pungs |
| `mahjongcraft:guobiao/fan/pure_terminal_chows` | Pure Terminal Chows |
| `mahjongcraft:guobiao/fan/quadruple_chow` | Quadruple Chow |
| `mahjongcraft:guobiao/fan/four_pure_shifted_pungs` | Four Pure Shifted Pungs |
| `mahjongcraft:guobiao/fan/four_pure_shifted_chows` | Four Pure Shifted Chows |
| `mahjongcraft:guobiao/fan/three_kongs` | Three Kongs |
| `mahjongcraft:guobiao/fan/all_terminals_and_honors` | All Terminals and Honors |
| `mahjongcraft:guobiao/fan/seven_pairs` | Seven Pairs |
| `mahjongcraft:guobiao/fan/greater_honors_and_knitted_tiles` | Greater Honors and Knitted Tiles |
| `mahjongcraft:guobiao/fan/all_even_pungs` | All Even Pungs |
| `mahjongcraft:guobiao/fan/full_flush` | Full Flush |
| `mahjongcraft:guobiao/fan/pure_triple_chow` | Pure Triple Chow |
| `mahjongcraft:guobiao/fan/pure_shifted_pungs` | Pure Shifted Pungs |
| `mahjongcraft:guobiao/fan/upper_tiles` | Upper Tiles |
| `mahjongcraft:guobiao/fan/middle_tiles` | Middle Tiles |
| `mahjongcraft:guobiao/fan/lower_tiles` | Lower Tiles |
| `mahjongcraft:guobiao/fan/pure_straight` | Pure Straight |
| `mahjongcraft:guobiao/fan/three_suited_terminal_chows` | Three-Suited Terminal Chows |
| `mahjongcraft:guobiao/fan/pure_shifted_chows` | Pure Shifted Chows |
| `mahjongcraft:guobiao/fan/all_fives` | All Fives |
| `mahjongcraft:guobiao/fan/triple_pung` | Triple Pung |
| `mahjongcraft:guobiao/fan/three_concealed_pungs` | Three Concealed Pungs |
| `mahjongcraft:guobiao/fan/lesser_honors_and_knitted_tiles` | Lesser Honors and Knitted Tiles |
| `mahjongcraft:guobiao/fan/knitted_straight` | Knitted Straight |
| `mahjongcraft:guobiao/fan/upper_four` | Upper Four |
| `mahjongcraft:guobiao/fan/lower_four` | Lower Four |
| `mahjongcraft:guobiao/fan/big_three_winds` | Big Three Winds |
| `mahjongcraft:guobiao/fan/mixed_straight` | Mixed Straight |
| `mahjongcraft:guobiao/fan/reversible_tiles` | Reversible Tiles |
| `mahjongcraft:guobiao/fan/mixed_triple_chow` | Mixed Triple Chow |
| `mahjongcraft:guobiao/fan/mixed_shifted_pungs` | Mixed Shifted Pungs |
| `mahjongcraft:guobiao/fan/chicken_hand` | Chicken Hand |
| `mahjongcraft:guobiao/fan/last_tile_draw` | Last Tile Draw |
| `mahjongcraft:guobiao/fan/last_tile_claim` | Last Tile Claim |
| `mahjongcraft:guobiao/fan/out_with_replacement_tile` | Out with Replacement Tile |
| `mahjongcraft:guobiao/fan/robbing_the_kong` | Robbing the Kong |
| `mahjongcraft:guobiao/fan/all_pungs` | All Pungs |
| `mahjongcraft:guobiao/fan/half_flush` | Half Flush |
| `mahjongcraft:guobiao/fan/mixed_shifted_chows` | Mixed Shifted Chows |
| `mahjongcraft:guobiao/fan/all_types` | All Types |
| `mahjongcraft:guobiao/fan/melded_hand` | Melded Hand |
| `mahjongcraft:guobiao/fan/two_concealed_kongs` | Two Concealed Kongs |
| `mahjongcraft:guobiao/fan/two_dragon_pungs` | Two Dragon Pungs |
| `mahjongcraft:guobiao/fan/melded_and_concealed_kongs` | Melded and Concealed Kongs |
| `mahjongcraft:guobiao/fan/outside_hand` | Outside Hand |
| `mahjongcraft:guobiao/fan/fully_concealed_hand` | Fully Concealed Hand |
| `mahjongcraft:guobiao/fan/two_melded_kongs` | Two Melded Kongs |
| `mahjongcraft:guobiao/fan/last_tile` | Last Tile |
| `mahjongcraft:guobiao/fan/dragon_pung` | Dragon Pung |
| `mahjongcraft:guobiao/fan/prevalent_wind` | Prevalent Wind |
| `mahjongcraft:guobiao/fan/seat_wind` | Seat Wind |
| `mahjongcraft:guobiao/fan/concealed_hand` | Concealed Hand |
| `mahjongcraft:guobiao/fan/all_chows` | All Chows |
| `mahjongcraft:guobiao/fan/tile_hog` | Tile Hog |
| `mahjongcraft:guobiao/fan/double_pung` | Double Pung |
| `mahjongcraft:guobiao/fan/two_concealed_pungs` | Two Concealed Pungs |
| `mahjongcraft:guobiao/fan/concealed_kong` | Concealed Kong |
| `mahjongcraft:guobiao/fan/all_simples` | All Simples |
| `mahjongcraft:guobiao/fan/pure_double_chow` | Pure Double Chow |
| `mahjongcraft:guobiao/fan/mixed_double_chow` | Mixed Double Chow |
| `mahjongcraft:guobiao/fan/short_straight` | Short Straight |
| `mahjongcraft:guobiao/fan/two_terminal_chows` | Two Terminal Chows |
| `mahjongcraft:guobiao/fan/pung_of_terminals_or_honors` | Pung of Terminals or Honors |
| `mahjongcraft:guobiao/fan/melded_kong` | Melded Kong |
| `mahjongcraft:guobiao/fan/one_voided_suit` | One Voided Suit |
| `mahjongcraft:guobiao/fan/no_honors` | No Honors |
| `mahjongcraft:guobiao/fan/edge_wait` | Edge Wait |
| `mahjongcraft:guobiao/fan/closed_wait` | Closed Wait |
| `mahjongcraft:guobiao/fan/single_wait` | Single Wait |
| `mahjongcraft:guobiao/fan/self_drawn` | Self-Drawn |
| `mahjongcraft:guobiao/fan/flower_tile` | Flower Tile |

#### Hong Kong fan

| ID | Name |
| --- | --- |
| `mahjongcraft:hongkong/fan/big_four_winds` | Big Four Winds |
| `mahjongcraft:hongkong/fan/small_four_winds` | Small Four Winds |
| `mahjongcraft:hongkong/fan/all_honors` | All Honors |
| `mahjongcraft:hongkong/fan/all_terminals` | All Terminals |
| `mahjongcraft:hongkong/fan/four_concealed_triplets` | Four Concealed Triplets |
| `mahjongcraft:hongkong/fan/four_kongs` | Four Kongs |
| `mahjongcraft:hongkong/fan/heavenly_hand` | Heavenly Hand |
| `mahjongcraft:hongkong/fan/earthly_hand` | Earthly Hand |
| `mahjongcraft:hongkong/fan/thirteen_orphans` | Thirteen Orphans |
| `mahjongcraft:hongkong/fan/consecutive_kong_win` | Consecutive Kong Win |
| `mahjongcraft:hongkong/fan/nine_gates` | Nine Gates |
| `mahjongcraft:hongkong/fan/big_flower_win` | Big Flower Win |
| `mahjongcraft:hongkong/fan/full_flush` | Full Flush |
| `mahjongcraft:hongkong/fan/big_three_dragons` | Big Three Dragons |
| `mahjongcraft:hongkong/fan/half_flush` | Half Flush |
| `mahjongcraft:hongkong/fan/all_triplets` | All Triplets |
| `mahjongcraft:hongkong/fan/small_three_dragons` | Small Three Dragons |
| `mahjongcraft:hongkong/fan/small_flower_win` | Small Flower Win |
| `mahjongcraft:hongkong/fan/all_sequences` | All Sequences |
| `mahjongcraft:hongkong/fan/mixed_terminals` | Mixed Terminals |
| `mahjongcraft:hongkong/fan/dragon_triplet` | Dragon Triplet |
| `mahjongcraft:hongkong/fan/prevailing_wind` | Prevailing Wind |
| `mahjongcraft:hongkong/fan/seat_wind` | Seat Wind |
| `mahjongcraft:hongkong/fan/concealed_hand` | Concealed Hand |
| `mahjongcraft:hongkong/fan/self_draw` | Self-Draw |
| `mahjongcraft:hongkong/fan/kong_replacement` | Kong Replacement |
| `mahjongcraft:hongkong/fan/robbing_kong` | Robbing the Kong |
| `mahjongcraft:hongkong/fan/last_wall_tile` | Last Wall Tile |
| `mahjongcraft:hongkong/fan/flower_set` | Flower Set |
| `mahjongcraft:hongkong/fan/seat_flower` | Seat Flower |
| `mahjongcraft:hongkong/fan/no_flowers` | No Flowers |
