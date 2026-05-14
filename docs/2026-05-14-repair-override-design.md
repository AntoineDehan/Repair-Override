# RepairOverride — Design Document

**Date:** 2026-05-14
**Author:** DenLille_
**Status:** Design approved, ready for implementation planning
**Target:** Minecraft Forge 1.20.1 (Forge 47.3.4, Parchment 2023.09.03)

---

## 1. Purpose

A Minecraft Forge mod that **deeply overrides** the repair ingredient of any damageable item (vanilla or modded), via datapack JSON files. The override is visible to:

- The vanilla anvil (`AnvilMenu.createResult()`)
- Any mod that queries `Item.isValidRepairItem(toRepair, repair)` — including **Quality Equipment**'s Reforging Station
- Any direct call to the standard Forge/Vanilla repair API

Unlike existing mods that only patch anvil recipes or use shallow events, this mod hooks the **lowest-level standard method** so the override propagates to every system that respects the API contract.

## 2. Problem Statement

The user runs the Prodigium Reforged modpack. The included **Quality Equipment** mod (by MCreator) uses `Item.isValidRepairItem(...)` (Mojang: `m_6832_`) to validate the reforge material in its Reforging Station GUI. Items that have no native repair ingredient (Trident, Elytra, Shield, Flint & Steel, Shears, Fishing Rod, etc.) cannot be reforged because vanilla returns `false` for them. The user wants to:

1. **Add** repair ingredients to items that don't have any natively.
2. **Replace** the vanilla repair ingredient of items that do have one (e.g., diamond pickaxe → gold instead of diamond).
3. **Cover modded items** as well, not just vanilla.

Existing solutions (anvil recipe datapacks, simple events) don't reach `isValidRepairItem`, so reforge mods like Quality Equipment continue to use the original logic.

## 3. Approach

### 3.1 Core technique: Mixin on `isValidRepairItem`

Five Mixin classes inject at `HEAD` (cancellable) into `isValidRepairItem` on:

- `net.minecraft.world.item.Item` — covers items without a class-level override (Trident, FishingRod, FlintAndSteel, Shears, BowItem, CrossbowItem, and most modded items)
- `net.minecraft.world.item.TieredItem` — covers Sword, Pickaxe, Axe, Shovel, Hoe, and tool subclasses
- `net.minecraft.world.item.ArmorItem` — covers Helmet, Chestplate, Leggings, Boots
- `net.minecraft.world.item.ElytraItem` — Elytra overrides `isValidRepairItem` to hardcode phantom membrane; we replace that decision
- `net.minecraft.world.item.ShieldItem` — Shield overrides `isValidRepairItem` to check wood-planks tag; we replace that decision

Each Mixin checks the `RepairOverrideRegistry` for the `toRepair` item. If an override is present, the Mixin returns the result of `Ingredient.test(repair)` and cancels the original logic (**replacement mode**). If no override is present, the Mixin falls through and vanilla runs normally.

```java
@Inject(method = "isValidRepairItem", at = @At("HEAD"), cancellable = true)
private void repair_override$applyOverride(
        ItemStack toRepair, ItemStack repair,
        CallbackInfoReturnable<Boolean> cir) {
    Ingredient override = RepairOverrideRegistry.get(toRepair.getItem());
    if (override == null) return;
    cir.setReturnValue(override.test(repair));
}
```

### 3.2 Why three Mixins instead of one

`TieredItem` and `ArmorItem` **override** `isValidRepairItem` without calling `super`. Java dispatches the call to the most-derived method at runtime, so a single Mixin on `Item` would never run for tools or armor. The three Mixins are functionally identical but target distinct method bodies.

### 3.3 Coverage

| Item category | Class | Mixin |
|---|---|---|
| Trident, FishingRod, FlintAndSteel, Shears, Bow, Crossbow | `Item` (no override) | `ItemMixin` |
| Sword, Pickaxe, Axe, Shovel, Hoe | `TieredItem` | `TieredItemMixin` |
| Helmet, Chestplate, Leggings, Boots | `ArmorItem` | `ArmorItemMixin` |
| Elytra | `ElytraItem` (overrides natively to phantom membrane) | `ElytraItemMixin` |
| Shield | `ShieldItem` (overrides natively to wood-planks tag) | `ShieldItemMixin` |
| Modded items extending `Item` directly without overriding `isValidRepairItem` | inherits `Item` | `ItemMixin` |
| Modded items extending `TieredItem` / `ArmorItem` without overriding | inherits | `TieredItemMixin` / `ArmorItemMixin` |

