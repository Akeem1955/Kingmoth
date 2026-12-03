# KingMoth: next two Fighters and the app icon

Three self-contained prompts. Paste each one on its own into the image generator. Each prompt already contains every rule and every animation that Fighter needs, so nothing has to be added.

The format matches the art already in the game (Atlas Vane and Lunara): 512×512 cells side by side in one row, the same frame counts, and the same naming. Save every file with the exact file name shown in the prompt.

---

## Prompt 1: Morrow Skullwing

```
Create the complete 2D fighting-game sprite set for one character, "Morrow Skullwing", for the mobile fighting game KingMoth. Return every file below as a separate PNG with exactly the file name, size and frame count given.

CHARACTER
Morrow Skullwing is a humanoid death's-head hawkmoth warrior, a cool and patient counter boxer. Athletic, lean boxer build, standing about 400 px tall in the frame. Moth features: large dark wings folded on the back like a hooded cape, feathery antennae swept back, fuzzy collar of fur at the neck, a pale bone-white skull marking across the chest and thorax (the hawkmoth's famous "death's head"). Hands wrapped like a boxer. Calm, confident face with glowing ochre eyes. Palette: deep black, warm ochre-yellow, bone-white, with small dusky purple shadows. Ochre and black banded abdomen-style trousers. Keep the design, proportions, colors and lighting exactly the same in every frame and every file.

STYLE
High-detail hand-painted 2D fighting-game sprites in the style of modern HD arcade fighters: crisp clean outlines, soft cel shading, strong readable silhouette, lively anticipation and follow-through in every motion, smooth in-between frames so animation plays fluidly at 30 frames per second. Not pixel art, not 3D, no blur, no motion-blur smears that hide the body, no text, no logos, no ground shadow, no background.

FRAME RULES (apply to every animation strip)
- Every frame is a 512×512 cell. Cells sit side by side in a single row, so a strip is (frames × 512) px wide and 512 px tall.
- The character always faces RIGHT. "Right" in an animation name means toward the direction he faces (forward); "left" means backward, away from the opponent.
- Standing: body centered at x = 256 of each cell, feet on y = 470. Crouching: same feet line, body lower. Airborne: feet above the line, following the arc described.
- Same scale in every frame. Fully transparent background. Nothing cropped at any cell edge, including wings, antennae and effects.
- Looping animations must loop seamlessly: the last frame flows into the first.

ANIMATION STRIPS (file name: fighter_morrow_skullwing_<anim>.png)
1. idle: 8 frames. Relaxed boxer guard, gentle breathing and a slow wing flutter, weight shifting from foot to foot. Seamless loop.
2. walk: 10 frames. Walk forward (right) keeping the guard up, light boxer steps. Seamless loop.
3. walk_back: 10 frames. Walk backward (left) while still facing right, cautious guard, wings slightly open for balance. Seamless loop.
4. crouch: 3 frames. Drop from standing into a low crouch with guard up, then hold the crouch on the last frame.
5. crouch_right: 8 frames. Crouch-walk forward (right): stay low, shuffle forward with guard up. Seamless loop.
6. crouch_left: 8 frames. Crouch-walk backward (left) while facing right: stay low, shuffle back with guard up. Seamless loop.
7. jump: 10 frames. Straight vertical jump: crouch, push off, rise, wings open at the apex, fall, land, recover. Body stays centered horizontally.
8. jump_right: 10 frames. Forward diagonal jump (right): crouch, push off forward, tuck and flip forward over the apex with wings spread, come down, land, recover. Show clear forward travel inside the cell (start slightly left of center, land slightly right of center).
9. jump_left: 10 frames. Backward diagonal jump (left) while facing right: push off backward, back-flip arc with wings spread, land, recover. Start slightly right of center, land slightly left of center.
10. dash_right: 6 frames. Quick forward dash: a low burst forward with wings swept back, then plant and recover into guard.
11. dash_left: 6 frames. Quick backstep dash while facing right: a fast hop back with wings flaring, then plant and recover into guard.
12. light: 7 frames. Fast straight jab with the lead hand: wind-up, snap out, full extension, retract to guard.
13. heavy: 10 frames. Powerful low sweeping kick: wind-up, pivot, leg sweeps low and wide, follow-through, recover.
14. special: 14 frames. The special move "Death Mark", a long-range, powerful attack: he sets his stance, draws both fists back while the skull marking on his chest glows ochre, wings spread wide, then thrusts both palms forward and launches a large glowing skull-shaped pulse of ochre and bone-white energy straight ahead. Hold the launch pose for the last frames and settle back into guard. The projectile itself is NOT drawn in this strip (it is the separate effect file); show only the glow and the launch pose.
15. block: 3 frames. Raise a tight high guard with forearms and fold the wings forward as a shield, then hold on the last frame.
16. crouch_block: 3 frames. Low crouching guard with forearms crossed and wings wrapped forward, then hold.
17. hit: 5 frames. Recoil from a hit from the front: head snaps back, wings jolt, stagger, recover.
18. knockdown: 8 frames. Big hit: thrown backward off his feet, land on his back, bounce once, lie still on the last frames.
19. victory: 10 frames. Character win pose: slowly lowers his guard, spreads his wings wide while the skull marking glows, cracks his knuckles and gives a calm nod. Ends on a strong held pose.

ALSO
20. fighter_morrow_skullwing_portrait.png: 256×256, a single image, head and shoulders, three-quarter view facing right, confident expression, skull marking visible, transparent background.
21. effect_death_mark_skull_pulse.png: 8 frames of 640×512 each, so 5120×512 px in one row, transparent background, no character in it. The long-range projectile of "Death Mark", travelling to the right: frame 1 spark of ochre light forming, frames 2–3 a large glowing skull-shaped energy pulse with bone-white core and ochre flame trailing behind, frames 4–6 the pulse flying forward at full size with a crackling trail (it should read as fast and heavy), frames 7–8 a bright impact burst that fades out. Every frame centered vertically, the projectile moving left to right across the cell.

Return all 21 files.
```

