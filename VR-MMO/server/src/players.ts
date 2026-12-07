import type { Session } from "./auth.js";

export interface AvatarAppearance {
  formId: string;
  displayName: string;
  morphs: Record<string, number>;
  colors: Record<string, string>;
  parts: Record<string, string>;
  gear: Record<string, string>;
  scale: number;
}

export interface PlayerState {
  accountId: string;
  appearance: AvatarAppearance;
  zoneId: string;
  position: { x: number; y: number; z: number };
  questFlags: Record<string, boolean>;
  inventory: string[];
  skills: Record<string, number>;
}

const DEFAULT_APPEARANCE = (): AvatarAppearance => ({
  formId: "humanoid_anime",
  displayName: "Wanderer",
  morphs: {
    height: 0.5,
    build: 0.45,
    face_soft: 0.6,
    leg_length: 0.5,
  },
  colors: {
    primary: "#7ec8e3",
    secondary: "#1b1f3b",
    accent: "#ff4d6d",
    emission: "#5ce1ff",
    pattern: "#f4f0ff",
  },
  parts: {
    head: "head_anime_01",
    hair: "hair_flow_01",
    eyes: "eyes_bright_01",
    torso: "torso_base_01",
    arms: "arms_base_01",
    legs: "legs_base_01",
  },
  gear: {
    outfit: "starter_coat_01",
    weapon: "",
  },
  scale: 1,
});

const players = new Map<string, PlayerState>();

export function getOrCreatePlayer(session: Session): PlayerState {
  let p = players.get(session.accountId);
  if (!p) {
    p = {
      accountId: session.accountId,
      appearance: {
        ...DEFAULT_APPEARANCE(),
        displayName: session.displayName,
      },
      zoneId: "zone_first_light",
      position: { x: 0, y: 0, z: 0 },
      questFlags: {},
      inventory: [],
      skills: { one_handed: 1, exploration: 1 },
    };
    players.set(session.accountId, p);
  }
  return p;
}

export function updateAppearance(
  accountId: string,
  appearance: AvatarAppearance
): PlayerState {
  const p = players.get(accountId);
  if (!p) throw new Error("Player not found");
  p.appearance = appearance;
  return p;
}

export function setQuestFlag(accountId: string, flag: string, value = true) {
  const p = players.get(accountId);
  if (!p) throw new Error("Player not found");
  p.questFlags[flag] = value;
  return p;
}

export function grantItem(accountId: string, itemId: string) {
  const p = players.get(accountId);
  if (!p) throw new Error("Player not found");
  if (!p.inventory.includes(itemId)) p.inventory.push(itemId);
  if (itemId.startsWith("weapon_") || itemId.includes("blade")) {
    p.appearance.gear.weapon = itemId;
  }
  return p;
}

export function listOnline(): PlayerState[] {
  return [...players.values()];
}
