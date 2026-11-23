# Requirements Document

## Introduction

KingMoth is a fitness app and a game in one Android app.

As a fitness app, KingMoth stands on its own. A player can open it every day to do camera-verified workouts, track runs with GPS, log water, check the nutrients in their food and follow their progress, without ever entering a game mode.

As a game, KingMoth turns that real activity into the strength of a fighter. In the Caterpillar Phase, the AR_Workout_View shows the live camera feed, verifies exercise form with pose estimation, counts Reps, and shows a 3D caterpillar beside the player that grows with each verified Rep. In the Moth Phase, the caterpillar hatches into a 2D pixel-art Fighter. Every action the Fighter takes spends an Energy_Pool that cannot be recharged during a fight.

The game has four modes in two retro J2ME styles:
- Mode 1 Tournament Survivor, Mode 2 Lifetime Ranked and Mode 3 Friend Duel are 1v1 versus fights in the Versus_Style, modeled on Bruce Lee Iron Fist (J2ME).
- Mode 4 Campaign is a single-player side-scrolling beat-em-up in the Campaign_Style, modeled on God of War (J2ME, Nokia).

Modes 1 and 3 count only Camera_Verified exercise. Modes 2 and 4 use all of the player's activity: Camera_Verified exercise, Verified_Runs, and the Self_Reported water and food effects at a lower weight.

All balance values these requirements refer to (multipliers, caps, thresholds, intervals, target ranges, rotation rules, unlock rules and enemy stats) are defined in versioned configuration files. The design lists their default values.

## Glossary

- **KingMoth_App**: The complete Android client application, containing the fitness features, the Workout_Tracker, the Combat_Engine and the UI.
- **Fitness_Dashboard**: The home screen of the KingMoth_App, which shows the player's activity, goals and Streak for the current Calendar_Day.
- **Games_Section**: The part of the KingMoth_App that contains the four game modes.
- **Workout_Tracker**: The component that captures camera video, estimates body pose, verifies exercise form and counts Reps.
- **Pose_Estimator**: The Workout_Tracker subcomponent that extracts body keypoints from each camera frame.
- **AR_Workout_View**: The workout screen that combines the live camera feed, the body keypoint overlay, the SceneView_Overlay and the workout HUD.
- **SceneView_Overlay**: The transparent 3D layer, rendered with the SceneView library, that is drawn over the live camera feed in the AR_Workout_View.
- **Caterpillar_Model**: The 3D caterpillar model drawn by the SceneView_Overlay, whose size reflects the active Energy_Pool.
- **Supported_Exercise**: An exercise the Workout_Tracker can verify: pushup, squat, plank, lunge, jumping jack, situp, burpee, mountain climber, high knees or wall sit.
- **Cycle_Exercise**: A Supported_Exercise that is counted per movement cycle: pushup, squat, lunge, jumping jack, situp, burpee, mountain climber or high knees.
- **Hold_Exercise**: A Supported_Exercise that is counted by held time: plank or wall sit.
- **Form_Rules**: The per-exercise configuration that defines the required keypoints, the required camera orientation, the phases of a movement cycle, the joint-angle thresholds, the minimum cycle duration, the hold tolerance and the Hold_Rep_Interval.
- **Hold_Time**: The accumulated whole seconds a Hold_Exercise has been held with valid form.
- **Hold_Rep_Interval**: The amount of Hold_Time, defined in the Form_Rules, that counts as one Rep.
- **Rep**: One complete movement cycle of a Cycle_Exercise whose form passes verification, or one full Hold_Rep_Interval of a Hold_Exercise.
- **Camera_Verified**: Describes a Rep counted by the Workout_Tracker from live camera pose tracking.
- **Workout_Session**: A continuous period during which the Workout_Tracker is active for one player.
- **Workout_Plan**: A guided sequence of Supported_Exercises, each with a target Rep count or target Hold_Time, defined in the workout configuration.
- **Daily_Challenge**: The set of Supported_Exercises and targets that the rotation rules in the workout configuration select for one Calendar_Day.
- **Run_Tracker**: The component that records runs with GPS location and the step counter sensor.
- **Run_Record**: The record of one run: a unique identifier, start and end times, distance, duration, average pace, step count, route and verification status.
- **Verified_Run**: A Run_Record that passes every run plausibility check.
- **Run_Challenge**: A run goal defined in the activity configuration, such as a distance within a time limit or a weekly total distance.
- **Stamina**: The Fighter stat derived from Verified_Runs and completed Run_Challenges. Stamina raises the Energy_Pool cap in Mode 2 and Mode 4.
- **Hydration_Target**: The daily water intake goal that the player sets within the range defined in the activity configuration.
- **Hydration_Entry**: One logged amount of water intake, with a timestamp.
- **Rejuvenation**: The effect granted for the rest of a Calendar_Day when that day's Hydration_Entries reach the Hydration_Target. It is a health bonus, defined in the conversion table, applied to Mode 2 and Mode 4 Fighters.
- **Food_Log**: The player's record of eaten foods. Each entry has a food name, amount, meal type, time, calories and nutrients.
- **Daily_Nutrient_Goals**: The player's daily targets for calories, protein, carbohydrates and fat, set within the ranges defined in the nutrition configuration.
- **Nutrition_Bonus**: The effect granted for the rest of a Calendar_Day when that day's Food_Log totals meet the Daily_Nutrient_Goals within the tolerances defined in the nutrition configuration. It is an attack and armor bonus, defined in the conversion table, applied to Mode 2 and Mode 4 Fighters.
- **KingMoth_Server**: The Ktor backend that hosts the Workout_Ledger, the Matchmaking_Service and the Nutrition_Proxy.
- **Nutrition_Proxy**: The KingMoth_Server endpoints that query USDA FoodData Central and the Gemini API with API keys held only on the server.
- **Food_Photo**: A photo of a meal that the player takes or picks in the food log to identify its foods.
- **Self_Reported**: Describes data the phone cannot verify: Hydration_Entries, Food_Log entries and records imported from Health Connect.
- **Challenge_Bonus**: The stat bonus, defined in the conversion table, granted for a completed Daily_Challenge or Run_Challenge.
- **Qualifying_Activity**: At least one Camera_Verified Rep or one Verified_Run within a Calendar_Day.
- **Streak**: The number of consecutive Calendar_Days, ending with the current or the previous Calendar_Day, that each contain Qualifying_Activity.
- **Calendar_Day**: A day in the time zone stored in the player's profile.
- **Daily_Activity_Pool**: The Fighter_Stats and Energy_Pool derived from one Calendar_Day's Camera_Verified Reps and Verified_Runs, plus that day's Rejuvenation, Nutrition_Bonus and Challenge_Bonus. Mode 4 uses it.
- **Stat_Converter**: The component that converts verified activity into Fighter_Stats and Energy_Pool.
- **Fighter**: The player-controlled 2D character used in the Moth Phase.
- **Fighter_Stats**: The health, armor, attack power and Stamina values of a Fighter.
- **Energy_Pool**: The reserve of energy a Fighter holds, derived from verified activity.
- **Combat_Engine**: The component that simulates 2D fights, including movement, attacks, blocks, damage, energy consumption and computer-controlled enemies.
- **Arena**: The side-view 2D fight stage of a Versus_Style Match.
- **Match**: One fight between two Fighters in Mode 1, Mode 2 or Mode 3, consisting of one or more rounds.
- **Matchmaking_Service**: The online service that pairs players and hosts Matches.
- **Workout_Ledger**: The persistent, server-side record of each player's Rep records, Run_Records, Hydration_Entries and Food_Log entries, with timestamps.
- **Tournament**: A seasonal event with a Logging_Window followed by a Survival_Bracket.
- **Logging_Window**: The fixed time period during which Reps count toward a Tournament Energy_Pool.
- **Survival_Bracket**: The online elimination bracket in which a Fighter's health does not regenerate between Matches.
- **Leaderboard**: The global ranking of players by Ranked_Rating.
- **Ranked_Rating**: The numeric score of a player, updated after each ranked Match.
- **Duel**: A Mode 3 Match between two friends.
- **Sprint_Timer**: The custom countdown set for a Duel, in a range of 1 minute to 24 hours.
- **Campaign**: Mode 4, a single-player progression through Stages against computer-controlled enemies.
- **Stage**: One side-scrolling Campaign level with one or more Enemy_Waves, defined in the campaign configuration.
- **Enemy_Wave**: A group of computer-controlled enemies that spawns at a defined position in a Stage.
- **Pixel_Style**: The shared retro J2ME visual rules: low-resolution pixel art, a limited color palette and integer nearest-neighbor scaling.
- **Versus_Style**: The 1v1 screen style of Modes 1 to 3, modeled on Bruce Lee Iron Fist: two Fighters facing each other on one ground line, portraits in both top corners, health bars across the top, and the round number and timer in the center.
- **Campaign_Style**: The side-scrolling screen style of Mode 4, modeled on God of War (J2ME): a decorated HUD in the top-left with an emblem, a health bar, an energy bar and an orb counter, and a phone-keypad style touch control overlay.

