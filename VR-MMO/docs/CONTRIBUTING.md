# Contributing to Archaea Online

Thanks for helping build the world. This project is open so humans and coding agents can extend it — under the host’s existence-space rules.

## What you can add

- Avatar parts / forms / color presets (`content/packs/<yours>/avatars/`)
- Items & gear (`.../items/`)
- Quests & dialogue (`.../quests/`, `.../npcs/`)
- Zone pieces & encounters (`.../zones/`)
- Docs, bug fixes, client/server improvements via PR

## What you cannot do on the official host

- Overwrite or delete an id that already exists
- Take ownership of someone else’s content
- Ship pack code that touches the host OS, secrets, or shell
- Bypass the acceptance queue

Only the **host operator** can override or remove existing things (e.g. if something is bad).

See [HOSTING.md](HOSTING.md).

## Pack format (add-only)

1. Create `content/packs/<pack_id>/pack.json`:

```json
{
  "id": "cool_blades",
  "name": "Cool Blades",
  "version": "1.0.0",
  "authors": ["you"],
  "adds": ["items/katana_01.json"],
  "requires": ["core"]
}
```

2. Every asset file needs a **globally unique** `id`. If `katana_01` already exists, pick `katana_01_cool` — do not replace.
3. Open a PR. The host accepts into the live registry when ready.

## Agent-friendly layout

Stable paths and JSON schemas live under `content/packs/core/schemas/`. Point an agent at:

- `docs/DESIGN.md` — fantasy & systems
- `docs/HOSTING.md` — hard rules
- `content/packs/core/schemas/*.schema.json` — shapes to validate

## Code PRs

- Godot 4.3 GDScript for `client/`
- Node/TypeScript for `server/`
- Keep gameplay mutations server-side
- No secrets in the repo
