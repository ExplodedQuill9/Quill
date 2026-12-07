import http from "node:http";
import { WebSocketServer, WebSocket } from "ws";
import {
  createAdminSession,
  createPlayerSession,
  getSession,
  mintDevSecret,
  requireCap,
  type Session,
} from "./auth.js";
import { ExistenceSpace, ExistenceSpaceError } from "./existence.js";
import {
  getOrCreatePlayer,
  grantItem,
  listOnline,
  setQuestFlag,
  updateAppearance,
} from "./players.js";
import { ClientMessage } from "./protocol.js";

const PORT = Number(process.env.PORT ?? 8787);

if (!process.env.ARCHAEA_ADMIN_KEY) {
  const generated = mintDevSecret();
  process.env.ARCHAEA_ADMIN_KEY = generated;
  console.warn(
    "[archaea] ARCHAEA_ADMIN_KEY was unset — generated a dev key (host only):"
  );
  console.warn(`  ARCHAEA_ADMIN_KEY=${generated}`);
  console.warn("  Set this in production. Never ship it in the client build.");
}

const existence = new ExistenceSpace();
await existence.init();

type Client = { ws: WebSocket; session?: Session };

const clients = new Set<Client>();

function send(ws: WebSocket, payload: unknown) {
  if (ws.readyState === WebSocket.OPEN) {
    ws.send(JSON.stringify(payload));
  }
}

function broadcast(payload: unknown, except?: WebSocket) {
  for (const c of clients) {
    if (c.ws !== except) send(c.ws, payload);
  }
}

function snapshot() {
  return {
    type: "world.snapshot",
    manifestHash: existence.manifestHash(),
    existence: existence.list(),
    players: listOnline(),
    story: {
      starterZone: "zone_first_light",
      starterQuest: "quest_first_edge",
    },
  };
}

const server = http.createServer((req, res) => {
  if (req.url === "/health") {
    res.writeHead(200, { "content-type": "application/json" });
    res.end(
      JSON.stringify({
        ok: true,
        name: "archaea-online",
        addOnly: existence.addOnly,
        manifestHash: existence.manifestHash(),
        records: existence.list().length,
      })
    );
    return;
  }
  res.writeHead(200, { "content-type": "text/plain" });
  res.end(
    "Archaea Online host — WebSocket on same port. Existence space is add-only for non-hosts.\n"
  );
});

const wss = new WebSocketServer({ server });

wss.on("connection", (ws) => {
  const client: Client = { ws };
  clients.add(client);
  send(ws, {
    type: "welcome",
    rules: {
      addOnly: true,
      hostDeletesOnly: true,
      noHostFsAccess: true,
      platforms: ["quest", "pcvr"],
    },
  });

  ws.on("message", async (raw) => {
    let msg: ClientMessage;
    try {
      msg = ClientMessage.parse(JSON.parse(String(raw)));
    } catch {
      send(ws, { type: "error", error: "invalid_message" });
      return;
    }

    try {
      if (msg.type === "ping") {
        send(ws, { type: "pong" });
        return;
      }

      if (msg.type === "hello") {
        client.session = msg.adminKey
          ? createAdminSession(msg.adminKey)
          : createPlayerSession(msg.displayName);
        const player = getOrCreatePlayer(client.session);
        send(ws, {
          type: "hello.ok",
          session: {
            token: client.session.token,
            accountId: client.session.accountId,
            caps: client.session.caps,
            displayName: client.session.displayName,
          },
          player,
        });
        send(ws, snapshot());
        broadcast(
          {
            type: "player.joined",
            accountId: player.accountId,
            appearance: player.appearance,
          },
          ws
        );
        return;
      }

      if (!client.session) {
        send(ws, { type: "error", error: "auth_required" });
        return;
      }
      const session = client.session;

      switch (msg.type) {
        case "avatar.save": {
          requireCap(session, "world.play");
          const player = updateAppearance(session.accountId, msg.appearance);
          send(ws, { type: "avatar.saved", appearance: player.appearance });
          broadcast(
            {
              type: "player.appearance",
              accountId: session.accountId,
              appearance: player.appearance,
            },
            ws
          );
          break;
        }
        case "quest.event": {
          requireCap(session, "world.play");
          if (msg.questId === "quest_first_edge") {
            if (msg.event === "talk_nyra") {
              setQuestFlag(session.accountId, "met_nyra");
            }
            if (msg.event === "claim_blade") {
              grantItem(session.accountId, "item_starter_blade");
              setQuestFlag(session.accountId, "has_starter_blade");
            }
            if (msg.event === "clear_hollow") {
              setQuestFlag(session.accountId, "cleared_hollow");
              setQuestFlag(session.accountId, "quest_first_edge_done");
            }
          }
          send(ws, {
            type: "quest.update",
            player: getOrCreatePlayer(session),
          });
          break;
        }
        case "content.propose": {
          // Add-only. Colliding ids are rejected. No host FS. No deletes.
          requireCap(session, "world.add");
          const record = existence.add(
            {
              id: msg.id,
              kind: msg.kind,
              packId: "runtime_propose",
              owner: session.accountId,
              data: { ...msg.data, id: msg.id, kind: msg.kind },
            },
            session.accountId
          );
          await existence.persist();
          send(ws, { type: "content.accepted", record });
          broadcast({ type: "existence.added", record });
          break;
        }
        case "admin.unpublish": {
          requireCap(session, "world.delete");
          existence.unpublish(msg.id, session.accountId, msg.reason);
          await existence.persist();
          send(ws, { type: "admin.unpublished", id: msg.id });
          broadcast({ type: "existence.unpublished", id: msg.id });
          break;
        }
        case "admin.override": {
          requireCap(session, "world.override");
          const record = existence.override(
            {
              id: msg.id,
              kind: msg.kind,
              packId: "host_override",
              owner: session.accountId,
              data: { ...msg.data, id: msg.id, kind: msg.kind },
            },
            session.accountId,
            msg.reason
          );
          await existence.persist();
          send(ws, { type: "admin.overridden", record });
          broadcast({ type: "existence.overridden", record });
          break;
        }
        case "move": {
          requireCap(session, "world.play");
          const player = getOrCreatePlayer(session);
          player.position = msg.position;
          broadcast(
            {
              type: "player.move",
              accountId: session.accountId,
              position: msg.position,
            },
            ws
          );
          break;
        }
      }
    } catch (err) {
      if (err instanceof ExistenceSpaceError) {
        send(ws, {
          type: "error",
          error: err.code,
          message: err.message,
        });
        return;
      }
      send(ws, {
        type: "error",
        error: "server",
        message: err instanceof Error ? err.message : "unknown",
      });
    }
  });

  ws.on("close", () => {
    const id = client.session?.accountId;
    clients.delete(client);
    if (id) broadcast({ type: "player.left", accountId: id });
  });
});

server.listen(PORT, () => {
  console.log(`[archaea] host listening on :${PORT}`);
  console.log(
    `[archaea] existence records: ${existence.list().length} (add-only=${existence.addOnly})`
  );
  console.log(
    "[archaea] contributors can ADD; only host caps can override/delete; packs cannot touch host FS"
  );
});

// silence unused in typecheck paths
void getSession;