**Known edge case:** modded items that extend `Item` directly **and** override `isValidRepairItem` themselves are not covered (similar to how `ElytraItem` and `ShieldItem` needed their own dedicated Mixins). This is rare for modded items; if encountered, a per-mod Mixin can be added later.

## 4. Configuration

### 4.1 Datapack JSON (source of truth for overrides)

Files in `data/<namespace>/repair_overrides/*.json` define the overrides. File name is irrelevant; the target item is specified in the JSON body.

**Schema:**

```json
{
  "item": "<namespaced item id>",
  "ingredient": <vanilla Ingredient JSON>
}
```

**Examples:**

```json
// Single item ingredient
{
  "item": "minecraft:diamond_pickaxe",
  "ingredient": { "item": "minecraft:gold_ingot" }
}
```

```json
// Multiple alternatives (array)
{
  "item": "minecraft:trident",
  "ingredient": [
    { "item": "minecraft:prismarine_shard" },
    { "item": "minecraft:nautilus_shell" }
  ]
}
```

```json
// Tag-based
{
  "item": "minecraft:elytra",
  "ingredient": { "tag": "forge:leather" }
}
```

The `ingredient` field is parsed via `Ingredient.fromJson()`, so all vanilla Ingredient features (items, arrays, tags) are supported natively. **Mode is always "replacement"**: defining an override completely replaces any vanilla repair ingredient for that item.

### 4.2 TOML config (`config/repair_override-common.toml`)

A single minimal option:

```toml
# Enable debug logging for repair overrides.
debug = false
```

Implemented via `ForgeConfigSpec.COMMON`.

## 5. Architecture

```
src/main/java/net/denlille/repair_override/
├── RepairOverride.java              # @Mod main class (MODID = "repair_override")
├── config/
│   └── ModConfigs.java              # ForgeConfigSpec.COMMON with `debug` flag
├── data/
│   ├── RepairOverrideLoader.java    # extends SimpleJsonResourceReloadListener
│   └── RepairOverrideRegistry.java  # Static lookup: Item -> Ingredient
├── event/
│   └── RegisterEventHandler.java    # Hook AddReloadListenerEvent
└── mixin/
    ├── ItemMixin.java
    ├── TieredItemMixin.java
    ├── ArmorItemMixin.java
    ├── ElytraItemMixin.java         # native override on phantom membrane
    └── ShieldItemMixin.java         # native override on wood-planks tag

src/main/resources/
├── META-INF/mods.toml
├── repair_override.mixins.json
└── pack.mcmeta
```

### 5.1 Registry (thread-safe)

```java
public class RepairOverrideRegistry {
    private static volatile Map<Item, Ingredient> OVERRIDES = Map.of();

    public static @Nullable Ingredient get(Item item) {
        return OVERRIDES.get(item);
    }

    static void replaceAll(Map<Item, Ingredient> newMap) {
        OVERRIDES = Map.copyOf(newMap);
    }
}
```

`volatile` + immutable snapshots → safe concurrent reads during `/reload`. Lookup is O(1).

### 5.2 Loader lifecycle

1. Server start or `/reload` triggers `AddReloadListenerEvent`.
2. `RepairOverrideLoader` (extends `SimpleJsonResourceReloadListener`, folder = `"repair_overrides"`) is registered.
3. For each JSON, parse `item` + `ingredient`, validate, accumulate.
4. After all JSON files processed, call `RepairOverrideRegistry.replaceAll(...)`.
5. Tags are guaranteed to be loaded before this event fires (Forge ordering), so tag-based `Ingredient`s resolve correctly.

### 5.3 Client/server sync

The vanilla anvil computes its result server-side and syncs the slot back to the client, so server-side registry access alone is sufficient for it. Quality Equipment's `ReforgingStationGUIWhileThisGUIIsOpenTickProcedure` may invoke `isValidRepairItem` client-side as the GUI ticks, which means the client also needs the registry populated.

**Status as of v0.1:** **Strategy 1 (singleplayer / integrated server) is shipped.** The static `RepairOverrideRegistry` is populated only by the server-side `AddReloadListenerEvent`. On an **integrated server** (singleplayer, opening LAN), the client and server share the same JVM and therefore the same static registry — both sides see the overrides. This was production-validated against Quality Equipment in Prodigium Reforged.

**Known limitation:** on a **dedicated server**, the client's `RepairOverrideRegistry` stays at its default `Map.of()` value because `AddReloadListenerEvent` does not fire client-side. The vanilla anvil still works (the result is computed server-side and synced), but any reforge / quality mod that does client-side validation in its GUI (like Quality Equipment's Reforging Station tick procedure) may silently reject valid combos because the client thinks no override exists. The action itself, if dispatched server-side, would succeed.

