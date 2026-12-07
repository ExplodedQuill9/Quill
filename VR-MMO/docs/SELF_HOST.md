# Self-host the foundation (your machine + cheap domain)

You do **not** need a big cloud bill to start. Host on your PC/home server, point a ~$10–20/year domain at it, grow players, then chase sponsorships and **non-repayable** development grants once you have proof.

## Your hardware path (home fiber is fine)

Foundation host does **not** need a datacenter:

| Stage | What you need |
| --- | --- |
| Dev / friends | Ryzen 5 class CPU, **16GB RAM OK**, add a decent GPU for PCVR (Beyond / Index). Quest clients do most rendering on-headset. |
| Home official host | Your fiber uplink + always-on PC or mini PC running Docker/`npm start`. Domain ~$10–20/yr. |
| ~hundreds–1k concurrent interest | Sponsorships / grants → better GPU/RAM or a cheap VPS; still can stay on home fiber if routing/DDoS is handled (Cloudflare Tunnel helps). |
| Later | Private rack or cloud — same server binary. Linus-style “move the house to a colo” is optional, not required to start. |

Upscale **as people play**. Ship thin; grow iron when the player base proves it.

## Phase 0 — your machine

1. Install Node 20+ and Godot 4.3+.
2. In `server/`:

```bash
cp ../.env.example .env
# edit ARCHAEA_ADMIN_KEY — long random string, never commit
npm install
npm run dev
```

3. Open `client/project.godot` in Godot. Set server URL to `ws://127.0.0.1:8787` for local play.
4. Quest / friends on your LAN: use your machine’s LAN IP (`ws://192.168.x.x:8787`).
5. Keep the host OS locked down: no content pack gets shell/FS access (enforced by design).

Docker alternative:

```bash
export ARCHAEA_ADMIN_KEY="$(openssl rand -hex 32)"
docker compose up --build
```

## Phase 1 — domain (~$20/year)

1. Buy a domain (Namecheap, Cloudflare, Porkbun, etc.).
2. Point an `A` / `AAAA` record at your public IP (or a cheap VPS later).
3. Put HTTPS/WSS in front with Caddy or Cloudflare Tunnel (recommended — no open router ports):

```bash
# Cloudflare Tunnel example mindset:
# public wss://play.yourdomain.tld → localhost:8787
```

4. Set client default / config:

```bash
ARCHAEA_PUBLIC_WS=wss://play.yourdomain.tld
ARCHAEA_PUBLIC_NAME=Archaea Online
```

See `.env.example`.

## Phase 2 — when the player base grows

| Need | Option |
| --- | --- |
| Always-on without home PC | $5–12/mo VPS |
| Sponsors | Discord perks, cosmetic-only shop later (never pay-to-win at foundation) |
| Grants | Document playtests, open commits, community letters — apply to VR/open-source/game funds that **do not require payback** |
| Paid systems | Optional cosmetics / supporter tiers once ethics + host rules are clear |

Grants and sponsorships are a **later** lever. The foundation’s job is to be real enough that those applications have evidence.

## What stays true at every phase

- Contributors **add** to the existence space.
- Only **you** (host) remove/override if something is bad.
- Nobody touches your host system through packs or the game protocol.
