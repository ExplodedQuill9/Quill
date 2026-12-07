import { createHmac, randomBytes, timingSafeEqual } from "node:crypto";
import { nanoid } from "nanoid";

export type Capability =
  | "world.play"
  | "world.add"
  | "world.override"
  | "world.delete"
  | "host.admin";

export interface Session {
  token: string;
  accountId: string;
  displayName: string;
  caps: Capability[];
  createdAt: number;
}

const sessions = new Map<string, Session>();

function adminKey(): string {
  return process.env.ARCHAEA_ADMIN_KEY ?? "";
}

export function isAdminKey(candidate: string): boolean {
  const key = adminKey();
  if (!key || !candidate) return false;
  const a = Buffer.from(key);
  const b = Buffer.from(candidate);
  if (a.length !== b.length) return false;
  return timingSafeEqual(a, b);
}

/** Player/contributor sessions: play + add. Never override/delete. */
export function createPlayerSession(displayName: string): Session {
  const session: Session = {
    token: nanoid(32),
    accountId: nanoid(16),
    displayName: displayName.slice(0, 32) || "Wanderer",
    caps: ["world.play", "world.add"],
    createdAt: Date.now(),
  };
  sessions.set(session.token, session);
  return session;
}

/** Host operator session — only via admin key on the machine you host. */
export function createAdminSession(adminKeyCandidate: string): Session {
  if (!isAdminKey(adminKeyCandidate)) {
    throw new Error("Invalid admin key");
  }
  const session: Session = {
    token: nanoid(32),
    accountId: "host-operator",
    displayName: "Host",
    caps: [
      "world.play",
      "world.add",
      "world.override",
      "world.delete",
      "host.admin",
    ],
    createdAt: Date.now(),
  };
  sessions.set(session.token, session);
  return session;
}

export function getSession(token: string | undefined): Session | undefined {
  if (!token) return undefined;
  return sessions.get(token);
}

export function requireCap(session: Session, cap: Capability) {
  if (!session.caps.includes(cap)) {
    throw new Error(`Missing capability: ${cap}`);
  }
}

/** Soft identity cookie for reconnect demos (not full OAuth — v0). */
export function signAccountHint(accountId: string): string {
  const secret = adminKey() || "dev-only-change-me";
  const body = Buffer.from(accountId).toString("base64url");
  const sig = createHmac("sha256", secret).update(body).digest("base64url");
  return `${body}.${sig}`;
}

export function mintDevSecret(): string {
  return randomBytes(32).toString("hex");
}
