# Guobiao Rule

## Purpose

The built-in Guobiao mahjong rule, using only the public
[extension API](../../../mahjong-extension/api/README.md). It is in development and not registered yet.

## Rule Basis

Fan counting follows the 1998 Chinese competition rules. Points those rules leave open follow the
supplementary rules of the Mahjong International League dated 2023-01-14. For example, one melded and one
concealed kong score 5 fan together, and a hand that can only be concealed scores self-drawn instead of fully
concealed when it is self-drawn.

## Responsibilities

- Tile types of the eight flowers.
- Win detection for every winning shape: four sets and a pair, seven pairs, thirteen orphans, honors and
  knitted tiles, and the knitted straight.
- Fan counting: the 81 fans and the extra fan for one melded and one concealed kong, which fans exclude each
  other, and the highest-scoring reading of a hand.

## Boundaries

- Production code depends only on `mahjong-extension-api` and uses only its protected API.
  `verifyPublicApiUsage` checks this.
- Facts that cannot be read from a hand, such as winning on the last tile of the wall, are inputs of the fan
  calculation.