## Requirements

### Requirement 1: AR Workout View

**User Story:** As a player, I want to see myself on camera with my form tracked and my caterpillar growing beside me, so that every rep visibly builds my fighter without wearable hardware.

#### Acceptance Criteria

1. WHEN the player starts a Workout_Session, THE Workout_Tracker SHALL request camera permission if it has not been granted.
2. WHEN camera permission is granted, THE Pose_Estimator SHALL extract body keypoints from the camera feed at a minimum of 15 frames per second, measured as a rolling average over any 1-second window.
3. WHILE a Workout_Session is active, THE AR_Workout_View SHALL display the live camera feed with an overlay of the detected body keypoints, updating the overlay within 200 milliseconds of each processed frame.
4. IF camera permission is denied, THEN THE KingMoth_App SHALL NOT start the Workout_Session, SHALL display a message indicating that camera access is required for pose tracking, and SHALL offer an action that opens the device permission settings.
5. IF fewer than the required body keypoints for the selected Supported_Exercise are detected continuously for more than 2 seconds, THEN THE Workout_Tracker SHALL display a prompt telling the player to adjust their position, and SHALL remove the prompt within 1 second after all required keypoints are detected again.
6. WHEN the player ends a Workout_Session, THE Workout_Tracker SHALL stop camera capture and release the camera within 1 second, so that other applications can access the camera.
7. IF the camera is unavailable, is in use by another application, or stops delivering frames for more than 3 seconds during a Workout_Session, THEN THE Workout_Tracker SHALL display an error message indicating the camera cannot be accessed, and SHALL preserve the Rep counts and elapsed time recorded up to that moment.
8. WHEN a Workout_Session starts, THE Workout_Tracker SHALL use the front camera, and SHALL allow the player to switch to the rear camera during the Workout_Session without resetting the Rep count or Hold_Time.
9. WHILE a Workout_Session is active, THE SceneView_Overlay SHALL render the Caterpillar_Model as a 3D model positioned beside the player's detected body, and SHALL update its position within 200 milliseconds of each change in the detected body position.
10. WHEN a Rep is counted, THE SceneView_Overlay SHALL play the Caterpillar_Model grow animation and SHALL resize the Caterpillar_Model to the size for the resulting Energy_Pool within 1 second.
11. IF the Caterpillar_Model fails to load or render, THEN THE AR_Workout_View SHALL continue the Workout_Session with the keypoint overlay and Rep counting unchanged, SHALL display an indicator that the 3D caterpillar is unavailable, and SHALL NOT display a substitute model.
12. WHILE the SceneView_Overlay is rendering, THE AR_Workout_View SHALL keep pose extraction at or above the frame rate in criterion 2.

### Requirement 2: Exercise Form Verification

**User Story:** As a player, I want a wide range of exercises verified for correct form, so that only genuine effort earns strength and my workouts never get repetitive.

#### Acceptance Criteria

1. WHEN the player selects a Supported_Exercise, THE Workout_Tracker SHALL load the Form_Rules for that exercise within 500 milliseconds, SHALL reset the Rep count and Hold_Time to 0 for the new selection, and SHALL display the camera orientation (front view or side view) and placement guidance that the Form_Rules require.
2. WHEN the Pose_Estimator detects a full movement cycle of a Cycle_Exercise in which every joint-angle threshold in the Form_Rules for that exercise is met, THE Workout_Tracker SHALL count exactly one Rep within 300 milliseconds of the cycle completing.
3. IF a movement cycle of a Cycle_Exercise fails any joint-angle threshold in the Form_Rules for the selected exercise, THEN THE Workout_Tracker SHALL withhold the Rep, leave the Rep count unchanged, and display a message naming the failed form fault within 300 milliseconds of the cycle completing. The message SHALL remain visible for 3 seconds or until the next movement cycle begins, whichever comes first.
4. WHILE the player holds a Hold_Exercise with every joint angle within the hold tolerance in the Form_Rules, THE Workout_Tracker SHALL increase the Hold_Time by 1 second for each 1 second elapsed, with a tolerance of ±0.1 second per 10 seconds elapsed.
5. WHEN the Hold_Time reaches each additional full Hold_Rep_Interval of accumulated hold time, THE Workout_Tracker SHALL count one Rep.
6. IF a joint angle leaves the hold tolerance during a Hold_Exercise, THEN THE Workout_Tracker SHALL pause the Hold_Time timer within 500 milliseconds, retain the accumulated Hold_Time value, and display the hold form fault.
7. WHEN every joint angle returns within the hold tolerance after a pause, THE Workout_Tracker SHALL resume the Hold_Time timer from the retained value within 500 milliseconds.
8. WHILE a Workout_Session is active, THE Workout_Tracker SHALL display the current Rep count as a whole number from 0 to 9,999 and SHALL update it within 300 milliseconds of each Rep being counted.
9. WHEN a Rep is counted, THE Workout_Tracker SHALL play a confirmation sound lasting no more than 1 second and display a visual indicator for 1 second, both starting within 300 milliseconds of the Rep being counted.
10. IF the Pose_Estimator fails to detect the player's body for more than 2 seconds during a Workout_Session, THEN THE Workout_Tracker SHALL pause Rep counting and the Hold_Time timer, retain the current Rep count and Hold_Time value, and display a message indicating that the player is not detected.
11. WHEN the selected exercise is a pushup, THE Workout_Tracker SHALL count a Rep only for a cycle from arms extended to the bottom position and back in which the elbow angle reaches the depth and lockout thresholds and the shoulder-hip-ankle body line stays within tolerance, and SHALL otherwise name the fault as shallow depth, incomplete lockout or sagging body line.
12. WHEN the selected exercise is a squat, THE Workout_Tracker SHALL count a Rep only for a cycle from standing to the bottom position and back in which the knee angle reaches the depth threshold and the torso lean stays within tolerance, and SHALL otherwise name the fault as shallow depth, excessive lean or incomplete return to standing.
13. WHEN the selected exercise is a lunge, THE Workout_Tracker SHALL count one Rep per leg for a cycle in which the front and rear knee angles both reach the lunge depth thresholds and the torso stays upright within tolerance, and SHALL otherwise name the fault as shallow depth, leaning torso or incomplete return to standing.
14. WHEN the selected exercise is a jumping jack, THE Workout_Tracker SHALL count a Rep only for a cycle in which both wrists rise above head height and the ankle spread exceeds the spread threshold, followed by a return to arms down and feet together, and SHALL otherwise name the fault as arms too low, feet too close or incomplete return.
15. WHEN the selected exercise is a situp, THE Workout_Tracker SHALL count a Rep only for a cycle from lying flat to sitting up in which the torso-thigh angle closes past the situp threshold and then opens past the lying threshold, and SHALL otherwise name the fault as incomplete situp or incomplete return.
16. WHEN the selected exercise is a burpee, THE Workout_Tracker SHALL count a Rep only for the full sequence of squat, plank position with a straight body line, return to squat, and standing jump with full hip extension, in that order, and SHALL otherwise name the missing or failed phase.
17. WHEN the selected exercise is a mountain climber, THE Workout_Tracker SHALL count one Rep per left and right pair of knee drives in which each knee passes the drive threshold toward the chest while the body line stays within plank tolerance, and SHALL otherwise name the fault as short knee drive or sagging body line.
18. WHEN the selected exercise is high knees, THE Workout_Tracker SHALL count one Rep per left and right pair in which each knee rises above hip height, and SHALL otherwise name the fault as knee below hip.
19. WHEN the selected exercise is a plank, THE Workout_Tracker SHALL accrue Hold_Time only while the shoulder-hip-ankle body line stays within the plank tolerance, and SHALL otherwise name the fault as sagging or piked hips, or as body not horizontal when the torso is not near horizontal.
20. WHEN the selected exercise is a wall sit, THE Workout_Tracker SHALL accrue Hold_Time only while the knee angle stays within the wall sit knee tolerance and the torso stays vertical within tolerance, and SHALL otherwise name the fault as knees too straight or leaning torso.

