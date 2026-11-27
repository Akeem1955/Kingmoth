# KingMoth: 20-Fighter Art Generation Pack

Generate one fighter at a time. First generate and approve the design sheet. Attach that approved sheet as the identity reference for every sprite strip and portrait. Do not generate all twenty fighters in one image.

## Visual direction

Create original moth-inspired martial artists for a native-resolution 2000s mobile fighting game. Use the Bruce Lee: Iron Fist screenshot only for pixel density, side-view readability and J2ME-era proportions. Do not copy its fighters, costumes, interface, arena or logos.

## Character design-sheet prompt

Replace the bracketed fields with one roster entry below.

```text
Create a finished original character design sheet for KingMoth, a 2D martial-arts fighting game.

Character: [NAME]
Moth inspiration: [MOTH]
Combat archetype: [ARCHETYPE]
Unique ability: [ABILITY]
Design description: [DESIGN]
Palette: [PALETTE]

The fighter is a humanoid moth warrior, not a human wearing a mascot costume. Give the character moth antennae, segmented insect details and wing shapes integrated into a practical martial-arts silhouette. The character must remain readable at roughly 70 pixels tall. Use one unmistakable silhouette, one primary colour, one secondary colour and one bright accent. Keep the hands, feet, head and attack limbs visually separated.

Show the exact same character in front, left-side, back and three-quarter views, plus one fighting stance, a close-up face, wing-open detail, colour swatches and a small depiction of the unique ability. Keep costume, anatomy, markings, antenna shape and colours identical in every view.

Original late-2000s Java/J2ME fighting-game pixel art: sharp hand-placed pixel clusters, limited shading, strong dark outline, high contrast, no anti-aliasing, no smooth vector edges, no painterly texture, no 3D render, no photorealism. Neutral plain background. No text except the character name and colour swatches. No existing franchise characters, logos or copyrighted costume designs.
```

## Animation-strip prompt

Attach the approved design sheet and run this prompt separately for each animation row.

```text
Using the attached approved [NAME] design sheet as a strict identity reference, create one production-ready pixel-art animation strip for a 2D side-view fighting game.

Animation: [ANIMATION]
Frames: exactly [FRAME COUNT], ordered left to right.
Action: [FRAME DESCRIPTION]
Every frame is one 96×96 pixel cell. The strip is exactly [FRAME COUNT] cells wide and one cell high. The fighter faces right in every frame. Maximum standing fighter height is 72 pixels. Keep the body horizontally centred around x=48 and place standing feet on baseline y=88. Keep scale, proportions, outfit, wings, antennae, colours, lighting and outline identical in every frame. Preserve foot contact and believable weight. Show clear anticipation, impact and recovery poses. Do not crop wings, antennae, hands, feet or effects.

Transparent background. Native-resolution hand-authored pixel art with hard pixel edges, no anti-aliasing, blur, interpolation, gradients, ground shadows, labels, borders, grid lines, or duplicated or missing frames. Do not combine frames or draw motion between cells. Output PNG.
```

Generate these strips for every fighter:

| File suffix | Frames | Description |
|---|---:|---|
| `idle` | 4 | Guard stance, subtle breathing and antenna motion, seamless loop. |
| `walk` | 6 | Controlled forward martial-arts walk, seamless loop. |
| `jump` | 6 | Launch, rise, apex, fall and landing. |
| `light` | 5 | Fast basic strike with anticipation, impact and recovery. |
| `heavy` | 7 | Distinct powerful strike with longer anticipation and recovery. |
| `special` | 8 | Roster-specific unique ability with startup, active and recovery. |
| `block` | 2 | Enter a defensive pose and hold it. |
| `hit` | 3 | Small readable recoil without turning around. |
| `knockdown` | 5 | Heavy recoil, fall and grounded final frame. |
| `victory` | 6 | Character-specific celebration ending in a stable pose. |

Name files `fighter_<id>_<suffix>.png`, using lowercase ASCII. Generate only right-facing strips; the renderer mirrors Player 2.

## HUD portrait prompt

```text
Using the attached approved [NAME] design sheet as a strict identity reference, create one finished 64×64 native-resolution pixel-art HUD portrait. Head and upper shoulders, three-quarter view facing right, intense fighting expression, antennae and signature moth markings clearly visible. Strong dark outline, limited J2ME colour palette, hard pixel edges, no anti-aliasing, gradients, text or border, transparent background. Keep the face readable at 40×40 pixels. Output PNG.
```

## Fighter roster

