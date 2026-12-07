# Hosting & existence-space rules

You host the official world. Contributors and players **add**. Only **you** (the operator) can remove or override what already exists — and nobody gets a shell on your machine.

## The three locks

### 1. Host system is untouchable

- The game server runs in a process/container you control.
- Content packs are **data** (JSON / assets), never arbitrary host code with filesystem or shell access.
- Packs cannot read your OS, env secrets, other users’ files, or Docker socket.
- Network egress from pack logic is denied; only the server process talks to the DB and clients.
- Admin capability requires `ARCHAEA_ADMIN_KEY` (or rotated keys) that never ships inside the public client.

### 2. Existence space is add-only for everyone else

The **existence space** is everything already accepted into the live world: avatar parts, items, NPCs, quests, places, props, player-placed objects (when enabled).

| Action | Players | Contributors (PR / pack submit) | Host operator (you) |
| --- | --- | --- | --- |
| Add new content with a **new id** | If systems allow (e.g. placements) | Yes | Yes |
| Change / overwrite an **existing id** | No | No | Yes |
| Delete / unpublish existing content | No | No | Yes |
| Take / steal / reassign ownership of someone else’s submission | No | No | Yes (moderation only) |
| Ban accounts / revoke packs | No | No | Yes |

**Rule of thumb:** if it already exists in the world, strangers can only put *new* things beside it — never replace it, never delete it, never claim it.

### 3. Only you remove bad things

If a contribution is toxic, broken, or stolen art:

1. You (or delegated mods with admin capability) **unpublish / delete / ban**.
2. The audit log records who removed what and why.
3. Contributors cannot vote-delete or force-overwrite official or peer content on your host.

## How the server enforces this

1. **Server authority** — clients suggest; the server commits. Inventory, quests, placements, and pack acceptance are never trusted from the headset alone.
2. **Content registry** — every entity has a stable `id`, `owner`, `created_at`, `pack_id`. New submits must use unused ids (`add_only`).
3. **Acceptance queue** — community packs land in `pending/` until you accept them into `content/packs/` on the live host (or auto-accept under rules you set).
4. **Signed official index** — your server publishes a manifest of accepted ids. Mismatched clients can play, but cannot mutate official ids.
5. **Capability tokens** — `world.add` vs `world.override` vs `world.delete` vs `host.admin`. Default contributor role has **add only**.

## Operator checklist

```bash
export ARCHAEA_ADMIN_KEY="$(openssl rand -hex 32)"
export ARCHAEA_ADD_ONLY=1          # refuse id collisions
export ARCHAEA_ALLOW_PACK_CODE=0   # data packs only (recommended)
docker compose up --build
```

Keep `ARCHAEA_ADMIN_KEY` on the host only. Rotate if leaked. Give mods scoped keys, not your master key.

## What forks can do

Forks may run other servers with other rules. They **cannot**:

- Attach to your process or disk
- Rewrite your accepted existence space from outside
- Use your admin key (they don’t have it)

Your world remains yours.