### Requirement 3: Anti-Cheat and Rep Ledger

**User Story:** As a competitor, I want the system to detect cheating, so that rankings reflect real physical effort.

#### Acceptance Criteria

1. IF the Workout_Tracker detects a pre-recorded video, a static image, or a screen being used as the camera source, THEN THE Workout_Tracker SHALL reject every Rep counted since the detection began, SHALL display a notice within 2 seconds identifying the camera source as invalid, and SHALL retain Reps accepted before the detection began.
2. IF a single exercise cycle completes in less than the minimum cycle duration in the Form_Rules for that exercise, THEN THE Workout_Tracker SHALL reject that Rep, SHALL NOT increment the Rep count, and SHALL display a notice within 1 second indicating the Rep was too fast.
3. IF more than one person is detected in the camera frame, THEN THE Workout_Tracker SHALL track only the person closest to the camera, SHALL ignore all other persons for Rep counting, and SHALL display a notice within 1 second indicating that multiple people were detected.
4. WHEN a Workout_Session ends, THE Workout_Tracker SHALL submit all verified Rep records to the Workout_Ledger within 5 seconds, each containing a unique record identifier, exercise type, count, and a timestamp for each Rep.
5. IF the Workout_Ledger submission fails or does not respond within 10 seconds, THEN THE KingMoth_App SHALL store the Rep records on the device without modification, SHALL notify the user that submission is pending, and SHALL retry submission each time connectivity is detected, up to 5 attempts per record set, until the Workout_Ledger confirms receipt.
6. IF the Workout_Ledger receives a Rep record whose unique record identifier matches an already accepted record, THEN THE Workout_Ledger SHALL discard the duplicate, SHALL keep the original record unchanged, and SHALL return a response to the sender indicating the record was already accepted.
7. IF the 5 retry attempts in criterion 5 are exhausted without confirmation, THEN THE KingMoth_App SHALL keep the Rep records on the device and SHALL display a notice offering the user a manual resubmit action.

### Requirement 4: Rep-to-Stat Conversion

**User Story:** As a player, I want my verified activity converted into fighter stats and energy, so that my real-world effort determines my strength.

#### Acceptance Criteria

1. THE Stat_Converter SHALL derive Fighter_Stats and Energy_Pool only from verified Reps, Verified_Runs and the bonuses defined in these requirements, and SHALL exclude unverified Reps and unverified Run_Records from every calculation.
2. THE Stat_Converter SHALL assign each Fighter a base health of 0, base armor of 0, base attack power of 0, base Stamina of 0 and base energy of 0 before any activity is applied.
3. WHEN verified Reps are applied, THE Stat_Converter SHALL add each Supported_Exercise's Reps to the stat that the conversion table assigns to that exercise, using the non-negative per-Rep multiplier that the conversion table defines for that exercise.
4. WHEN verified Reps are applied, THE Stat_Converter SHALL convert the total count of verified Reps across all exercise types into Energy_Pool at the fixed per-Rep rate defined in the conversion table.
5. THE Stat_Converter SHALL produce identical Fighter_Stats and Energy_Pool for identical sets of verified activity and bonuses, regardless of the order or timestamps in which the records were recorded.
6. WHEN the Stat_Converter produces Fighter_Stats, THE Stat_Converter SHALL cap each stat, and the Energy_Pool, at the maximum value defined for it in the conversion table, and SHALL round each calculated value down to the nearest whole number.
7. WHEN verified Reps are added to a pool, THE KingMoth_App SHALL update the Caterpillar_Model within 1 second so that its size is proportional to the resulting Energy_Pool, from minimum size at an Energy_Pool of 0 to maximum size at the Energy_Pool cap.
8. IF a Fighter has a health of 0 at the start of a Match or Stage, THEN THE KingMoth_App SHALL prevent that Fighter from entering the Match or Stage, SHALL display a message stating that the Fighter has no health and directing the player to the Workout_Tracker, and SHALL leave the Fighter's stats unchanged.
9. IF the conversion table is missing or contains a missing or negative value for any stat, rate, bonus or cap, THEN THE Stat_Converter SHALL reject the conversion, SHALL leave the existing Fighter_Stats and Energy_Pool unchanged, and THE KingMoth_App SHALL display an error message indicating that stats could not be calculated.
10. WHEN the Stat_Converter applies Rejuvenation and Nutrition_Bonus, THE Stat_Converter SHALL limit their combined addition to each stat to the Self_Reported cap fraction defined in the conversion table, applied to that stat's value derived from verified activity.
11. IF the conversion table defines a Self_Reported cap fraction of 1 or more, THEN THE Stat_Converter SHALL reject the conversion table as invalid under criterion 9.

### Requirement 5: Caterpillar-to-Moth Hatching

**User Story:** As a player, I want to hatch from caterpillar to moth when I enter a fight, so that the transition from workout to fight feels like a payoff.

#### Acceptance Criteria

