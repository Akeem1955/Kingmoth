# KingMoth HD 2D art prompts

High-detail 2D art drawn at the phone's resolution. These replace the 240×180 pixel art. Save every file as a PNG
with the exact name and size given. Put each batch in its own folder under `spritecharacter/`.

## Prompt 1: five arenas in one request

```text
Create 5 original side-view background arenas for "KingMoth", a 2D martial-arts fighting game with moth-warrior fighters. High-detail hand-painted 2D illustration, crisp clean edges, rich lighting, cinematic depth with 3 to 4 parallax-style layers. Not pixel art, not 3D, no characters, no text, no UI, no logos.

Each arena: exactly 2400×1080 PNG, fully opaque.
Layout for every arena:
- A flat, walkable floor across the full width. Fighters' feet stand at y = 900; the floor's front edge is at y = 1000.
- Keep the top 220 px calm and low-contrast (health bars go there).
- Keep the band between y = 300 and y = 900 slightly darker and less busy than the edges, so the fighters stand out.
- Nothing important within 120 px of the left and right edges (on-screen controls sit there).

Arenas and filenames:
1. arena_moonlit_shrine.png: mountain temple courtyard at night, full moon, paper lanterns, stone floor.
2. arena_ember_forge.png: volcanic foundry, glowing lava channels, iron beams, dark riveted metal floor.
3. arena_silk_canopy.png: giant forest canopy at dawn, mist, silk rope bridges, wooden platform floor.
4. arena_lantern_market.png: night-market rooftop, hanging lanterns, city lights below, tiled roof floor.
5. arena_ash_dunes.png: desert ruins at sunset, broken pillars, cracked sandstone floor.

Return 5 separate PNG files.
```

## Prompt 2: two fighters in one request

Attach both fighters' old design sheets as identity references. Replace the two `[FIGHTER]` blocks with two roster
entries from the list at the end of this file.

```text
Create complete production art for 2 original fighters in "KingMoth", a 2D side-view martial-arts fighting game. Use each attached design sheet as a strict identity reference: same anatomy, wings, antennae, markings and palette.

FIGHTER 1: [id, name, moth, archetype, special move and what it does, palette]
FIGHTER 2: [id, name, moth, archetype, special move and what it does, palette]

Style: high-detail hand-painted 2D fighting-game sprites, crisp clean outlines, soft cel shading, strong readable silhouettes. Not pixel art, not 3D, no blur, no text, no shadows on the ground.

Animation strips. Every frame is a 512×512 cell. Cells sit side by side in one row, so a strip is (frames × 512) wide and 512 tall. In every frame the fighter faces right, stands centered at x = 256, and has feet on y = 470 (except while airborne). Standing height is about 400 px. Same scale, design and lighting in every frame. Transparent background. Nothing cropped.

Strips per fighter (filename fighter_<id>_<anim>.png):
- idle: 4 frames, breathing guard, seamless loop
- walk: 6 frames, forward walk keeping guard, seamless loop
- crouch: 2 frames, lower into a crouch and hold
- jump: 6 frames, crouch, take off, rise, apex, fall, land
- light: 5 frames, fast punch
- heavy: 7 frames, powerful kick
- special: 8 frames, the special move
- block: 2 frames, raise guard and hold
- hit: 3 frames, recoil from a hit from the front
- knockdown: 5 frames, fall backward and lie still
- victory: 6 frames, character-specific win pose

Also per fighter:
- fighter_<id>_portrait.png: 256×256, head and shoulders, three-quarter view facing right, transparent background.
- If the special throws or releases energy: effect_<special_id>.png, 6 frames of 640×512, transparent, no fighter, showing start, travel or impact, and fade-out.

Return every file as a separate PNG, 24 or 25 files in total.
```

## Roster

| id | Name | Moth | Archetype | Special: what it does | Palette |
|---|---|---|---|---|---|
| atlas_vane | Atlas Vane | Atlas moth | Heavy grappler | Atlas Guard: wings fold into armour, then a close shockwave bursts out (effect: atlas_guard_shockwave) | Burnt orange, dark umber, cream |
| lunara | Lunara | Luna moth | Aerial mobility | Lunar Drift: curving dash at the opponent (no effect file) | Jade, moon-white, violet |
| morrow_skullwing | Morrow Skullwing | Death's-head hawkmoth | Counter boxer | Death Mark: absorbs a hit, answers with a skull pulse (effect: death_mark_skull_pulse) | Black, ochre, bone-white |
| mapleflare | Mapleflare | Rosy maple moth | Agile support | Maple Mend: guard stance that releases a healing burst (effect: maple_mend_recovery_burst) | Rose pink, warm yellow, cream |
| cinder_cecropia | Cinder Cecropia | Cecropia moth | Mid-range kickboxer | Cecropia Burst: fan of embers thrown forward (effect: cecropia_burst_ember_fan) | Brick red, charcoal, white, orange |

Generate them in pairs: Atlas Vane with Lunara, then Morrow Skullwing with Mapleflare, then Cinder Cecropia with the
next new fighter.
