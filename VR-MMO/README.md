# Archaea Online

**Open, story-first VR MMO foundation** — Sword Art Online energy at the start, Elder Scrolls Online–style depth as the world grows, Ready Player One–level avatar freedom. Built for **Meta Quest** and **PCVR** (SteamVR / OpenXR, including Bigscreen Beyond).

This is a **community project**: the code is open so contributors and coding agents can add zones, gear, quests, and avatar parts. **Your hosted official server stays under your control** — forks cannot take over your live world, economy, or bans.

> Working title. Rename anytime. Not affiliated with SAO, ESO, Ready Player One, or any studio.

## What ships in this foundation

| Pillar | What you get |
| --- | --- |
| **VR client** | Godot 4.3 + OpenXR → Quest standalone *and* PCVR |
| **Be anything** | Data-driven avatar forms, morphs, parts, colors, gear — editable anytime |
| **Story at launch** | SAO-flavored starter arc in *Town of First Light* |
| **ESO-shaped systems** | Quests, inventory, skills hooks, zone progression |
| **Online** | Authoritative Node server, accounts, saved progress |
| **Contributors** | Content packs under `content/packs/` — PRs welcome |
| **Host lock** | Server authority, admin capability keys, signed official packs |

## Quick start

### Requirements

- [Godot 4.3+](https://godotengine.org/) (OpenXR enabled)
- Node.js 20+
- For Quest: Meta Quest developer mode + Godot Android export
- For PCVR: SteamVR or any OpenXR runtime

### Run the official-style stack locally

```bash
# 1) World server (you host this in production)
cd server && npm install && npm run dev

# 2) Open the Godot project
#    Godot → Import → client/project.godot → Run (F5)
#    Or headless check:
godot --path client --headless --quit-after 1
```

Docker (VPS-friendly):

```bash
docker compose up --build
```

Default server: `ws://127.0.0.1:8787`  
Set `ARCHAEA_ADMIN_KEY` before going public. See [docs/HOSTING.md](docs/HOSTING.md).

**Self-host on your PC + ~$20/year domain** is enough to launch. Grow players, then sponsors / non-repayable development grants. Step-by-step: [docs/SELF_HOST.md](docs/SELF_HOST.md).

### Existence-space rules (non-negotiable)

- Contributors and players may **add** new content (new ids only).
- They **cannot** overwrite, delete, or take what already exists.
- **Only you** (host operator) can remove or override if something is bad.
- Content packs are data — they **cannot** touch your host OS or secrets.

## Platforms

- **Quest 2 / 3 / 3S / Pro** — Android OpenXR export (Meta XR)
- **PCVR** — SteamVR / OpenXR (Index, Beyond, Vive, etc.)
- Same project, same content packs; graphics quality scales per platform.

## Repo map

```
client/          Godot VR game (OpenXR)
server/          Authoritative multiplayer + persistence
content/packs/   Community-addable quests, items, avatar parts, zones
docs/            Design, hosting safeguards, contributor guide
docker-compose   One-command host stack
```

## Why this exists

VR still isn’t “everyone,” so studios skip the hard combo: **real story + deep customization + online persistence + open contribution + one trusted host**. Archaea Online is the spine for that — small enough to ship, structured enough that Archaea (and anyone else) can grow it into the world people have been waiting for.

## License

Apache-2.0 for code and content schemas.  
**“Archaea Online” official network marks and live economy stay with the host operator** — see [docs/HOSTING.md](docs/HOSTING.md) and [TRADEMARK.md](TRADEMARK.md).