1. WHEN the player enters the arena and a Match is about to start, THE KingMoth_App SHALL play a hatching animation with a duration of 3 to 5 seconds that transitions the Caterpillar visual into the Fighter, ending with the Fighter visual fully displayed.
2. WHEN the hatching animation reaches its final frame, THE Combat_Engine SHALL start the Match within 500 milliseconds.
3. WHEN the player selects a skip control during the hatching animation, THE KingMoth_App SHALL end the animation within 200 milliseconds, display the Fighter visual, and THE Combat_Engine SHALL start the Match within 500 milliseconds of the selection.
4. WHILE the hatching animation is playing, THE KingMoth_App SHALL display the skip control and keep it selectable from the first frame of the animation.
5. IF the hatching animation fails to load or fails to play, THEN THE KingMoth_App SHALL skip the animation, display the Fighter visual, and THE Combat_Engine SHALL start the Match within 1 second of the failure.
6. WHEN the player selects the skip control more than once during a single hatching animation, THE KingMoth_App SHALL start the Match exactly once.
7. WHEN a Stage is about to start, THE KingMoth_App SHALL play the hatching animation and SHALL apply criteria 2 to 6 with the Stage in place of the Match.

### Requirement 6: 2D Arcade Combat

**User Story:** As a player, I want classic 2D arcade combat, so that fights feel like the Java-era games I remember.

#### Acceptance Criteria

1. WHEN a round of a Match starts, THE Combat_Engine SHALL render the Arena as a side view with exactly two Fighters facing each other, one on each side of the Arena center, each turned toward the other.
2. WHEN the player issues a move left or move right input, THE Combat_Engine SHALL move the Fighter in that direction along the floor at the Fighter's movement speed defined in the combat table, starting within 100 ms of the input.
3. IF a move input would take a Fighter beyond the Arena or Stage boundary, THEN THE Combat_Engine SHALL keep the Fighter at the boundary position and SHALL NOT move it further.
4. WHEN the player issues a punch, kick or combo input, THE Combat_Engine SHALL start the corresponding attack animation within 100 ms of the input.
5. WHEN an attack connects with an opposing Fighter or enemy that is not blocking, THE Combat_Engine SHALL reduce the target's health by the attack's damage minus the target's armor value, with a minimum reduction of 1 health point and with health never falling below 0.
6. WHILE a Fighter or enemy is blocking, THE Combat_Engine SHALL reduce incoming damage by the block reduction percentage defined in the combat table before applying the armor value.
7. WHEN a Fighter's health reaches 0 in a Match, THE Combat_Engine SHALL end the round within 1 second and award it to the opposing Fighter.
8. WHEN a Fighter wins the number of rounds defined as required in the Match settings, THE Combat_Engine SHALL end the Match and display the winner's identity.
9. WHEN the round timer reaches 0 and the Fighters have unequal remaining health, THE Combat_Engine SHALL award the round to the Fighter with the higher remaining health.
10. IF both Fighters have equal remaining health when the round timer reaches 0, THEN THE Combat_Engine SHALL award the round to neither Fighter and SHALL start a sudden-death round.
11. WHILE a sudden-death round is in progress, THE Combat_Engine SHALL end the round when either Fighter's health reaches 0 and SHALL award it to the opposing Fighter.
12. THE Combat_Engine SHALL accept both touch input and keyboard input for move, punch, kick, combo and block actions, and SHALL perform each action identically regardless of input method.
13. WHILE a Stage is in progress, THE Combat_Engine SHALL scroll the Stage view horizontally so that the player's Fighter stays within the central scroll region defined in the campaign configuration.
14. WHILE a Stage is in progress, THE Combat_Engine SHALL simulate every enemy of the active Enemy_Wave at the same time, up to the maximum number of simultaneous enemies defined in the campaign configuration.
15. WHILE a Stage is in progress, THE Combat_Engine SHALL choose each enemy action from the enemy definition in the campaign configuration and a random seed supplied at Stage start, so that the same seed and the same player inputs produce the same Stage outcome.

### Requirement 7: Energy Consumption in Combat

**User Story:** As a player, I want every action in a fight to cost energy that I cannot refill, so that my physical effort is the true limit of my combat.

#### Acceptance Criteria

1. WHEN a Fighter performs a punch, kick, combo or block, THE Combat_Engine SHALL deduct the energy cost defined in the combat table for that action from that Fighter's Energy_Pool within 100 ms of the action starting, and SHALL deduct the cost exactly once per action.
2. THE Combat_Engine SHALL keep every Fighter's Energy_Pool at or below its value at the start of the Match or Stage, and at or above 0, for the duration of the Match or Stage.
3. IF a Fighter's Energy_Pool is lower than the energy cost of an action, THEN THE Combat_Engine SHALL reject the action, SHALL leave the Energy_Pool unchanged, and SHALL display an insufficient-energy indicator for 1 second.
4. WHILE a Fighter's Energy_Pool is zero, THE Combat_Engine SHALL permit that Fighter to move and SHALL reject every punch, kick, combo and block from that Fighter.
5. WHILE a Match or Stage is in progress, THE KingMoth_App SHALL display the current Energy_Pool of each player Fighter in the HUD as a whole number from 0 to the Fighter's starting value, and SHALL update the displayed value within 100 ms of each change to the Energy_Pool.
6. WHEN a Match or Stage ends, THE KingMoth_App SHALL record the remaining Energy_Pool of each player Fighter as a whole number from 0 to the Fighter's starting value, and SHALL make the recorded value available in the Match or Stage result.
7. IF a Fighter's Energy_Pool is lower than the energy cost of a combo at the time the combo is started, THEN THE Combat_Engine SHALL reject the entire combo and SHALL deduct no energy for it.

### Requirement 8: Retro J2ME Pixel Styles

**User Story:** As a player, I want the two retro J2ME looks I remember, a 1v1 versus fighter and a side-scrolling beat-em-up, so that the game feels like a 2000s Java mobile game.

#### Acceptance Criteria

1. THE KingMoth_App SHALL render all Arena, Stage, Fighter and enemy graphics in Pixel_Style, using a single internal render resolution of 240x320 pixels or lower in each dimension and a palette of no more than 64 distinct colors across all Arena, Stage, Fighter and enemy sprites.
2. WHILE a Match is in progress, THE KingMoth_App SHALL display the Versus_Style HUD, in which each Fighter's portrait and health bar appear in the top 20% of the screen height, with the Player 1 portrait and health bar on the left half and the Player 2 portrait and health bar on the right half, and the round counter and countdown timer horizontally centered between the two health bars.
3. WHEN a Fighter's health changes, THE KingMoth_App SHALL update that Fighter's health bar fill so that the filled proportion equals current health divided by maximum health, within 1 pixel of the internal render resolution, within 100 ms of the change.
4. WHILE a Match is in progress, THE KingMoth_App SHALL update the countdown timer display once per second and show the current round number and the total number of rounds in the Match.
5. WHEN an Arena is loaded, THE KingMoth_App SHALL render a side-view Arena background showing a mountain scene or a temple scene, with the Fighters positioned on a single horizontal ground line.
6. THE KingMoth_App SHALL scale all pixel graphics using nearest-neighbor scaling with integer scale factors, so that no interpolated or blended pixels appear at any supported screen size, using letterboxing or pillarboxing to fill any remaining screen area.
7. WHILE a Match or Stage is in progress, THE Combat_Engine SHALL render at a minimum of 30 frames per second, measured as an average over any 10-second interval with no single frame taking longer than 100 ms, on the supported reference device.
8. IF a required Arena, Stage, Fighter or enemy graphic asset fails to load before a Match or Stage starts, THEN THE KingMoth_App SHALL NOT start the Match or Stage, SHALL display an error naming the asset that failed, SHALL offer a retry action, and SHALL leave the Fighter_Stats and Energy_Pool unchanged.
9. WHILE a Stage is in progress, THE KingMoth_App SHALL display the Campaign_Style HUD in the top-left of the screen, containing the emblem, a health bar, an energy bar and an orb counter that shows the current Energy_Pool as a whole number.
10. WHILE a Stage is in progress on a touch screen, THE KingMoth_App SHALL display the Campaign_Style touch overlay as a phone-keypad style grid whose keys map to move, punch, kick, combo and block actions.
11. WHEN a Stage is loaded, THE KingMoth_App SHALL render a side-scrolling Stage background whose layers scroll with the Stage view, with the Fighter and enemies positioned on the Stage floor.
12. THE KingMoth_App SHALL use the Versus_Style for Mode 1, Mode 2 and Mode 3, and SHALL use the Campaign_Style for Mode 4.