1. **Atlas Vane — Atlas moth, heavy grappler.** `Atlas Guard`: folds giant wings into armour, then releases a close shockwave. Broad red-brown mantle wings, hooked tips, powerful forearms and wrestler wraps. Burnt orange, dark umber and cream.
2. **Lunara — Luna moth, aerial mobility.** `Lunar Drift`: a curving mid-air dash. Long wing tails, light kickboxing wraps and crescent antennae. Jade, moon-white and violet.
3. **Morrow Skullwing — death's-head hawkmoth, counter fighter.** `Death Mark`: absorbs one incoming hit and answers with a skull-pattern pulse. Hood-like thorax fur and compact boxer silhouette. Black, ochre and bone-white.
4. **Mapleflare — rosy maple moth, agile support.** `Maple Mend`: turns a brief defensive stance into a small recovery burst. Rounded wings, fuzzy collar and acrobatic footwear. Rose pink, warm yellow and cream.
5. **Cinder Cecropia — cecropia moth, mid-range striker.** `Cecropia Burst`: launches a short fan-shaped ember wave. Tall kickboxer with banded cape-like wings. Brick red, charcoal, white and orange.
6. **Ash Veil — peppered moth, evasive specialist.** `Peppered Fade`: dissolves into mottled dust for a short invulnerable sidestep. Lean speckled ninja silhouette. Ash grey, black and cold white.
7. **Prism Sundown — Madagascan sunset moth, rushdown.** `Prism Scatter`: a multi-hit dash leaving three coloured afterimages. Angular iridescent wings and dancer stance. Emerald, magenta, cyan and black.
8. **Strix Tiger — garden tiger moth, leaping bruiser.** `Tiger Pounce`: armoured diagonal leap ending in a claw strike. Furry shoulders and spotted wing guards. Orange, black, cream and blue.
9. **Silkwarden — domestic silk moth, trap fighter.** `Silk Bind`: casts a low silk line that briefly holds grounded opponents. Ivory body, monk robes and spool bracers. Ivory, tan and muted gold.
10. **Pale Eidolon — ghost moth, teleport mix-up.** `Ghost Step`: vanishes into pale dust and reappears behind the opponent. Slender spectral wings and long sash. Pearl, pale blue and navy.
11. **Hawkdart — hummingbird hawk-moth, speed fighter.** `Needle Rush`: extremely fast straight dash punch. Streamlined swept wings and runner stance. Olive, rust, cream and red.
12. **Empress Gum — emperor gum moth, super-armour brawler.** `Royal Carapace`: ignores stagger during one slow advancing strike. Large eye-spotted wings and grounded sumo stance. Burgundy, dusty pink, cream and teal.
13. **Polyphemus Rex — polyphemus moth, defensive counter.** `Cyclops Reversal`: a wing-eye flash parries and knocks the attacker away. Eye spots, one-eyed mask motif and karate gi. Tawny brown, purple, black and blue.
14. **Io Volt — Io moth, close-range pressure.** `Io Arc`: electrified wing sweep connecting several nearby hits. Spiky yellow fur and conductive wraps. Lemon yellow, black, cobalt and red.
15. **Snow Leopard — giant leopard moth, space control.** `Frost Dander`: cold dust cloud that briefly slows movement. White fur with black rings and coat-like folded wings. White, black and ice blue.
16. **Crimson Speck — crimson-speckled moth, damage-over-time duelist.** `Scarlet Dust`: palm strike leaves damaging red scales. Narrow fencing stance and pointed antennae. White, crimson and charcoal.
17. **Burnet Nova — six-spot burnet moth, explosive zoner.** `Nova Pollen`: plants a glowing pollen mote that bursts after a delay. Glossy wings with six red spots. Navy-black, scarlet and cyan.
18. **Calyptra Fang — vampire moth, command-grab fighter.** `Night Drain`: close proboscis grab steals part of the damage dealt. Predatory folded wings and curved grappling guards. Bark brown, blood red and dull gold.
19. **Woolly Bastion — woolly bear tiger moth, armoured charger.** `Bristle Roll`: curls into a rolling attack resistant to light strikes. Thick segmented fur and bristled guards. Black, rust orange and warm brown.
20. **Comet Selene — comet moth, technical projectile fighter.** `Comet Halo`: throws a luminous wing-tail disc that returns once. Long-tailed yellow wings and wushu hand forms. Sun yellow, maroon, cream and pale green.

## Separate ability effects

For effects leaving the body, generate a separate transparent strip in 96×96 cells with startup, active/travel and dissipate frames, without the fighter. Effects are needed for Atlas Guard, Death Mark, Maple Mend, Cecropia Burst, Peppered Fade, Prism Scatter, Silk Bind, Ghost Step, Cyclops Reversal, Io Arc, Frost Dander, Scarlet Dust, Nova Pollen, Night Drain and Comet Halo.

## Delivery checklist

For each fighter provide the approved design sheet, ten transparent animation strips, one 64×64 portrait and any listed ability effect strip. Preserve native PNG resolution, anatomy and palette. Do not convert to JPEG.

**Start with Atlas Vane only. Send its design sheet before generating animation strips or the other nineteen fighters.**

## Arena backgrounds

Generate each arena separately with this prompt. Replace `[ARENA]`.

```text
Original 2D fighting-game arena background in late-2000s Java/J2ME pixel-art style, like Bruce Lee: Iron Fist (do not copy it). Side view, no characters, no text, no UI.

Arena: [ARENA]

Exactly 960×720 PNG, drawn on a 4× pixel grid (every art pixel is a crisp 4×4 block, so it downscales cleanly to 240×180). Hard edges, limited palette, no anti-aliasing, blur or gradients.

Layout: the flat walkable floor spans the full width with its front edge at y=640; fighters stand on it. Keep the top 160 px calm and low-detail (HUD sits there). Keep the middle band behind the fighters slightly muted so moth fighters in orange, green, pink, black and red stay readable. Fully opaque, no transparency.
```

Arenas, saved as `arena_<id>.png`:

1. `moonlit_shrine` — mountain temple courtyard at night, full moon, paper lanterns, stone floor.
2. `ember_forge` — volcanic foundry with glowing lava channels and iron beams, dark metal floor.
3. `silk_canopy` — giant forest canopy at dawn, webbed silk bridges, wooden platform floor.
4. `lantern_market` — rooftop of a night market, hanging lanterns and city lights below, tiled roof floor.
5. `ash_dunes` — desert ruins at sunset, broken pillars, cracked sandstone floor.
