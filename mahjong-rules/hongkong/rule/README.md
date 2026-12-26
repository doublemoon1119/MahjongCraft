# Hong Kong Rule

## Purpose

The built-in Hong Kong mahjong rule, packaged as an extension that uses only the public
[extension API](../../../mahjong-extension/api/README.md).

## Rule Basis

Fan counting follows the general rules the Hong Kong Mahjong Association published in 2025:

- Every fan whose conditions hold is added. The total is capped at 10 fan, and a limit hand scores 10 by itself.
- The minimum is 3 fan by default and can be lowered. Flowers count towards it.
- A win by discard is paid by the discarder alone. A self-drawn win is paid by all three opponents, each half of
  the discard amount.
- The association's point table starts at 3 fan. The amounts for 1 and 2 fan continue its doubling downwards.
- Two common house variations can be chosen instead. With the shared payment, the discarder pays half and the other two
  opponents a quarter each. On the full spicy scale, points double with every fan up to the limit.

## Responsibilities

- Tile types of the eight flowers.
- Win detection: four sets and a pair, thirteen orphans, and wins with seven or eight flowers.
- Fan counting: the 31 fans and the highest-scoring reading of a hand.
- The point tables and who pays.

## Boundaries

- Production code depends only on `mahjong-extension-api` and uses only its protected API.
  `verifyPublicApiUsage` checks this.
- Facts that cannot be read from a hand, such as winning on the last tile of the wall, are inputs of the fan
  calculation.