### Requirement 9: Mode 1: Tournament Survivor

**User Story:** As an athlete, I want a tournament mode fueled by a season of workouts, so that sustained training pays off in a survival bracket.

#### Acceptance Criteria

1. WHEN a Tournament is created, THE Matchmaking_Service SHALL define a Logging_Window with a start time and an end time, where the end time is later than the start time.
2. IF a Tournament is created with an end time that is not later than its start time, THEN THE Matchmaking_Service SHALL reject the creation, return an error indicating the invalid Logging_Window, and create no Tournament.
3. WHILE the Logging_Window is open, THE Workout_Ledger SHALL add each verified Rep from an enrolled player to that player's Tournament Energy_Pool within 5 seconds of verification.
4. WHEN the Logging_Window ends, THE Matchmaking_Service SHALL lock every Tournament Energy_Pool and Fighter_Stats value so that no later Rep or stat change modifies them.
5. IF a Rep record has a timestamp earlier than the Logging_Window start time or later than the Logging_Window end time, THEN THE Workout_Ledger SHALL exclude that Rep from the Tournament Energy_Pool and leave the Tournament Energy_Pool value unchanged.
6. WHEN the Logging_Window ends, THE Matchmaking_Service SHALL build a Survival_Bracket from all enrolled players that have a Tournament Energy_Pool greater than zero.
7. IF fewer than 2 enrolled players have a Tournament Energy_Pool greater than zero when the Logging_Window ends, THEN THE Matchmaking_Service SHALL cancel the Tournament without building a Survival_Bracket and notify each enrolled player of the cancellation.
8. WHILE a Survival_Bracket is in progress, THE Combat_Engine SHALL carry each Fighter's remaining health and Energy_Pool from one Match into the next without regeneration.
9. WHEN a Fighter loses a Match in the Survival_Bracket, THE Matchmaking_Service SHALL eliminate that player from the Tournament and exclude that player from all later Matches.
10. WHEN only one player remains in the Survival_Bracket, THE Matchmaking_Service SHALL declare that player the Tournament winner.
11. IF a player does not join a scheduled Survival_Bracket Match within 120 seconds of its start, THEN THE Matchmaking_Service SHALL award that Match to the opposing player.
12. IF both players fail to join a scheduled Survival_Bracket Match within 120 seconds of its start, THEN THE Matchmaking_Service SHALL eliminate both players from the Tournament.
13. THE Stat_Converter SHALL derive Tournament Fighter_Stats and Energy_Pool only from Camera_Verified Reps of every Supported_Exercise, and SHALL exclude Run_Records, Stamina, Self_Reported data, Rejuvenation, Nutrition_Bonus and Challenge_Bonus.

### Requirement 10: Mode 2: Lifetime Ranked Leaderboard

**User Story:** As a long-term player, I want ranked matches fueled by all of my activity history, so that daily consistency lifts me up the global leaderboard.

#### Acceptance Criteria

1. WHEN a player requests a ranked Match, THE Stat_Converter SHALL derive the player's Fighter_Stats, Stamina and Energy_Pool from all Camera_Verified Reps and Verified_Runs in the player's Workout_Ledger history, plus the Rejuvenation, Nutrition_Bonus and Challenge_Bonus active for the current Calendar_Day, excluding unverified Reps and unverified Run_Records.
2. WHEN a player requests a ranked Match, THE Matchmaking_Service SHALL pair the player with the available opponent whose Ranked_Rating has the smallest absolute difference from the player's Ranked_Rating. If two or more candidates have equal difference, THE Matchmaking_Service SHALL select the candidate who has waited longest in the queue.
3. WHEN a ranked Match ends, THE Matchmaking_Service SHALL update the Ranked_Rating of both players using the rating formula defined in the design, and SHALL store each updated Ranked_Rating as a whole number of at least 0.
4. THE Leaderboard SHALL list players in descending order of Ranked_Rating, and SHALL order players with equal Ranked_Rating by the earlier time at which they reached that rating.
5. WHEN a ranked Match ends, THE Leaderboard SHALL reflect the updated Ranked_Rating of both players within 10 seconds.
6. WHEN a ranked Match starts, THE Matchmaking_Service SHALL set each Fighter's Energy_Pool to its full value, as derived from the Workout_Ledger history at the time the opponent was paired.
7. IF no opponent is found within 60 seconds of the ranked Match request, THEN THE Matchmaking_Service SHALL display a message to the player stating that no opponent was found, and SHALL offer the options to keep waiting or cancel.
8. IF the player selects cancel, THEN THE Matchmaking_Service SHALL remove the player from the matchmaking queue within 2 seconds and SHALL leave the player's Ranked_Rating unchanged.
9. IF the player selects keep waiting, THEN THE Matchmaking_Service SHALL keep the player in the queue and SHALL display the same message and options again after a further 60 seconds without an opponent.
10. WHEN the Stat_Converter derives a ranked Energy_Pool, THE Stat_Converter SHALL raise the Energy_Pool cap by the amount that the conversion table defines for the Fighter's Stamina.

### Requirement 11: Mode 3: 1v1 Friend Duel

**User Story:** As a player, I want to challenge a friend to a timed workout sprint followed by a duel, so that we can compete head to head from zero.

#### Acceptance Criteria

1. WHEN a player creates a Duel, THE KingMoth_App SHALL accept a Sprint_Timer value from 1 minute to 24 hours (60 seconds to 86400 seconds) in whole-minute increments.
2. IF the entered Sprint_Timer value is below 1 minute, above 24 hours, or not a whole-minute increment, THEN THE KingMoth_App SHALL reject the value, SHALL retain the Duel creation screen without starting the Duel, and SHALL display a message indicating the allowed range of 1 minute to 24 hours.
3. WHEN a player invites a friend to a Duel, THE Matchmaking_Service SHALL deliver the invitation to the friend and SHALL require the friend to accept within 10 minutes before the Sprint_Timer starts.
4. IF the invited friend does not accept within 10 minutes of invitation delivery, THEN THE Matchmaking_Service SHALL cancel the invitation and SHALL display a message to the inviting player indicating the invitation expired.
5. WHEN both players have accepted the Duel, THE KingMoth_App SHALL start the Sprint_Timer for both players within 1 second of each other.
6. THE Stat_Converter SHALL derive Duel Fighter_Stats and Energy_Pool only from Reps verified during the Duel's Sprint_Timer, starting from zero.
7. WHILE the Sprint_Timer is running, THE KingMoth_App SHALL display the remaining time and the player's current verified Rep count, updating the displayed Rep count within 2 seconds of each verified Rep.
8. WHEN the Sprint_Timer reaches zero, THE Workout_Tracker SHALL stop counting Reps and THE KingMoth_App SHALL start the hatching animation for both players.
9. IF a player disconnects during the Sprint_Timer, THEN THE KingMoth_App SHALL preserve that player's verified Reps and SHALL allow reconnection until 5 minutes (300 seconds) after the Sprint_Timer ends.
10. IF a player has not reconnected within 5 minutes (300 seconds) after the Sprint_Timer ends, THEN THE Matchmaking_Service SHALL award the Duel to the opposing player.
11. IF both players have zero verified Reps when the Sprint_Timer reaches zero, THEN THE Matchmaking_Service SHALL end the Duel as a draw.
12. WHILE the Duel is in progress, THE Matchmaking_Service SHALL display to each player the opponent's current verified Rep count, updating the displayed count within 5 seconds of a change.
13. WHEN a Duel ends, THE KingMoth_App SHALL exclude all Duel Reps from the Tournament pool and the lifetime pool.
14. THE Stat_Converter SHALL derive Duel Fighter_Stats and Energy_Pool only from Camera_Verified Reps of every Supported_Exercise, and SHALL exclude Run_Records, Stamina, Self_Reported data, Rejuvenation, Nutrition_Bonus and Challenge_Bonus.

