# Bugfix Requirements Document

## Introduction

In Versus_Style Matches (today the Practice vs computer mode), a player who spends their Energy_Pool in round 1 starts round 2 with zero energy. From then on every punch, kick, special and block is refused with "NO ENERGY", so the player can only move for the rest of the Match. The player reads this as "the action buttons stop working". A tied round leads to sudden death, which has no timer and adds no energy, so two Fighters with no energy left can stand there forever. The player also wants a dash in both directions. Today the only dash is Lunara's special, which always goes toward the opponent.

The user chose to split each Fighter's Energy_Pool across the rounds of a Match. Each round releases an equal share, and energy a Fighter does not spend carries forward to the next round. The total energy a Fighter spends in a Match still never exceeds the Energy_Pool it brought in. This replaces the current per-Match rule that energy only carries between rounds (kingmoth Requirement 7.2) with a per-round allocation of the same pool. Energy still never regenerates inside a round.

Terms used below:
- **Starting pool**: the Energy_Pool a Fighter brings into the Match.
- **Regular rounds**: the most rounds a Match can have without sudden death, which is 2 × the rounds required to win, minus 1 (3 with the current combat table).
- **Round share**: the starting pool divided by the number of regular rounds, rounded down.
- **Unreleased shares**: round shares that no round has received yet.
- **Round energy**: the energy a Fighter can spend in the current round.

## Bug Analysis

### Current Behavior (Defect)

1.1 WHEN a Fighter spends some or all of its energy in a round and the next regular round starts THEN the system starts that round with only the energy left over from the previous round and adds no new energy, so the Fighter often starts round 2 or round 3 with 0 energy

1.2 WHEN a Fighter has 0 energy, or less than the cost of every action, in round 2 or later THEN the system refuses every punch, kick, special and block press with the insufficient-energy indicator for the rest of the Match, leaving the player with only move, jump and crouch

1.3 WHEN a sudden-death round starts THEN the system adds no new energy, so each Fighter fights sudden death with only what it has left from the tied round

1.4 WHEN neither Fighter can afford any attack during a sudden-death round and no attack is in progress THEN the system never ends the round, because sudden death has no timer and neither Fighter can deal damage

1.5 WHEN the player wants to dash left or right in a Versus_Style Match THEN the system offers no dash control, and the only dash is Lunara's special, which moves only toward the opponent

### Expected Behavior (Correct)

2.1 WHEN a Match starts THEN the system SHALL give each Fighter round energy equal to one round share plus the remainder of dividing the starting pool by the number of regular rounds, and SHALL keep the other round shares as unreleased shares for that Fighter

2.2 WHEN a new regular round starts THEN the system SHALL set each Fighter's round energy to the energy it had left at the end of the previous round plus the next unreleased share, or to the leftover energy alone when no unreleased share remains

2.3 WHEN a sudden-death round starts THEN the system SHALL set each Fighter's round energy to the energy it had left at the end of the tied round plus the next unreleased share, or to the leftover energy alone when no unreleased share remains, and a share released for sudden death SHALL NOT be released again for a later round

2.4 WHEN energy is allocated or spent at any point in a Match THEN the system SHALL keep each Fighter's round energy plus its unreleased shares at or below its starting pool and at or above 0, so the total energy a Fighter spends across all rounds of the Match never exceeds its starting pool

2.5 WHEN a Fighter in round 2 or later has round energy at or above an action's energy cost THEN the system SHALL perform the punch, kick, special or block and deduct its cost from the round energy exactly once, the same way as in round 1

2.6 WHEN a sudden-death round is in progress, no attack is in progress, and both Fighters have round energy lower than the cost of every attack available to them THEN the system SHALL end the round and award it to the Fighter with more remaining health; if health is equal, it SHALL award the round to the Fighter who landed the most recent hit in the Match; if no hit has landed in the Match, it SHALL end the Match as a draw with no winner

2.7 WHEN a Match ends THEN the system SHALL report each Fighter's remaining Energy_Pool in the Match result as its round energy plus its unreleased shares, as a whole number from 0 to its starting pool

2.8 WHILE a Match is in progress THEN the system SHALL show each Fighter's round energy in the Versus_Style HUD and SHALL update it within 100 ms of every change, including the allocation at the start of each round

2.9 WHEN the player pushes the analog stick left or right past the move threshold twice within the double-tap window defined in the combat table THEN the system SHALL start a dash in that direction, toward or away from the opponent, covering the dash distance over the dash duration defined in the combat table