---

## Prompt 2: Mapleflare

```
Create the complete 2D fighting-game sprite set for one character, "Mapleflare", for the mobile fighting game KingMoth. Return every file below as a separate PNG with exactly the file name, size and frame count given.

CHARACTER
Mapleflare is a humanoid rosy maple moth fighter, a quick, bright and joyful acrobat. Slim, light, agile build, standing about 400 px tall in the frame. Moth features: soft fluffy body fur, a big round fluffy collar, short feathery antennae, rounded wings in rose pink with warm yellow bands, carried open behind the back like a short cape. Cheerful determined face with bright eyes. Outfit: a fitted rose-pink and warm-yellow fighting suit with cream fur trim, light wrapped shoes. Palette: rose pink, warm sunflower yellow, cream, with soft coral accents. Keep the design, proportions, colors and lighting exactly the same in every frame and every file.

STYLE
High-detail hand-painted 2D fighting-game sprites in the style of modern HD arcade fighters: crisp clean outlines, soft cel shading, strong readable silhouette, springy anticipation and follow-through in every motion, smooth in-between frames so animation plays fluidly at 30 frames per second. Not pixel art, not 3D, no blur, no motion-blur smears that hide the body, no text, no logos, no ground shadow, no background.

FRAME RULES (apply to every animation strip)
- Every frame is a 512×512 cell. Cells sit side by side in a single row, so a strip is (frames × 512) px wide and 512 px tall.
- The character always faces RIGHT. "Right" in an animation name means toward the direction she faces (forward); "left" means backward, away from the opponent.
- Standing: body centered at x = 256 of each cell, feet on y = 470. Crouching: same feet line, body lower. Airborne: feet above the line, following the arc described.
- Same scale in every frame. Fully transparent background. Nothing cropped at any cell edge, including wings, antennae, fur and effects.
- Looping animations must loop seamlessly: the last frame flows into the first.

ANIMATION STRIPS (file name: fighter_mapleflare_<anim>.png)
1. idle: 8 frames. Bouncy light fighting stance on the balls of her feet, fluffy collar and wings gently moving. Seamless loop.
2. walk: 10 frames. Walk forward (right) with springy steps, guard up. Seamless loop.
3. walk_back: 10 frames. Walk backward (left) while still facing right, light and careful, wings slightly open. Seamless loop.
4. crouch: 3 frames. Drop from standing into a low, compact crouch with guard up, then hold the crouch on the last frame.
5. crouch_right: 8 frames. Crouch-walk forward (right): stay low, quick small steps forward, guard up. Seamless loop.
6. crouch_left: 8 frames. Crouch-walk backward (left) while facing right: stay low, quick small steps back, guard up. Seamless loop.
7. jump: 10 frames. Straight vertical jump: crouch, spring up, rise, a little spin with wings open at the apex, fall, land softly, recover. Body stays centered horizontally.
8. jump_right: 10 frames. Forward diagonal jump (right): spring forward, cartwheel-style forward flip over the apex with wings spread, come down, land, recover. Show clear forward travel inside the cell (start slightly left of center, land slightly right of center).
9. jump_left: 10 frames. Backward diagonal jump (left) while facing right: spring backward into a back handspring arc, land, recover. Start slightly right of center, land slightly left of center.
10. dash_right: 6 frames. Quick forward dash: a fast low glide forward with wings swept back and a trail of fluff, then plant and recover into guard.
11. dash_left: 6 frames. Quick backstep while facing right: a fast skip backward with wings flaring, then plant and recover into guard.
12. light: 7 frames. Fast palm strike with the lead hand: wind-up, snap out, full extension, retract to guard.
13. heavy: 10 frames. Powerful spinning low kick: wind-up, spin, the leg sweeps low and wide, follow-through, recover.
14. special: 14 frames. The special move "Maple Tempest", a long-range, powerful attack: she spins once on the spot gathering a swirl of glowing rose and yellow maple petals around her wings, then plants her feet and thrusts both hands forward, firing a long spiralling stream of glowing petals straight ahead. Hold the release pose for the last frames and settle back into guard. The petal stream itself is NOT drawn in this strip (it is the separate effect file); show only the gathering swirl close to her body and the release pose.
15. block: 3 frames. Raise a tight high guard with forearms, the wings curl forward around her as a shield, then hold on the last frame.
16. crouch_block: 3 frames. Low crouching guard with forearms crossed and wings wrapped forward, then hold.
17. hit: 5 frames. Recoil from a hit from the front: head snaps back, fur and wings jolt, stagger, recover.
18. knockdown: 8 frames. Big hit: tumbles backward off her feet, lands on her back, bounces once, lies still on the last frames.
19. victory: 10 frames. Character win pose: a happy spin, wings open wide releasing a little puff of rose and yellow petals, then a playful two-finger salute toward the viewer. Ends on a strong held pose.

ALSO
20. fighter_mapleflare_portrait.png: 256×256, a single image, head and shoulders, three-quarter view facing right, bright confident smile, fluffy collar visible, transparent background.
21. effect_maple_tempest_petal_stream.png: 8 frames of 640×512 each, so 5120×512 px in one row, transparent background, no character in it. The long-range projectile of "Maple Tempest", travelling to the right: frame 1 a small burst of glowing petals forming, frames 2–3 a spiralling cone of rose and yellow petals with a warm glowing core, frames 4–6 the petal stream at full length rushing forward and twisting (it should read as fast and strong), frames 7–8 the petals burst into a bright flash and scatter, fading out. Every frame centered vertically, moving left to right across the cell.

Return all 21 files.
```