### Requirement 12: Accounts, Profiles and Privacy

**User Story:** As a player, I want accounts and profiles that protect my data, so that my history and rank follow me across devices safely.

#### Acceptance Criteria

1. WHEN a new player submits a registration with a username and valid credentials, THE KingMoth_App SHALL create an account with a username that is unique under case-insensitive comparison, 3 to 20 characters long, and limited to letters, digits and underscores, and SHALL confirm the account creation to the player within 3 seconds.
2. IF a registration username is already in use under case-insensitive comparison, THEN THE KingMoth_App SHALL reject the registration, SHALL create no account, SHALL keep the other entered registration fields in the form, and SHALL display a message that the name is taken.
3. IF a registration username is shorter than 3 characters, longer than 20 characters, or contains characters other than letters, digits and underscores, THEN THE KingMoth_App SHALL reject the registration, SHALL create no account, and SHALL display a message identifying the violated username rule.
4. WHEN a player signs in on a device, THE KingMoth_App SHALL load the player's Workout_Ledger totals, Ranked_Rating, Tournament enrollments, goals and Campaign progress within 5 seconds.
5. IF loading the Workout_Ledger totals, Ranked_Rating, Tournament enrollments, goals or Campaign progress fails or exceeds 5 seconds during sign-in, THEN THE KingMoth_App SHALL display a message that the profile data could not be loaded, SHALL offer a retry action, and SHALL NOT display zero or default values in place of the unloaded data.
6. WHEN a player confirms an account deletion request, THE KingMoth_App SHALL delete the player's camera-derived data, Run_Records including routes, Hydration_Entries, Food_Log entries and personal account data within 30 days, SHALL sign the player out on all devices within 60 seconds of confirmation, and SHALL display the scheduled deletion completion date to the player.
7. THE KingMoth_App SHALL process workout camera frames on the device, SHALL NOT transmit workout camera frames or body keypoints, and SHALL transmit only Rep records, Run_Records, Hydration_Entries, Food_Log entries, Stage results, keypoint-free summary data and Food_Photos the player explicitly submits to the KingMoth_Server.
8. THE KingMoth_App SHALL store a run route only as part of its Run_Record for run history, and SHALL delete the route when the player deletes that Run_Record.
9. WHEN a player sets the profile time zone, THE KingMoth_App SHALL use that time zone to define every Calendar_Day for that player.
10. WHEN the KingMoth_Server receives a Food_Photo, THE KingMoth_Server SHALL use it only to identify foods for that request and SHALL NOT store the Food_Photo after the response is sent.

### Requirement 13: Online Match and Activity Integrity

**User Story:** As a player, I want online matches and activity records to stay fair, so that fights are decided by skill and real training rather than lag or tampering.

#### Acceptance Criteria

1. WHILE an online Match is in progress, THE Matchmaking_Service SHALL host the authoritative Combat_Engine state.
2. WHILE an online Match is in progress, THE KingMoth_App SHALL send each player input to the Matchmaking_Service and SHALL render the most recent Combat_Engine state returned by the Matchmaking_Service.
3. WHEN the Matchmaking_Service accepts a player input, THE Matchmaking_Service SHALL send the updated Combat_Engine state to both players within 200 milliseconds at the 95th percentile.
4. IF a player's connection drops during an online Match, THEN THE Matchmaking_Service SHALL preserve the Match state and allow that player to reconnect for 30 seconds from the moment the drop is detected.
5. WHEN a disconnected player reconnects within 30 seconds, THE Matchmaking_Service SHALL resume the Match from the preserved Combat_Engine state and SHALL send that state to the reconnected KingMoth_App.
6. IF a disconnected player has not reconnected within 30 seconds, THEN THE Matchmaking_Service SHALL end the Match, award the Match to the opposing player, and notify the opposing player of the result.
7. IF the Matchmaking_Service receives an input that violates the combat table, THEN THE Matchmaking_Service SHALL discard the input, leave the Combat_Engine state unchanged, and send the sending KingMoth_App an indication that the input was rejected.
8. IF the Matchmaking_Service receives client-submitted Fighter_Stats or Energy_Pool values, THEN THE Matchmaking_Service SHALL reject those values, SHALL use the Fighter_Stats and Energy_Pool values derived from the Workout_Ledger, and SHALL leave the Match state unchanged by the rejected values.
9. WHEN the Workout_Ledger receives a Run_Record, THE Workout_Ledger SHALL re-run every run plausibility check on the submitted route and step count, and SHALL store the verification status that the server computes in place of any status the client submitted.
10. IF the Workout_Ledger receives a client-submitted Stamina, Rejuvenation, Nutrition_Bonus or Challenge_Bonus value, THEN THE Workout_Ledger SHALL reject that value and SHALL derive each of them on the server from the stored records.
11. IF the Workout_Ledger receives a Run_Record, Hydration_Entry or Food_Log entry whose unique record identifier matches an already accepted record, THEN THE Workout_Ledger SHALL discard the duplicate, SHALL keep the original record unchanged, and SHALL return a response indicating the record was already accepted.

### Requirement 14: Fitness Dashboard and Navigation

**User Story:** As a fitness user, I want the app to open on my daily fitness overview and work fully without the game, so that I can use KingMoth as my everyday exercise app.

#### Acceptance Criteria

1. WHEN a signed-in player opens the KingMoth_App, THE KingMoth_App SHALL display the Fitness_Dashboard as the first screen.
2. WHILE the Fitness_Dashboard is displayed, THE Fitness_Dashboard SHALL show, for the current Calendar_Day, the verified Reps per Supported_Exercise, the Verified_Run distance, the water intake against the Hydration_Target, the calories and nutrients against the Daily_Nutrient_Goals, the Daily_Challenge status and the current Streak.
3. WHEN a Rep record, Run_Record, Hydration_Entry or Food_Log entry is saved, THE Fitness_Dashboard SHALL reflect it within 5 seconds.
4. THE KingMoth_App SHALL provide the workout library, run tracking, water tracking, food logging and progress history without requiring the player to enter the Games_Section, hatch a Fighter or play any game mode.
5. THE KingMoth_App SHALL provide access to all four game modes from the Games_Section.
6. WHEN a Calendar_Day ends, THE KingMoth_App SHALL increase the Streak by 1 if that Calendar_Day contains Qualifying_Activity, and SHALL reset the Streak to 0 if it does not.
7. WHEN the player sets a daily goal for Reps, run distance, the Hydration_Target or the Daily_Nutrient_Goals, THE KingMoth_App SHALL accept values within the range defined in the configuration for that goal and SHALL save the goal.
8. IF the player enters a goal value outside the range defined in the configuration for that goal, THEN THE KingMoth_App SHALL reject the value, SHALL keep the previous goal, and SHALL display the allowed range.
9. IF the Fitness_Dashboard data fails to load, THEN THE KingMoth_App SHALL display an error message with a retry action and SHALL NOT display zero, default or sample values in place of the unloaded data.
10. WHILE the device is offline, THE Fitness_Dashboard SHALL show the activity recorded on the device and SHALL mark each record that is not yet confirmed by the Workout_Ledger as pending sync.