**Deferred to v0.2:** **Strategy 2 (client packet sync)** — after `replaceAll` runs server-side, broadcast the `Map<ResourceLocation, Ingredient>` to all connected clients via a custom packet so the client registry mirrors the server registry. This is required only for dedicated-multiplayer compat with client-tick-validating reforge mods.

## 6. Validation & Edge Cases

| Situation | Behavior | Log level |
|---|---|---|
| Two JSON files target the same item | Last loaded wins | `WARN` |
| `item` field references an unregistered item (mod absent) | Skip entry | `DEBUG` |
| `ingredient` is malformed | Skip entry | `ERROR` |
| `ingredient` resolves to empty / air | Accept (item becomes non-repairable) | `WARN` |
| `item` is not damageable (e.g., `minecraft:stick`) | Skip entry | `WARN` |
| `item` field missing | Skip entry | `ERROR` |

## 7. Logging

All logs prefixed with `[RepairOverride]` for easy grep.

| Level | When | Example |
|---|---|---|
| `INFO` | Single line per reload | `[RepairOverride] Loaded 12 override(s)` |
| `WARN` | Conflict / invalid item / empty ingredient | `[RepairOverride] Conflict: minecraft:trident overridden by 'ocean_pack'` |
| `ERROR` | JSON malformed / `item` missing | `[RepairOverride] Failed to parse repair_overrides/foo.json` |
| `DEBUG` | (when `debug=true`) per-override at load + per-match at runtime | `[RepairOverride] minecraft:diamond_pickaxe <- #forge:ingots/gold` |

The Mixin path itself logs nothing when `debug=false`, to avoid performance impact in GUI tick loops.

## 8. Build & Test

### 8.1 Build

```bash
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" \
  ./gradlew build
```

JAR builds only on explicit request from the user.

### 8.2 Test fixtures

A test datapack `data/repair_override/repair_overrides/` ships with:

- `diamond_pickaxe.json` — replace native diamond with gold (verifies replacement mode)
- `trident.json` — add prismarine_shard + nautilus_shell (verifies adding to a non-repairable item)
- `elytra.json` — `#forge:leather` tag (verifies tag resolution)

### 8.3 Manual verification

- Vanilla anvil: place modified item + new ingredient → anvil accepts; place modified item + old ingredient → anvil rejects (replacement mode confirmed).
- Quality Equipment Reforging Station: place modified Trident + new ingredient → station accepts and reforges.

## 9. Phasing

### Phase 1 — Skeleton + Mixin core (MVP)

- Copy template to `RepairOverride/`, rename mod_id / package / main class.
- Set up Mixin: add `mixins.repair_override.json`, update `build.gradle` with mixin plugin and refmap.
- Implement the three Mixins (`ItemMixin`, `TieredItemMixin`, `ArmorItemMixin`) with a **hardcoded test override** (e.g., diamond_pickaxe ← gold_ingot).
- Build → in-game test: diamond pickaxe repairs with gold in anvil, and does **not** repair with diamond.
- Success criterion: Mixin fires, replacement mode works in vanilla anvil.

### Phase 2 — Datapack loader

- `RepairOverrideEntry` record.
- `RepairOverrideRegistry` with thread-safe `replaceAll`.
- `RepairOverrideLoader` extends `SimpleJsonResourceReloadListener`.
- Hook `AddReloadListenerEvent`.
- Ship test datapack (`diamond_pickaxe`, `trident`, `elytra`).
- Add `INFO` / `WARN` / `ERROR` logs.
- Success criterion: `/reload` reloads correctly, overrides apply on ≥3 items including Trident.

### Phase 3 — Config TOML + polish

- `ModConfigs.java` with `debug` (ForgeConfigSpec.COMMON).
- Add `DEBUG`-level logs (gated by config).
- Robust validation (missing fields, invalid items, non-damageable items).
- Final test with Quality Equipment Reforging Station on a Trident.
- Success criterion: Quality Equipment Reforging Station accepts the new ingredient for an item without native repair.

### Reviews

- After Phase 1 → `code-reviewer` agent on the Mixin (Forge 47.3.4 compat, Parchment mappings, refmap correctness).
- After Phase 2 → `code-reviewer` agent on datapack loader (thread-safety, JSON parsing, validation).
- After Phase 3 → final review + JAR build **only when the user explicitly requests it**.

## 10. Non-Goals (v1)

- No per-override `mode: replace|add` flag (replacement is the only mode in v1).
- No custom XP cost / durability-restored multipliers.
- No in-game GUI / `/repair_override` commands.
- No support for items that override `isValidRepairItem` in their own subclass (rare modded edge case).
- No NBT-based conditions (e.g., "only repair if enchanted with X").
