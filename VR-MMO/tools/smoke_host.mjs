import WebSocket from "../server/node_modules/ws/wrapper.mjs";

const url = process.env.ARCHAEA_WS ?? "ws://127.0.0.1:8787";
const adminKey = process.env.ARCHAEA_ADMIN_KEY ?? "test-host-key-do-not-use-prod";

function once(ws, type) {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error("timeout waiting for " + type)), 5000);
    ws.on("message", (raw) => {
      const msg = JSON.parse(String(raw));
      if (msg.type === type || (type === "error" && msg.type === "error")) {
        clearTimeout(timer);
        resolve(msg);
      }
    });
  });
}

const ws = new WebSocket(url);
await new Promise((r) => ws.once("open", r));
console.log("open");
const welcome = await once(ws, "welcome");
console.log("rules", welcome.rules);

ws.send(JSON.stringify({ type: "hello", displayName: "SmokeTester" }));
const hello = await once(ws, "hello.ok");
console.log("caps", hello.session.caps);

ws.send(
  JSON.stringify({
    type: "content.propose",
    kind: "item",
    id: "item_starter_blade",
    data: { name: "hijack attempt" },
  })
);
const collide = await once(ws, "error");
console.log("add-only collision", collide.error, collide.message);

ws.send(
  JSON.stringify({
    type: "content.propose",
    kind: "item",
    id: "item_smoke_trinket_01",
    data: { name: "Smoke Trinket", slot: "vanity" },
  })
);
const added = await once(ws, "content.accepted");
console.log("added", added.record.id);

ws.send(
  JSON.stringify({
    type: "admin.unpublish",
    id: "item_smoke_trinket_01",
    reason: "player should not be able to delete",
  })
);
const forbidden = await once(ws, "error");
console.log("player delete blocked", forbidden.message);

const admin = new WebSocket(url);
await new Promise((r) => admin.once("open", r));
admin.send(
  JSON.stringify({
    type: "hello",
    displayName: "Host",
    adminKey,
  })
);
const adminHello = await once(admin, "hello.ok");
console.log("admin caps", adminHello.session.caps);
admin.send(
  JSON.stringify({
    type: "admin.unpublish",
    id: "item_smoke_trinket_01",
    reason: "host cleanup after smoke test",
  })
);
const unpublished = await once(admin, "admin.unpublished");
console.log("host unpublished", unpublished.id);

ws.close();
admin.close();
console.log("SMOKE_OK");
process.exit(0);