### Requirement 15: Workout Library, Guided Plans and Daily Challenge

**User Story:** As a fitness user, I want a library of exercises, guided plans and a new challenge each day, so that I don't get bored and keep coming back.

#### Acceptance Criteria

1. THE KingMoth_App SHALL display a workout library listing every Supported_Exercise with its name, target muscle group, instructions, required camera orientation and the stat it builds.
2. WHEN the player selects a Supported_Exercise in the workout library, THE KingMoth_App SHALL start a Workout_Session for that exercise in the AR_Workout_View.
3. WHEN the player starts a Workout_Plan, THE Workout_Tracker SHALL present the plan's exercises in order, SHALL advance to the next exercise when the current exercise's target Rep count or target Hold_Time is reached, and SHALL show the remaining exercises.
4. WHEN the player skips an exercise in a Workout_Plan, THE Workout_Tracker SHALL advance to the next exercise and SHALL count only the Reps already verified for the skipped exercise.
5. WHEN a Calendar_Day starts, THE KingMoth_App SHALL select the Daily_Challenge from the calendar date and the rotation rules in the workout configuration, so that the same date and configuration always produce the same Daily_Challenge.
6. THE KingMoth_App SHALL select Daily_Challenges so that two consecutive Calendar_Days never have the same set of Supported_Exercises.
7. WHEN the player's Camera_Verified Reps or Hold_Time within a Calendar_Day meet every target of that day's Daily_Challenge, THE KingMoth_App SHALL mark the Daily_Challenge complete and SHALL grant the Challenge_Bonus for Mode 2 and Mode 4 for the rest of that Calendar_Day.
8. IF a Calendar_Day ends before every target of its Daily_Challenge is met, THEN THE KingMoth_App SHALL mark that Daily_Challenge incomplete and SHALL grant no Challenge_Bonus for it.
9. IF the workout configuration is missing or invalid, THEN THE KingMoth_App SHALL display an error that the workout library could not be loaded and SHALL NOT display any Workout_Plan or Daily_Challenge.

### Requirement 16: Progress History and Charts

**User Story:** As a fitness user, I want to see my progress over days, weeks and months, so that I can see my consistency and improvement.

#### Acceptance Criteria

1. THE KingMoth_App SHALL display a history of verified Reps per Supported_Exercise, Verified_Run distance, water intake and calories for each Calendar_Day.
2. WHEN the player selects a day, week or month view, THE KingMoth_App SHALL display a chart in which each value equals the sum of the records within that Calendar_Day, ISO week (Monday to Sunday) or calendar month.
3. WHEN the player selects a Calendar_Day in the history, THE KingMoth_App SHALL list that day's individual Workout_Sessions, Run_Records, Hydration_Entries and Food_Log entries.
4. WHEN a period in a chart has no recorded activity, THE KingMoth_App SHALL show a value of 0 for that period and label it as no activity.
5. THE KingMoth_App SHALL label unverified Run_Records as unverified in the history and SHALL exclude them from distance totals.
6. IF the history data fails to load, THEN THE KingMoth_App SHALL display an error message with a retry action and SHALL NOT display zero, default or sample values in place of the unloaded data.

### Requirement 17: Run Tracking and Stamina

**User Story:** As a runner, I want my jogs tracked with GPS and my run challenges to build my fighter's stamina, so that running is rewarded as much as camera workouts.

#### Acceptance Criteria

1. WHEN the player starts a run, THE Run_Tracker SHALL request precise location permission and activity recognition permission if they have not been granted, and on Android 13 or later SHALL request notification permission for the ongoing run notification.
2. IF precise location permission is denied, THEN THE KingMoth_App SHALL NOT start the run, SHALL display a message that location access is required for run tracking, and SHALL offer an action that opens the device permission settings.
3. WHILE a run is active, THE Run_Tracker SHALL display a Google Maps map of the route so far, the distance, the elapsed time, the current pace and the average pace, and SHALL update them within 2 seconds of each new location fix.
4. WHILE a run is active, THE Run_Tracker SHALL continue recording when the screen is off or the KingMoth_App is in the background, and SHALL show an ongoing notification with the elapsed time and distance.
5. WHEN the player ends a run, THE Run_Tracker SHALL save a Run_Record with a unique identifier, start and end times, distance, duration, average pace, step count and route.
6. IF a route segment's speed exceeds the maximum running speed defined in the activity configuration, THEN THE Run_Tracker SHALL exclude that segment from the run distance and SHALL mark the segment as excluded on the route map.
7. IF a location fix is reported as coming from a mock location provider, THEN THE Run_Tracker SHALL mark the Run_Record as unverified and SHALL display a notice that mock locations are not accepted.
8. IF the ratio of step count to distance for a run is outside the range defined in the activity configuration, THEN THE Run_Tracker SHALL mark the Run_Record as unverified and SHALL display the reason.
9. IF no location fix is received for more than 10 seconds during a run, THEN THE Run_Tracker SHALL display a GPS signal lost indicator and SHALL add no distance for the period without fixes.
10. WHEN a Verified_Run is saved, THE Stat_Converter SHALL convert its distance into Stamina at the per-distance rate defined in the conversion table, capped at the Stamina cap and rounded down to a whole number.
11. WHEN the player's Verified_Runs meet every target of a Run_Challenge within its time limit, THE KingMoth_App SHALL mark the Run_Challenge complete and SHALL grant its Challenge_Bonus to Stamina.
12. THE Run_Tracker SHALL submit Run_Records to the Workout_Ledger and SHALL apply the device storage and retry rules of Requirement 3 criteria 5 and 7 to Run_Records.
13. WHERE the player grants Health Connect access, THE KingMoth_App SHALL display the step count read from Health Connect on the Fitness_Dashboard as Self_Reported data, and SHALL NOT use it to derive Stamina or any game stat.
14. IF the map fails to load during a run, THEN THE Run_Tracker SHALL keep recording, SHALL keep showing the distance, elapsed time and pace, and SHALL display an indicator that the map is unavailable.

### Requirement 18: Water Tracking and Rejuvenation

**User Story:** As a player, I want to track my water against a daily target and have my character rejuvenate when I hit it, so that staying hydrated is part of building my fighter.

#### Acceptance Criteria