2.10 WHEN the player presses the same move-left or move-right keyboard key twice within the double-tap window THEN the system SHALL start the same dash as the touch double-tap, through the same input mapping, so the dash behaves identically for touch and keyboard

2.11 WHEN a dash starts THEN the system SHALL deduct the dash energy cost defined in the combat table from the Fighter's round energy exactly once

2.12 WHEN a dash is requested and the Fighter's round energy is lower than the dash energy cost THEN the system SHALL refuse the dash, leave the round energy unchanged and show the insufficient-energy indicator for 1 second, and the Fighter SHALL keep walking as a normal move

2.13 WHEN a dash is requested while the Fighter is attacking, blocking, crouching or in the air THEN the system SHALL refuse the dash without deducting energy

2.14 WHILE a dash is in progress THEN the system SHALL keep the Fighter inside the Arena and SHALL NOT move it through the opponent, using the same limits as normal movement

2.15 WHEN the same Match inputs and seed are replayed on the client or the server THEN the system SHALL produce the same dashes, round energy, unreleased shares and outcomes

2.16 WHEN the combat table is loaded at startup and a dash value (distance, duration, energy cost or double-tap window) is missing or invalid THEN the system SHALL fail startup with a clear error naming the field

### Unchanged Behavior (Regression Prevention)

3.1 WHEN a Fighter has round energy at or above an action's cost THEN the system SHALL CONTINUE TO deduct the cost of each punch, kick, special and block exactly once per action from the energy cost in the combat table

3.2 WHEN a Fighter's round energy is lower than an action's cost, or is 0 THEN the system SHALL CONTINUE TO refuse the action, leave the energy unchanged and show the insufficient-energy indicator for 1 second, including for an action priced at 0

3.3 WHILE a round is in progress THEN the system SHALL CONTINUE TO never add energy to a Fighter: energy only changes at the start of a round

3.4 WHEN a Fighter has any amount of energy, including 0 THEN the system SHALL CONTINUE TO let it walk left and right, jump by pushing the stick up and crouch by pulling the stick down, and the keyboard jump and crouch keys SHALL CONTINUE TO work

3.5 WHEN the player holds the stick left or right, or pushes it once THEN the system SHALL CONTINUE TO walk the Fighter at the movement speed in the combat table and SHALL NOT dash

3.6 WHEN a Fighter whose special is a dash (Lunara's Lunar Drift) performs its special THEN the system SHALL CONTINUE TO move it toward the opponent during the startup at the special's speed and cost, separate from the new dash

3.7 WHEN a new round or sudden-death round starts THEN the system SHALL CONTINUE TO reset positions, facing, health to the round-start values, attacks, blocks, jumps, crouches and buffered attacks

3.8 WHEN a Fighter reaches 0 health, the timer runs out with unequal health, or the timer runs out with equal health THEN the system SHALL CONTINUE TO award the round to the opponent, award it to the Fighter with more health, or start sudden death, respectively

3.9 WHEN a sudden-death round is in progress and at least one Fighter can still afford an attack, or an attack is in progress THEN the system SHALL CONTINUE TO end it only when a Fighter's health reaches 0

3.10 WHEN a Fighter wins the required number of rounds THEN the system SHALL CONTINUE TO end the Match and show the winner

3.11 WHEN an attack is pressed while the Fighter is finishing an attack or is in the air THEN the system SHALL CONTINUE TO buffer it for the input buffer ticks and start it when the Fighter is free, if the round energy allows

3.12 WHEN the computer opponent plays a practice Match THEN the system SHALL CONTINUE TO apply the same energy rules to it as to the player, including the per-round allocation

3.13 WHEN a Campaign Stage (Mode 4) is played THEN the system SHALL CONTINUE TO use a single Energy_Pool for the whole Stage with no per-round split, and the Campaign_Style keypad SHALL CONTINUE TO have no dash, jump or crouch

3.14 WHEN a Tournament (Mode 1) winner advances THEN the system SHALL CONTINUE TO carry the remaining Energy_Pool from its Match result into its next Match unchanged

3.15 WHEN a Fighter has 0 health at the start of a Match THEN the system SHALL CONTINUE TO prevent it from entering and show the no-health message

3.16 WHEN the same Match inputs and seed are replayed THEN the system SHALL CONTINUE TO produce identical Match states tick for tick
