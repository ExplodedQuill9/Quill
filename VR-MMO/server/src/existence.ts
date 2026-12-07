import { createHash } from "node:crypto";
import { promises as fs } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

/**
 * Existence space: everything accepted into the live world.
 * Contributors may ADD new ids. Only the host operator may OVERRIDE or DELETE.
 * Packs are data only — never executed as host shell/code.
 */

export type ExistenceKind =
  | "avatar_part"
  | "avatar_form"
  | "item"
  | "quest"
  | "npc"
  | "zone"
  | "placement";

export interface ExistenceRecord {
  id: string;
  kind: ExistenceKind;
  packId: string;
  owner: string;
  createdAt: string;
  updatedAt: string;
  data: Record<string, unknown>;
  unpublished?: boolean;
}

export interface AuditEntry {
  at: string;
  actor: string;
  action: "add" | "override" | "delete" | "unpublish" | "reject";
  id: string;
  reason?: string;
}

export class ExistenceSpaceError extends Error {
  constructor(
    message: string,
    readonly code:
      | "ADD_ONLY_COLLISION"
      | "NOT_FOUND"
      | "FORBIDDEN"
      | "INVALID_PACK"
  ) {
    super(message);
    this.name = "ExistenceSpaceError";
  }
}

// server/src -> repo root (archaea-online/)
const ROOT = path.resolve(
  path.dirname(fileURLToPath(import.meta.url)),
  "../.."
);

export class ExistenceSpace {
  private records = new Map<string, ExistenceRecord>();
  private audit: AuditEntry[] = [];
  readonly addOnly: boolean;
  readonly dataDir: string;

  constructor(opts?: { addOnly?: boolean; dataDir?: string }) {
    this.addOnly = opts?.addOnly ?? process.env.ARCHAEA_ADD_ONLY !== "0";
    this.dataDir =
      opts?.dataDir ??
      process.env.ARCHAEA_DATA_DIR ??
      path.join(ROOT, "server", "data");
  }

  async init() {
    await fs.mkdir(this.dataDir, { recursive: true });
    await fs.mkdir(path.join(this.dataDir, "pending"), { recursive: true });
    const registryPath = path.join(this.dataDir, "existence.json");
    try {
      const raw = await fs.readFile(registryPath, "utf8");
      const parsed = JSON.parse(raw) as ExistenceRecord[];
      for (const r of parsed) this.records.set(r.id, r);
    } catch {
      // fresh host
    }
    await this.loadPackDir(path.join(ROOT, "content", "packs", "core"), "core");
    await this.persist();
  }

  list(kind?: ExistenceKind): ExistenceRecord[] {
    const all = [...this.records.values()].filter((r) => !r.unpublished);
    return kind ? all.filter((r) => r.kind === kind) : all;
  }

  get(id: string): ExistenceRecord | undefined {
    const r = this.records.get(id);
    if (!r || r.unpublished) return undefined;
    return r;
  }

  /** Anyone with add capability: new id only. */
  add(
    record: Omit<ExistenceRecord, "createdAt" | "updatedAt">,
    actor: string
  ): ExistenceRecord {
    if (this.records.has(record.id)) {
      throw new ExistenceSpaceError(
        `Id "${record.id}" already exists. Add-only: choose a new id. Only the host can override.`,
        "ADD_ONLY_COLLISION"
      );
    }
    const now = new Date().toISOString();
    const full: ExistenceRecord = {
      ...record,
      createdAt: now,
      updatedAt: now,
    };
    this.records.set(full.id, full);
    this.pushAudit({
      at: now,
      actor,
      action: "add",
      id: full.id,
    });
    return full;
  }

  /** Host only: replace existing content in place. */
  override(
    record: Omit<ExistenceRecord, "createdAt" | "updatedAt"> & {
      createdAt?: string;
    },
    actor: string,
    reason: string
  ): ExistenceRecord {
    const prev = this.records.get(record.id);
    if (!prev) {
      throw new ExistenceSpaceError(
        `Cannot override missing id "${record.id}"`,
        "NOT_FOUND"
      );
    }
    const now = new Date().toISOString();
    const full: ExistenceRecord = {
      ...record,
      createdAt: prev.createdAt,
      updatedAt: now,
      unpublished: false,
    };
    this.records.set(full.id, full);
    this.pushAudit({
      at: now,
      actor,
      action: "override",
      id: full.id,
      reason,
    });
    return full;
  }

  /** Host only: remove from live existence (soft delete). */
  unpublish(id: string, actor: string, reason: string): void {
    const prev = this.records.get(id);
    if (!prev) {
      throw new ExistenceSpaceError(`Missing id "${id}"`, "NOT_FOUND");
    }
    const now = new Date().toISOString();
    this.records.set(id, {
      ...prev,
      unpublished: true,
      updatedAt: now,
    });
    this.pushAudit({
      at: now,
      actor,
      action: "unpublish",
      id,
      reason,
    });
  }

  getAudit(): AuditEntry[] {
    return [...this.audit];
  }

  manifestHash(): string {
    const payload = JSON.stringify(
      this.list()
        .map((r) => ({ id: r.id, updatedAt: r.updatedAt }))
        .sort((a, b) => a.id.localeCompare(b.id))
    );
    return createHash("sha256").update(payload).digest("hex");
  }

  async persist() {
    const registryPath = path.join(this.dataDir, "existence.json");
    const auditPath = path.join(this.dataDir, "audit.jsonl");
    await fs.writeFile(
      registryPath,
      JSON.stringify([...this.records.values()], null, 2),
      "utf8"
    );
    if (this.audit.length) {
      const lines = this.audit.map((e) => JSON.stringify(e)).join("\n") + "\n";
      await fs.appendFile(auditPath, lines, "utf8");
      this.audit = [];
    }
  }

  /**
   * Load JSON content packs as DATA only.
   * Never eval, never require(), never spawn — host FS beyond the pack dir is out of reach.
   */
  async loadPackDir(packDir: string, packId: string) {
    const packJson = path.join(packDir, "pack.json");
    let meta: { id: string; adds?: string[] };
    try {
      meta = JSON.parse(await fs.readFile(packJson, "utf8"));
    } catch {
      return;
    }
    if (meta.id !== packId) {
      throw new ExistenceSpaceError(
        `pack.json id mismatch (${meta.id} != ${packId})`,
        "INVALID_PACK"
      );
    }
    const adds = meta.adds ?? [];
    for (const rel of adds) {
      const abs = path.resolve(packDir, rel);
      if (!abs.startsWith(path.resolve(packDir))) {
        throw new ExistenceSpaceError(
          "Pack path escapes pack directory (blocked)",
          "INVALID_PACK"
        );
      }
      const data = JSON.parse(await fs.readFile(abs, "utf8")) as Record<
        string,
        unknown
      >;
      const id = String(data.id ?? "");
      const kind = data.kind as ExistenceKind;
      if (!id || !kind) continue;
      if (this.records.has(id)) {
        // Core / already-loaded: keep existing (add-only). Host must override explicitly.
        continue;
      }
      this.add(
        {
          id,
          kind,
          packId,
          owner: String(data.owner ?? packId),
          data,
        },
        `pack:${packId}`
      );
    }
  }

  private pushAudit(entry: AuditEntry) {
    this.audit.push(entry);
  }
}