1. WHEN the player sets a Hydration_Target, THE KingMoth_App SHALL accept a value within the range defined in the activity configuration, in the fluid ounce or milliliter unit that the player selects.
2. WHEN the player logs a water intake amount, THE KingMoth_App SHALL save a Hydration_Entry with a unique identifier, the amount and a timestamp, and SHALL update the Calendar_Day total within 1 second.
3. IF a logged water amount is 0 or less, or exceeds the maximum single entry defined in the activity configuration, THEN THE KingMoth_App SHALL reject the entry and SHALL display the allowed range.
4. WHEN the player edits or deletes a Hydration_Entry from the current Calendar_Day, THE KingMoth_App SHALL update the Calendar_Day total within 1 second.
5. WHERE the player enables water reminders with an interval and active hours, THE KingMoth_App SHALL send a reminder notification at each interval within the active hours until that Calendar_Day's total reaches the Hydration_Target.
6. IF notification permission is denied when the player enables water reminders, THEN THE KingMoth_App SHALL display a message that reminders need notification access, SHALL offer an action that opens the device permission settings, and SHALL keep water tracking available.
7. WHEN a Calendar_Day's water total reaches the Hydration_Target, THE KingMoth_App SHALL mark the target met, SHALL grant Rejuvenation once for the rest of that Calendar_Day, and SHALL play a rejuvenation animation on the Caterpillar_Model.
8. IF an edit or deletion lowers a Calendar_Day's water total below the Hydration_Target, THEN THE KingMoth_App SHALL remove that day's Rejuvenation for every Match and Stage started afterwards.
9. THE KingMoth_App SHALL label every Hydration_Entry as Self_Reported and SHALL NOT apply Hydration_Entries or Rejuvenation to Mode 1 or Mode 3.
10. WHERE the player grants Health Connect access, THE KingMoth_App SHALL import hydration records from Health Connect as Self_Reported Hydration_Entries.

### Requirement 19: Food Log and Nutrition

**User Story:** As a fitness user, I want to scan or search my food and see its calories and nutrients, so that I can eat well and earn my fighter's nutrition bonus.

#### Acceptance Criteria

1. WHEN the player scans a food barcode with the camera, THE KingMoth_App SHALL decode the barcode on the device and SHALL query the Open Food Facts API for the product.
2. WHEN a product is found, THE KingMoth_App SHALL display the product name, serving size, calories, protein, carbohydrates, fat and every other nutrient value that the data source provides.
3. IF Open Food Facts returns no product for a scanned barcode, THEN THE KingMoth_App SHALL display a message that the product was not found and SHALL offer a text search.
4. WHEN the player enters a food text search, THE KingMoth_App SHALL query USDA FoodData Central through the Nutrition_Proxy and SHALL display the matching foods with their calories and nutrients per serving.
5. WHEN the player selects a food, an amount and a meal type, THE KingMoth_App SHALL save a Food_Log entry with a unique identifier, the time, and calories and nutrients scaled to the selected amount.
6. IF the Open Food Facts API or the Nutrition_Proxy fails or does not respond within 10 seconds, THEN THE KingMoth_App SHALL display an error with a retry action, SHALL display no nutrient values for the failed request, and SHALL offer manual entry of a food name, calories, protein, carbohydrates and fat.
7. IF camera permission is denied when the player opens the barcode scanner, THEN THE KingMoth_App SHALL display a message that scanning needs camera access and SHALL offer the text search and manual entry.
8. WHILE the Food_Log is displayed, THE KingMoth_App SHALL show the current Calendar_Day's totals for calories, protein, carbohydrates and fat against the Daily_Nutrient_Goals.
9. WHEN a Calendar_Day's Food_Log totals meet every Daily_Nutrient_Goal within the tolerances defined in the nutrition configuration, THE KingMoth_App SHALL grant the Nutrition_Bonus once for the rest of that Calendar_Day.
10. IF an edit or deletion means the Calendar_Day's Food_Log totals no longer meet the Daily_Nutrient_Goals, THEN THE KingMoth_App SHALL remove that day's Nutrition_Bonus for every Match and Stage started afterwards.
11. THE KingMoth_App SHALL label every Food_Log entry as Self_Reported and SHALL NOT apply Food_Log entries or the Nutrition_Bonus to Mode 1 or Mode 3.
12. WHEN the player takes or selects a Food_Photo, THE KingMoth_App SHALL send it to the Nutrition_Proxy, which SHALL identify each visible food with the Gemini API and SHALL return each food with an estimated amount in grams and its calories and nutrients from USDA FoodData Central.
13. WHEN Food_Photo results are shown, THE KingMoth_App SHALL let the player confirm, edit the amount of, or remove each identified food, and SHALL save a Food_Log entry only for each food the player confirms.
14. IF the Gemini API identifies no food in a Food_Photo, or no identified food matches a USDA FoodData Central entry, THEN THE KingMoth_App SHALL display a message that no food was recognized and SHALL offer the text search and manual entry.
15. IF the Nutrition_Proxy photo request fails or does not respond within 20 seconds, THEN THE KingMoth_App SHALL display an error with a retry action, SHALL display no nutrient values for the failed request, and SHALL offer the text search and manual entry.

### Requirement 20: Mode 4: Campaign

**User Story:** As a player, I want a single-player side-scrolling campaign powered by my everyday activity, so that I have a reason to train every day even when I don't want to fight other people.

#### Acceptance Criteria

1. THE KingMoth_App SHALL present the Campaign as an ordered list of Stages defined in the campaign configuration, each showing whether it is locked, unlocked or completed.
2. WHEN a Calendar_Day contains Qualifying_Activity that meets the Stage unlock requirement in the campaign configuration, and the player has completed the highest unlocked Stage, THE KingMoth_App SHALL unlock the next Stage, and SHALL unlock no more than one Stage per Calendar_Day.
3. WHEN the player starts a Stage, THE Stat_Converter SHALL derive the Fighter_Stats and the Energy_Pool from the current Calendar_Day's Daily_Activity_Pool, with the Energy_Pool cap raised by the amount that the conversion table defines for the Fighter's Stamina.
4. WHEN a Stage ends, THE KingMoth_App SHALL subtract the energy spent in that Stage from the current Calendar_Day's remaining Daily_Activity_Pool energy.
5. WHILE a Stage is in progress, THE Combat_Engine SHALL NOT add energy to the Fighter's Energy_Pool, including energy from activity recorded during the Stage.
6. WHEN the player's Fighter reaches the position of an Enemy_Wave, THE Combat_Engine SHALL spawn that Enemy_Wave and SHALL prevent the Fighter from scrolling past it until every enemy in the wave is defeated.
7. WHEN every Enemy_Wave of a Stage is defeated and the Fighter reaches the Stage end, THE KingMoth_App SHALL mark the Stage completed and SHALL display a Stage summary with the enemies defeated and the energy spent.
8. IF the Fighter's health reaches 0 during a Stage, THEN THE KingMoth_App SHALL end the Stage as failed and SHALL offer a retry that starts with the remaining Daily_Activity_Pool energy.
9. IF the Fighter's Energy_Pool reaches 0 while enemies remain, THEN THE KingMoth_App SHALL display a message that energy is exhausted, SHALL offer to end the Stage as failed, and SHALL direct the player to the workout library or run tracking to earn more energy.
10. WHEN the player pauses a Stage, THE Combat_Engine SHALL stop the simulation and SHALL leave the Fighter's health, Energy_Pool and the enemy states unchanged until the player resumes.
11. WHILE the device is offline, THE KingMoth_App SHALL allow Campaign play using activity verified on the device, and SHALL store Stage results on the device until they are synced to the server.
12. WHEN Campaign results are synced, THE KingMoth_Server SHALL re-derive the Daily_Activity_Pool for each synced Stage from the Workout_Ledger.
13. IF a synced Stage completion relied on activity that the Workout_Ledger rejected, THEN THE KingMoth_Server SHALL revoke that Stage completion and THE KingMoth_App SHALL show the player which Stage was revoked and why.
14. THE Campaign SHALL have no player-versus-player Matches, no Leaderboard and no effect on Ranked_Rating.