---

## Prompt 3: App icon (Atlas Vane)

```
Create the app icon for the mobile fighting and fitness game "KingMoth". Its main character, Atlas Vane, is on the icon. Return every file below as a separate PNG with exactly the file name and size given.

CHARACTER (must match the in-game character exactly)
Atlas Vane is a humanoid atlas moth warrior, a powerful heavy grappler. Broad, strong build. Moth features: huge wings in burnt orange and dark umber with cream and pale eye-spot patterns, folded behind the shoulders like a mighty cape; thick feathery antennae; a fuzzy cream fur collar. Determined, heroic face with bright eyes. Palette: burnt orange, dark umber, cream, with warm gold highlights.

STYLE
High-detail hand-painted 2D illustration matching modern HD arcade fighting games: crisp clean outlines, soft cel shading, strong readable silhouette. Bold and clear even when shown very small on a phone home screen. No text, no letters, no logos, no watermark, no border, no rounded corners drawn in (the phone adds the shape).

COMPOSITION
Atlas Vane from the chest up, three-quarter view facing right, fists raised in a confident fighting guard, wings spread wide behind him so their orange-and-umber pattern frames his head. Strong rim light. The face and fists are the focal point.

FILES
1. ic_launcher_foreground.png: 1024×1024, fully transparent background, the character only. Keep the whole character, including antennae and wing tips that matter, inside the central circle of 660 px diameter (the Android adaptive-icon safe zone); wing tips may extend beyond it and will be cropped by the phone.
2. ic_launcher_background.png: 1024×1024, no character. A warm radial gradient from glowing amber-orange in the center to deep umber at the edges, with a few soft floating ember sparks. Simple, so the character stands out.
3. ic_launcher_full.png: 1024×1024, the foreground character composed on the background as one finished square image with no transparency (used for the Play Store and older phones). The character fills the frame boldly, centered.
4. ic_launcher_monochrome.png: 1024×1024, transparent background, a single flat solid-white silhouette of the same foreground pose (for Android themed icons), same placement as file 1.

Return all 4 files.
```

---

## When the files arrive

Drop each set in its own folder in the repo root, for example `morrow_skullwing`, `mapleflare` and `app_icon`. I will then do the work below.
- **Validate the art:** check every size and frame count, and put the files in place.
- **Make the specials long-range:** change Death Mark and Mapleflare's special to long-range projectile specials with low energy cost in `fighters.json`, and rename Mapleflare's special to Maple Tempest.
- **Add the new movement to the engine and renderer:**
  - walking backward
  - crouch-walking left and right
  - separate jump-left and jump-right poses for diagonal jumps
  - dash poses
  - a crouching block
- **Build the launcher icon:** make it from the icon files at every Android density, adaptive and themed.
