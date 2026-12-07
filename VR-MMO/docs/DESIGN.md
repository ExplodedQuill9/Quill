# Design spine

## Fantasy

Anime-forward VR MMO (Sword Art Online look & floor fantasy). You wake in **Town of First Light** — floor one of a larger world. Play mixes **SAO floor progression** with **Elder Scrolls Online / Skyrim-shaped** adventure: quests, exploration, skills, places that feel handcrafted. Avatars aim at Ready Player One freedom: be nearly anything within the modular form system.

**Feel:** when your blade connects, Quest and Index controllers rumble (OpenXR haptics). Visual target is cel-shaded / anime-readable silhouettes, not photoreal.

## Pillars

1. **Story before lobby** — first session completes a real arc.
2. **Be anyone** — deep customization anytime (mirror / menu), not only at create.
3. **Shared world** — progress persists on the host you trust.
4. **Community adds** — packs expand the existence space; host curates removals.
5. **Quest + PCVR** — one content pipeline, two device classes.

## Starter loop (v0)

1. Link-in / character create (full customizer).
2. Spawn First Light plaza; meet **Keeper Nyra**.
3. Quest *First Edge*: claim a starter weapon, learn move/attack/grab.
4. Clear the **Practice Hollow** (small combat space).
5. Return; unlock open customization + social plaza + contributor billboard.

## Avatar (“be anything”)

Not one body with hats — a **form graph**:

- **Forms**: humanoid_anime, beastkin, construct, spirit, diminutive, towering, winged, serpentine_upper, …
- **Slots**: head, face, hair/crest, ears, horns, eyes, torso, arms, hands, legs, feet, tail, wings, aura, overlay
- **Morphs**: height, build, snout, digitigrade, etc. (0–1 sliders per form)
- **Channels**: primary, secondary, accent, emission, pattern
- **Gear layers**: outfit, armor, weapon attach, back slot, vanity

Saved server-side; reopen customizer anytime in safe zones.

## ESO-shaped systems (hooks in v0, depth later)

- Quest journal + flags
- Inventory / equipment
- Skill lines (placeholder XP)
- Zones + discovery
- Parties (next)

## Platforms

OpenXR everywhere. Quest uses mobile renderer / lower shadows; PCVR uses higher tier. Input: controllers + (later) hand tracking where available.
