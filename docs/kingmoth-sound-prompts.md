# KingMoth sound prompts

Prompts for generating the game's sound effects and music with an audio generator (Gemini's audio and music tools or any other). Generate each sound as its own file, then drop all files into one folder and tell me. I will trim, normalize, convert to `.ogg`, add them to the app and wire them into the fight and the menus.

## Style for every prompt

Start every prompt with this line so the set sounds like one game:

> Retro 16-bit arcade fighting game sound effect, punchy and clean, dry with no reverb tail, no music, no voice, mono, 44.1 kHz.

Ask for the duration shown. Short and dry matters most: long tails sound bad when sounds repeat quickly.

## Fight sound effects

| File name | Length | Prompt (after the style line) |
|---|---|---|
| `punch_hit.wav` | 0.25 s | A light punch landing on a body: a short, snappy thump with a bright slap on top. |
| `kick_hit.wav` | 0.35 s | A heavy kick landing: a deep, solid thud with a short crack, heavier than the punch. |
| `special_hit.wav` | 0.6 s | A powerful special move connecting: a big impact with a rising energy zap and a short low boom. |
| `whiff.wav` | 0.25 s | A fast whoosh of a fist or foot cutting through the air and missing. |
| `block.wav` | 0.3 s | A hit stopped by a guard: a sharp metallic clang with a short muffled thud, no pain. |
| `dash.wav` | 0.3 s | A quick dash: a fast airy whoosh with a tiny scuff at the start. |
| `jump.wav` | 0.25 s | A light jump: a short upward airy hop, slightly rising in pitch. |
| `land.wav` | 0.2 s | Feet landing on a floor after a jump: a soft, short thump. |
| `special_charge.wav` | 0.5 s | A special move starting up: a quick rising energy whine that ends sharply. |
| `no_energy.wav` | 0.3 s | A denied action: a dull, low double buzz, like a game saying "not allowed". |
| `ko.wav` | 1.2 s | A knockout: one huge impact, a dramatic downward sweep and a short rumble fading out. |
| `round_bell.wav` | 1.0 s | A boxing ring bell: a single clear strike with a short natural ring-out. |

## Round and result stingers

| File name | Length | Prompt (after the style line) |
|---|---|---|
| `round_start.wav` | 1.0 s | A short, energetic "get ready" rising arpeggio that ends on a confident hit. |
| `win.wav` | 2.5 s | A triumphant victory fanfare in 16-bit style, bright and happy, ends cleanly. |
| `lose.wav` | 2.0 s | A defeat jingle in 16-bit style, a slow descending phrase, sad but not harsh. |
| `draw.wav` | 1.5 s | A neutral, unresolved two-note phrase in 16-bit style that ends on a question. |

## Menus and the app

| File name | Length | Prompt (after the style line) |
|---|---|---|
| `ui_tap.wav` | 0.1 s | A soft, short button tap click. |
| `ui_confirm.wav` | 0.3 s | A bright two-note rising confirmation chime. |
| `ui_back.wav` | 0.2 s | A soft two-note falling "back" blip. |
| `ui_select.wav` | 0.2 s | A crisp, light tick for moving across a list or choosing a Fighter. |
| `fight_button.wav` | 0.8 s | A big "FIGHT" start press: a rising power-up sweep ending in a strong hit. |
| `rep_counted.wav` | 0.2 s | A satisfying short "ding" for counting one exercise Rep. |
| `level_up.wav` | 1.0 s | A short, happy rising chime for reaching a goal or unlocking something. |

## Music (loops)

Ask for a seamless loop, no fade-in or fade-out, 60 to 90 seconds.

| File name | Prompt |
|---|---|
| `music_menu.ogg` | Upbeat, confident 16-bit chiptune menu theme, 100 BPM, bright lead melody over a steady beat, motivating, seamless loop. |
| `music_fight.ogg` | Fast, intense 16-bit chiptune fighting theme, 150 BPM, driving bass, punchy drums, aggressive lead melody, seamless loop. |
| `music_final_round.ogg` | A tenser, faster and darker version of a chiptune fighting theme, 165 BPM, urgent arpeggios, seamless loop. |
| `music_workout.ogg` | Energetic but steady chiptune workout music, 130 BPM, rhythmic and motivating, not distracting, seamless loop. |

## Fighter voice lines (optional)

Text-to-speech or voice generation. One short line each, strong announcer voice, dry, no music.

| File name | Line |
|---|---|
| `voice_round_1.wav` | "Round one!" |
| `voice_round_2.wav` | "Round two!" |
| `voice_final_round.wav` | "Final round!" |
| `voice_fight.wav` | "Fight!" |
| `voice_ko.wav` | "K.O.!" |
| `voice_you_win.wav` | "You win!" |
| `voice_sudden_death.wav` | "Sudden death!" |

## What I need back

- One folder with the files named exactly as in the tables.
- WAV for sound effects and stingers, OGG or MP3 for music.
- A line saying which tool generated them and its terms of use (commercial use allowed or not), so I can record it in the app's licence notes. The project does not ship any sound without its source written down.
