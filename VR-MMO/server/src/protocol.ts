import { z } from "zod";

export const ClientMessage = z.discriminatedUnion("type", [
  z.object({
    type: z.literal("hello"),
    displayName: z.string().min(1).max(32),
    adminKey: z.string().optional(),
  }),
  z.object({
    type: z.literal("avatar.save"),
    appearance: z.object({
      formId: z.string(),
      displayName: z.string().min(1).max(32),
      morphs: z.record(z.number()),
      colors: z.record(z.string()),
      parts: z.record(z.string()),
      gear: z.record(z.string()),
      scale: z.number().min(0.35).max(2.5),
    }),
  }),
  z.object({
    type: z.literal("quest.event"),
    questId: z.string(),
    event: z.string(),
  }),
  z.object({
    type: z.literal("content.propose"),
    kind: z.enum([
      "avatar_part",
      "avatar_form",
      "item",
      "quest",
      "npc",
      "zone",
      "placement",
    ]),
    id: z.string().min(3).max(64),
    data: z.record(z.unknown()),
  }),
  z.object({
    type: z.literal("admin.unpublish"),
    id: z.string(),
    reason: z.string().min(3).max(500),
  }),
  z.object({
    type: z.literal("admin.override"),
    id: z.string(),
    kind: z.enum([
      "avatar_part",
      "avatar_form",
      "item",
      "quest",
      "npc",
      "zone",
      "placement",
    ]),
    data: z.record(z.unknown()),
    reason: z.string().min(3).max(500),
  }),
  z.object({
    type: z.literal("move"),
    position: z.object({
      x: z.number(),
      y: z.number(),
      z: z.number(),
    }),
  }),
  z.object({ type: z.literal("ping") }),
]);

export type ClientMessage = z.infer<typeof ClientMessage>;
