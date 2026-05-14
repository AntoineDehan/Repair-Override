# RepairOverride Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Minecraft Forge 1.20.1 mod that overrides `Item.isValidRepairItem` at the Mixin level so any repair-ingredient consumer (vanilla anvil, Quality Equipment's Reforging Station, other mods) sees the new ingredient — including for items without a native repair ingredient (Trident, Elytra, Shield, etc.).

**Architecture:** Three Mixins (`Item`, `TieredItem`, `ArmorItem`) inject at `HEAD` of `isValidRepairItem` with `cancellable=true`. A datapack-driven `RepairOverrideRegistry` (loaded via `SimpleJsonResourceReloadListener`) maps `Item -> Ingredient`. When an override is present, the Mixin returns `Ingredient.test(repair)` and cancels the original logic (replacement mode). Otherwise, vanilla runs untouched.

**Tech Stack:** Java 17, Forge 47.3.4, Parchment mappings 2023.09.03-1.20.1, Mixin 0.8.5, Gradle 8.x with ForgeGradle 6.

**Spec:** [2026-05-14-repair-override-design.md](../2026-05-14-repair-override-design.md)

**Build / run commands** (from project root, in bash):

```bash
# Compile only (fast syntax check, no JAR)
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew compileJava

# Run client (in-game testing)
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew runClient

# Full JAR build — only on explicit request from user
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew build
```

**Project root for all paths below:** `C:\Users\antoi\Desktop\prodigium\Minecraft mods\RepairOverride\`

---

## File Structure

```
RepairOverride/
├── build.gradle                          # Mod build script (mixin plugin enabled)
├── gradle.properties                     # mod_id=repair_override, etc.
├── settings.gradle                       # rootProject.name = 'repair_override'
├── gradlew, gradlew.bat, gradle/         # (copied from template)
└── src/main/
    ├── java/net/denlille/repair_override/
    │   ├── RepairOverride.java           # @Mod main, MODID="repair_override", LOGGER
    │   ├── config/
    │   │   └── ModConfigs.java           # ForgeConfigSpec.COMMON: debug flag
    │   ├── data/
    │   │   ├── RepairOverrideLoader.java # SimpleJsonResourceReloadListener
    │   │   └── RepairOverrideRegistry.java # volatile Map<Item, Ingredient>
    │   ├── event/
    │   │   └── RegisterEventHandler.java # AddReloadListenerEvent hook
    │   └── mixin/
    │       ├── ItemMixin.java
    │       ├── TieredItemMixin.java
    │       └── ArmorItemMixin.java
    └── resources/
        ├── META-INF/mods.toml
        ├── pack.mcmeta
        ├── repair_override.mixins.json   # Mixin config
        └── data/repair_override/repair_overrides/  # Built-in test datapack
            ├── diamond_pickaxe.json
            ├── trident.json
            └── elytra.json
```

---

# PHASE 1 — Skeleton + Mixin core (MVP)

**Goal:** Mod loads, three Mixins inject correctly, and a hardcoded test override (`diamond_pickaxe ← gold_ingot`) works in the vanilla anvil. The datapack loader is **not** yet implemented — overrides are hardcoded in this phase to isolate the Mixin work.

---

### Task 1: Scaffold project from Template

**Files:**
- Copy: `Template/` → `RepairOverride/`
- Delete: `RepairOverride/src/main/java/net/denlille/prodigium/`
- Modify: `RepairOverride/gradle.properties`
- Modify: `RepairOverride/settings.gradle`

- [ ] **Step 1: Copy template directory**

Run:
```bash
cp -r "C:/Users/antoi/Desktop/prodigium/Minecraft mods/Template" "C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride.tmp"
# We use .tmp because the docs/ folder already exists in RepairOverride/.
# Merge contents after.
```

Then merge the copy into the existing `RepairOverride/` (which already has `docs/`):

```bash
cp -r "C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride.tmp/." "C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/"
rm -rf "C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride.tmp"
```

Expected: `ls "C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/"` shows `build.gradle`, `gradle.properties`, `gradlew`, `src/`, `docs/`.

- [ ] **Step 2: Delete the prodigium package**

Run:
```bash
rm -rf "C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/src/main/java/net/denlille/prodigium"
```

Expected: `ls "C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/src/main/java/net/denlille/"` returns empty.

- [ ] **Step 3: Update `gradle.properties`**

Replace these lines (find `mod_id=`, `mod_name=`, `mod_version=`, `mod_group_id=`, `mod_description=`):

```properties
mod_id=repair_override
mod_name=RepairOverride
mod_version=0.1.0-1.20.1
mod_group_id=net.denlille.repair_override
mod_authors=Denlille
mod_description=Deep repair-ingredient overrides for any damageable item, via datapack.
```

Leave all other lines (minecraft_version, forge_version, mapping_channel, mapping_version, etc.) untouched.

- [ ] **Step 4: Update `settings.gradle`**

Read the file first; the template likely has `rootProject.name = 'prodigium'` or similar. Replace that line with:

```groovy
rootProject.name = 'repair_override'
```

- [ ] **Step 5: Commit**

Note: the workspace is not a git repo according to environment metadata. If `git status` works after `cd`-ing into `RepairOverride/`, this and later "Commit" steps can run normally. If it errors with `not a git repository`, run once:

```bash
cd "C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride"
git init -b main
git add -A
git commit -m "chore: scaffold from Template, rename to repair_override"
```

Otherwise just:

```bash
cd "C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride"
git add -A
git commit -m "chore: scaffold from Template, rename to repair_override"
```

---

### Task 2: Wire up Mixin support in `build.gradle`

**Files:**
- Modify: `RepairOverride/build.gradle`

- [ ] **Step 1: Add the Mixin plugin to the `plugins` block**

In `build.gradle`, find the `plugins { ... }` block at the top. Add the Mixin plugin so the block becomes:

```groovy
plugins {
    id 'eclipse'
    id 'idea'
    id 'maven-publish'
    id 'net.minecraftforge.gradle' version '[6.0,6.2)'
    id 'org.parchmentmc.librarian.forgegradle' version '1.+'
    id 'org.spongepowered.mixin' version '0.7.+'
}
```

- [ ] **Step 2: Add Mixin annotation processor in `dependencies`**

In the `dependencies { ... }` block, just after the `minecraft "..."` line, add:

```groovy
    annotationProcessor 'org.spongepowered:mixin:0.8.5:processor'
```

- [ ] **Step 3: Add the `mixin { ... }` configuration block at the bottom of the file**

Just before the final `tasks.withType(JavaCompile)...` block, add:

```groovy
mixin {
    add sourceSets.main, 'mixins.repair_override.refmap.json'
    config 'repair_override.mixins.json'
}
```

- [ ] **Step 4: Verify build.gradle is syntactically valid**

Run:
```bash
cd "C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride"
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew help --quiet 2>&1 | tail -20
```

Expected: no Gradle parse errors. Output ends with `BUILD SUCCESSFUL`. (Setup may take time on first run while ForgeGradle resolves dependencies.)

- [ ] **Step 5: Commit**

```bash
git add build.gradle
git commit -m "build: enable Mixin plugin and annotation processor"
```

---

### Task 3: Create the Mixin config file

**Files:**
- Create: `RepairOverride/src/main/resources/repair_override.mixins.json`

- [ ] **Step 1: Write `repair_override.mixins.json`**

Path: `C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/src/main/resources/repair_override.mixins.json`

Content:

```json
{
  "required": true,
  "minVersion": "0.8",
  "package": "net.denlille.repair_override.mixin",
  "refmap": "mixins.repair_override.refmap.json",
  "compatibilityLevel": "JAVA_17",
  "mixins": [
    "ItemMixin",
    "TieredItemMixin",
    "ArmorItemMixin"
  ],
  "injectors": {
    "defaultRequire": 1
  }
}
```

- [ ] **Step 2: Commit**

```bash
git add src/main/resources/repair_override.mixins.json
git commit -m "build: add Mixin config repair_override.mixins.json"
```

---

### Task 4: Verify `mods.toml` and `pack.mcmeta` placeholders

**Files:**
- Verify: `RepairOverride/src/main/resources/META-INF/mods.toml`
- Verify: `RepairOverride/src/main/resources/pack.mcmeta`

- [ ] **Step 1: Open `mods.toml` and confirm it uses `${mod_id}`, `${mod_name}`, etc.**

The template version uses property substitution from `gradle.properties`. No edits needed — the file should already reference `${mod_id}`, `${mod_version}`, etc., and will be resolved at build time. Just verify the placeholders are intact.

If the file contains any hardcoded `prodigium` strings (it shouldn't, but worth checking), replace them with `${mod_id}`.

- [ ] **Step 2: Open `pack.mcmeta` and verify the same**

Same: placeholders only. No edits expected.

- [ ] **Step 3: Commit (only if changes were made)**

```bash
# If no changes, skip the commit
git status
# If status shows changes:
git add src/main/resources
git commit -m "chore: scrub remaining prodigium references from resources"
```

---

### Task 5: Write the main mod class `RepairOverride.java`

**Files:**
- Create: `RepairOverride/src/main/java/net/denlille/repair_override/RepairOverride.java`

- [ ] **Step 1: Write the main class**

Path: `C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/src/main/java/net/denlille/repair_override/RepairOverride.java`

Content:

```java
package net.denlille.repair_override;

import com.mojang.logging.LogUtils;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

@Mod(RepairOverride.MODID)
public class RepairOverride {
    public static final String MODID = "repair_override";
    public static final Logger LOGGER = LogUtils.getLogger();

    public RepairOverride() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
        modEventBus.addListener(this::commonSetup);
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("[RepairOverride] Mod constructor called");
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        LOGGER.info("[RepairOverride] Common setup complete");
    }
}
```

- [ ] **Step 2: Compile**

```bash
cd "C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride"
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew compileJava
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 3: Commit**

```bash
git add src/main/java/net/denlille/repair_override/RepairOverride.java
git commit -m "feat: add @Mod main class with LOGGER"
```

---

### Task 6: Create a hardcoded test registry stub (Phase 1 only)

**Files:**
- Create: `RepairOverride/src/main/java/net/denlille/repair_override/data/RepairOverrideRegistry.java`

This stub is replaced in Phase 2 by the real datapack-driven registry. For Phase 1, we hardcode a single test override to validate the Mixin path.

- [ ] **Step 1: Write the stub registry**

Path: `C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/src/main/java/net/denlille/repair_override/data/RepairOverrideRegistry.java`

Content:

```java
package net.denlille.repair_override.data;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Phase 1 stub: hardcoded test overrides for Mixin validation.
 * Replaced in Phase 2 by a datapack-driven implementation.
 */
public final class RepairOverrideRegistry {

    private static final Map<Item, Ingredient> HARDCODED = Map.of(
            Items.DIAMOND_PICKAXE, Ingredient.of(Items.GOLD_INGOT)
    );

    private RepairOverrideRegistry() {}

    public static @Nullable Ingredient get(Item item) {
        return HARDCODED.get(item);
    }
}
```

- [ ] **Step 2: Compile**

```bash
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew compileJava
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 3: Commit**

```bash
git add src/main/java/net/denlille/repair_override/data/RepairOverrideRegistry.java
git commit -m "feat: add stub RepairOverrideRegistry with hardcoded test override"
```

---

### Task 7: Write `ItemMixin`

**Files:**
- Create: `RepairOverride/src/main/java/net/denlille/repair_override/mixin/ItemMixin.java`

- [ ] **Step 1: Write the Mixin**

Path: `C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/src/main/java/net/denlille/repair_override/mixin/ItemMixin.java`

Content:

```java
package net.denlille.repair_override.mixin;

import net.denlille.repair_override.data.RepairOverrideRegistry;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Item.class)
public class ItemMixin {

    @Inject(method = "isValidRepairItem", at = @At("HEAD"), cancellable = true)
    private void repair_override$applyOverride(ItemStack toRepair, ItemStack repair,
                                                CallbackInfoReturnable<Boolean> cir) {
        Ingredient override = RepairOverrideRegistry.get(toRepair.getItem());
        if (override != null) {
            cir.setReturnValue(override.test(repair));
        }
    }
}
```

- [ ] **Step 2: Compile**

```bash
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew compileJava
```

Expected: `BUILD SUCCESSFUL`. The Mixin annotation processor should generate the refmap entry for `isValidRepairItem` → `m_6832_`.

- [ ] **Step 3: Commit**

```bash
git add src/main/java/net/denlille/repair_override/mixin/ItemMixin.java
git commit -m "feat: add ItemMixin to override isValidRepairItem on base Item class"
```

---

### Task 8: Write `TieredItemMixin`

**Files:**
- Create: `RepairOverride/src/main/java/net/denlille/repair_override/mixin/TieredItemMixin.java`

- [ ] **Step 1: Write the Mixin**

Path: `C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/src/main/java/net/denlille/repair_override/mixin/TieredItemMixin.java`

Content:

```java
package net.denlille.repair_override.mixin;

import net.denlille.repair_override.data.RepairOverrideRegistry;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.crafting.Ingredient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TieredItem.class)
public class TieredItemMixin {

    @Inject(method = "isValidRepairItem", at = @At("HEAD"), cancellable = true)
    private void repair_override$applyOverride(ItemStack toRepair, ItemStack repair,
                                                CallbackInfoReturnable<Boolean> cir) {
        Ingredient override = RepairOverrideRegistry.get(toRepair.getItem());
        if (override != null) {
            cir.setReturnValue(override.test(repair));
        }
    }
}
```

- [ ] **Step 2: Compile**

```bash
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew compileJava
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 3: Commit**

```bash
git add src/main/java/net/denlille/repair_override/mixin/TieredItemMixin.java
git commit -m "feat: add TieredItemMixin to override isValidRepairItem on tools"
```

---

### Task 9: Write `ArmorItemMixin`

**Files:**
- Create: `RepairOverride/src/main/java/net/denlille/repair_override/mixin/ArmorItemMixin.java`

- [ ] **Step 1: Write the Mixin**

Path: `C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/src/main/java/net/denlille/repair_override/mixin/ArmorItemMixin.java`

Content:

```java
package net.denlille.repair_override.mixin;

import net.denlille.repair_override.data.RepairOverrideRegistry;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ArmorItem.class)
public class ArmorItemMixin {

    @Inject(method = "isValidRepairItem", at = @At("HEAD"), cancellable = true)
    private void repair_override$applyOverride(ItemStack toRepair, ItemStack repair,
                                                CallbackInfoReturnable<Boolean> cir) {
        Ingredient override = RepairOverrideRegistry.get(toRepair.getItem());
        if (override != null) {
            cir.setReturnValue(override.test(repair));
        }
    }
}
```

- [ ] **Step 2: Compile**

```bash
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew compileJava
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 3: Commit**

```bash
git add src/main/java/net/denlille/repair_override/mixin/ArmorItemMixin.java
git commit -m "feat: add ArmorItemMixin to override isValidRepairItem on armor"
```

---

### Task 10: In-game verification — Phase 1 acceptance test

**Files:** none (manual test)

- [ ] **Step 1: Launch the dev client**

```bash
cd "C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride"
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew runClient
```

Expected: Minecraft launches. In the console output, look for these log lines:
- `[RepairOverride] Mod constructor called`
- `[RepairOverride] Common setup complete`

If you see Mixin errors like `Mixin config repair_override.mixins.json does not specify "minVersion" property` or `target class not found`, STOP and diagnose before continuing.

- [ ] **Step 2: Create a creative test world and gather test items**

In-game:
- Create a new Creative world.
- Give yourself: 1 damaged Diamond Pickaxe (use the pick on stone a few times to lose durability), a stack of Gold Ingots, a stack of Diamonds, 1 Anvil.

- [ ] **Step 3: Verify positive case — gold repairs diamond pickaxe**

Place the anvil, open it. Put the damaged Diamond Pickaxe in the left slot and Gold Ingots in the right slot.

Expected: The anvil shows a repaired result. The output slot has a Diamond Pickaxe with restored durability.

- [ ] **Step 4: Verify negative case — diamonds no longer repair diamond pickaxe**

Replace Gold Ingots with Diamonds.

Expected: The anvil rejects the combination. No output, "no repair possible" indicator.

- [ ] **Step 5: Confirm Mixin output in logs (optional sanity check)**

Stop the client. Check `run/logs/latest.log` for any Mixin error or warning. There should be **none** related to `repair_override`. If you see warnings about missing target methods, the obfuscation mapping is off — diagnose by checking the refmap at `build/tmp/compileJava/compiledRefMap.json`.

- [ ] **Step 6: Commit a marker for Phase 1 completion**

```bash
git commit --allow-empty -m "milestone: Phase 1 complete — Mixin core verified end-to-end"
```

---

### Task 11: Code review checkpoint — Phase 1

**Files:** none (review only)

- [ ] **Step 1: Dispatch the code-reviewer agent**

Launch `superpowers:code-reviewer` agent with this prompt:

> Review Phase 1 of the RepairOverride Forge mod. Spec is at `docs/2026-05-14-repair-override-design.md`. Plan is at `docs/plans/2026-05-14-repair-override-plan.md`. Focus on:
> 1. Are the three Mixins (`ItemMixin`, `TieredItemMixin`, `ArmorItemMixin`) correctly targeting Forge 1.20.1 + Parchment 2023.09.03 with the right method signature for `isValidRepairItem`?
> 2. Is the refmap setup in `build.gradle` and `repair_override.mixins.json` consistent (same filename, correct package)?
> 3. Any concurrency or class-loading issues with the static `RepairOverrideRegistry` stub?
> 4. Anything that would break when we replace the stub with a datapack-driven registry in Phase 2?

- [ ] **Step 2: Address review findings**

If the reviewer flags issues, fix them as small follow-up commits. Re-run `./gradlew compileJava` after each fix.

If review is clean, proceed to Phase 2.

---

# PHASE 2 — Datapack loader

**Goal:** Replace the hardcoded stub registry with a real datapack-driven implementation. Validate with at least three overrides: `diamond_pickaxe` (replacement of vanilla), `trident` (item with no native repair ingredient), `elytra` (tag-based ingredient).

---

### Task 12: Replace the registry with a real, thread-safe implementation

**Files:**
- Modify: `RepairOverride/src/main/java/net/denlille/repair_override/data/RepairOverrideRegistry.java`

- [ ] **Step 1: Rewrite the registry**

Replace the entire contents with:

```java
package net.denlille.repair_override.data;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

public final class RepairOverrideRegistry {

    private static volatile Map<Item, Ingredient> OVERRIDES = Map.of();

    private RepairOverrideRegistry() {}

    public static @Nullable Ingredient get(Item item) {
        return OVERRIDES.get(item);
    }

    public static void replaceAll(Map<Item, Ingredient> newOverrides) {
        OVERRIDES = Map.copyOf(newOverrides);
    }

    public static int size() {
        return OVERRIDES.size();
    }
}
```

- [ ] **Step 2: Compile**

```bash
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew compileJava
```

Expected: `BUILD SUCCESSFUL`. (The Mixins still call `RepairOverrideRegistry.get(...)` — signature unchanged.)

- [ ] **Step 3: Commit**

```bash
git add src/main/java/net/denlille/repair_override/data/RepairOverrideRegistry.java
git commit -m "refactor: replace hardcoded registry with thread-safe volatile map"
```

---

### Task 13: Create the `RepairOverrideLoader`

**Files:**
- Create: `RepairOverride/src/main/java/net/denlille/repair_override/data/RepairOverrideLoader.java`

- [ ] **Step 1: Write the loader**

Path: `C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/src/main/java/net/denlille/repair_override/data/RepairOverrideLoader.java`

Content:

```java
package net.denlille.repair_override.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import net.denlille.repair_override.RepairOverride;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.Map;

public class RepairOverrideLoader extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public RepairOverrideLoader() {
        super(GSON, "repair_overrides");
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> parsed,
                         ResourceManager resourceManager,
                         ProfilerFiller profiler) {
        Map<Item, Ingredient> result = new HashMap<>();

        for (Map.Entry<ResourceLocation, JsonElement> entry : parsed.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            try {
                JsonObject json = GsonHelper.convertToJsonObject(entry.getValue(), "top element");
                String itemIdStr = GsonHelper.getAsString(json, "item");
                ResourceLocation itemId = new ResourceLocation(itemIdStr);

                Item item = ForgeRegistries.ITEMS.getValue(itemId);
                if (item == null || !ForgeRegistries.ITEMS.containsKey(itemId)) {
                    RepairOverride.LOGGER.debug("[RepairOverride] Skip: item '{}' not registered (from {})", itemIdStr, fileId);
                    continue;
                }
                if (!item.canBeDepleted()) {
                    RepairOverride.LOGGER.warn("[RepairOverride] Skip: item '{}' is not damageable (from {})", itemIdStr, fileId);
                    continue;
                }

                JsonElement ingredientJson = json.get("ingredient");
                if (ingredientJson == null) {
                    RepairOverride.LOGGER.error("[RepairOverride] Missing 'ingredient' field in {}", fileId);
                    continue;
                }
                Ingredient ingredient = Ingredient.fromJson(ingredientJson, false);

                if (result.containsKey(item)) {
                    RepairOverride.LOGGER.warn("[RepairOverride] Conflict: '{}' overridden by '{}'", itemIdStr, fileId);
                }
                result.put(item, ingredient);
            } catch (JsonSyntaxException | IllegalArgumentException ex) {
                RepairOverride.LOGGER.error("[RepairOverride] Failed to parse {}: {}", fileId, ex.getMessage());
            }
        }

        RepairOverrideRegistry.replaceAll(result);
        RepairOverride.LOGGER.info("[RepairOverride] Loaded {} override(s)", result.size());
    }
}
```

- [ ] **Step 2: Compile**

```bash
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew compileJava
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 3: Commit**

```bash
git add src/main/java/net/denlille/repair_override/data/RepairOverrideLoader.java
git commit -m "feat: add RepairOverrideLoader (SimpleJsonResourceReloadListener)"
```

---

### Task 14: Hook `AddReloadListenerEvent`

**Files:**
- Create: `RepairOverride/src/main/java/net/denlille/repair_override/event/RegisterEventHandler.java`
- Modify: `RepairOverride/src/main/java/net/denlille/repair_override/RepairOverride.java`

- [ ] **Step 1: Write the event handler class**

Path: `C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/src/main/java/net/denlille/repair_override/event/RegisterEventHandler.java`

Content:

```java
package net.denlille.repair_override.event;

import net.denlille.repair_override.RepairOverride;
import net.denlille.repair_override.data.RepairOverrideLoader;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RepairOverride.MODID)
public class RegisterEventHandler {

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new RepairOverrideLoader());
        RepairOverride.LOGGER.info("[RepairOverride] Registered datapack reload listener");
    }
}
```

The `@Mod.EventBusSubscriber` annotation auto-registers static `@SubscribeEvent` methods on the Forge `MinecraftForge.EVENT_BUS` (the default `bus` value).

- [ ] **Step 2: Verify no main-class change is needed**

The `@Mod.EventBusSubscriber` annotation handles registration. Confirm `RepairOverride.java` doesn't need editing.

- [ ] **Step 3: Compile**

```bash
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew compileJava
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 4: Commit**

```bash
git add src/main/java/net/denlille/repair_override/event/RegisterEventHandler.java
git commit -m "feat: register RepairOverrideLoader on AddReloadListenerEvent"
```

---

### Task 15: Ship a test datapack inside the mod

**Files:**
- Create: `RepairOverride/src/main/resources/data/repair_override/repair_overrides/diamond_pickaxe.json`
- Create: `RepairOverride/src/main/resources/data/repair_override/repair_overrides/trident.json`
- Create: `RepairOverride/src/main/resources/data/repair_override/repair_overrides/elytra.json`

These three files validate the three key scenarios: replacement, adding-to-non-repairable, and tag-based.

- [ ] **Step 1: Write `diamond_pickaxe.json`**

Path: `C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/src/main/resources/data/repair_override/repair_overrides/diamond_pickaxe.json`

Content:

```json
{
  "item": "minecraft:diamond_pickaxe",
  "ingredient": { "item": "minecraft:gold_ingot" }
}
```

- [ ] **Step 2: Write `trident.json`**

Path: `C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/src/main/resources/data/repair_override/repair_overrides/trident.json`

Content:

```json
{
  "item": "minecraft:trident",
  "ingredient": [
    { "item": "minecraft:prismarine_shard" },
    { "item": "minecraft:nautilus_shell" }
  ]
}
```

- [ ] **Step 3: Write `elytra.json`**

Path: `C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/src/main/resources/data/repair_override/repair_overrides/elytra.json`

Content:

```json
{
  "item": "minecraft:elytra",
  "ingredient": { "tag": "forge:leather" }
}
```

Note: `forge:leather` is a standard Forge tag that includes `minecraft:leather` and modded leather equivalents. If Forge does not provide this tag (it does in 1.20.1, but verify if behavior is odd), swap to `{ "item": "minecraft:leather" }` for testing.

- [ ] **Step 4: Commit**

```bash
git add src/main/resources/data/repair_override/repair_overrides/
git commit -m "feat: ship default test datapack with three overrides"
```

---

### Task 16: In-game verification — Phase 2 acceptance test

**Files:** none (manual test)

- [ ] **Step 1: Launch dev client and create a Creative world**

```bash
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew runClient
```

Wait for `[RepairOverride] Registered datapack reload listener` and then `[RepairOverride] Loaded 3 override(s)` in the log. If you only see `Loaded 0`, the datapack folder is not being scanned — check the `data/repair_override/repair_overrides/` path inside the built resources at `build/resources/main/data/...`.

- [ ] **Step 2: Test replacement (Diamond Pickaxe + Gold)**

Same as Phase 1 Task 10 Step 3. Result: anvil accepts. Then test with diamonds: anvil rejects (replacement mode).

- [ ] **Step 3: Test adding to non-repairable item (Trident)**

Give yourself a damaged Trident (throw it a few times into water/ground) and a stack of Prismarine Shards.

In the anvil: Trident left, Prismarine Shards right. Expected: anvil accepts and repairs. Then test with Nautilus Shells: also works (the JSON specified an array of two alternatives).

Then test with anything else (e.g., diamond): rejected.

- [ ] **Step 4: Test tag-based ingredient (Elytra + leather)**

Damaged Elytra + Leather in the anvil. Expected: accepted and repaired.

- [ ] **Step 5: Test `/reload`**

In-game, run `/reload`. Watch the log: a fresh `[RepairOverride] Loaded 3 override(s)` should appear. Repair behavior should remain identical.

- [ ] **Step 6: Test conflict logging**

In `run/saves/<your_world>/datapacks/`, create a folder named `test_conflict/`. Inside, create:

```
test_conflict/
├── pack.mcmeta
└── data/test/repair_overrides/trident.json
```

`pack.mcmeta` content:

```json
{ "pack": { "pack_format": 15, "description": "Conflict test" } }
```

`trident.json` content (overrides trident again):

```json
{
  "item": "minecraft:trident",
  "ingredient": { "item": "minecraft:emerald" }
}
```

In-game: `/reload`. Expected log line: `[RepairOverride] Conflict: 'minecraft:trident' overridden by 'test:repair_overrides/trident'`. In the anvil, Trident now requires Emerald (last-loaded wins).

- [ ] **Step 7: Commit a Phase 2 milestone marker**

```bash
git commit --allow-empty -m "milestone: Phase 2 complete — datapack loader verified"
```

---

### Task 17: Code review checkpoint — Phase 2

**Files:** none (review only)

- [ ] **Step 1: Dispatch the code-reviewer agent**

Launch `superpowers:code-reviewer` with:

> Review Phase 2 of RepairOverride. Spec at `docs/2026-05-14-repair-override-design.md`, plan at `docs/plans/2026-05-14-repair-override-plan.md`. Focus on:
> 1. Thread safety of `RepairOverrideRegistry` (volatile + `Map.copyOf` snapshot).
> 2. `RepairOverrideLoader`: correctness of `Ingredient.fromJson`, JSON validation, error handling.
> 3. Event subscription side (mod bus vs. forge bus) for `AddReloadListenerEvent` — verify it's on the correct bus.
> 4. Possible classloader / static init issues.
> 5. Datapack folder path `data/<ns>/repair_overrides` — confirm `SimpleJsonResourceReloadListener` scans the right location.

- [ ] **Step 2: Address review findings**

Fix any issues as small follow-up commits. Re-run `./gradlew compileJava` after each.

If clean, proceed to Phase 3.

---

# PHASE 3 — Config TOML + polish

**Goal:** Add the `debug` config toggle, wire DEBUG logs through it, add final validation polish, and (optionally) implement client packet sync if dedicated-server compat is needed. Final acceptance test is against Quality Equipment's Reforging Station.

---

### Task 18: Add `ModConfigs` with `debug` flag

**Files:**
- Create: `RepairOverride/src/main/java/net/denlille/repair_override/config/ModConfigs.java`
- Modify: `RepairOverride/src/main/java/net/denlille/repair_override/RepairOverride.java`

- [ ] **Step 1: Write `ModConfigs.java`**

Path: `C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/src/main/java/net/denlille/repair_override/config/ModConfigs.java`

Content:

```java
package net.denlille.repair_override.config;

import net.minecraftforge.common.ForgeConfigSpec;
import org.apache.commons.lang3.tuple.Pair;

public final class ModConfigs {

    public static final ForgeConfigSpec COMMON_SPEC;
    public static final Common COMMON;

    static {
        Pair<Common, ForgeConfigSpec> pair = new ForgeConfigSpec.Builder().configure(Common::new);
        COMMON = pair.getLeft();
        COMMON_SPEC = pair.getRight();
    }

    private ModConfigs() {}

    public static class Common {
        public final ForgeConfigSpec.BooleanValue debug;

        Common(ForgeConfigSpec.Builder builder) {
            this.debug = builder
                    .comment("Enable debug logging for repair overrides.")
                    .define("debug", false);
        }
    }
}
```

- [ ] **Step 2: Register the config in the main class**

In `RepairOverride.java`, add imports and update the constructor:

```java
import net.denlille.repair_override.config.ModConfigs;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
```

In the constructor, after `MinecraftForge.EVENT_BUS.register(this);`, add:

```java
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, ModConfigs.COMMON_SPEC);
```

The final constructor should look like:

```java
public RepairOverride() {
    IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
    modEventBus.addListener(this::commonSetup);
    MinecraftForge.EVENT_BUS.register(this);
    ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, ModConfigs.COMMON_SPEC);
    LOGGER.info("[RepairOverride] Mod constructor called");
}
```

- [ ] **Step 3: Compile**

```bash
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew compileJava
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 4: Commit**

```bash
git add src/main/java/net/denlille/repair_override/config/ModConfigs.java src/main/java/net/denlille/repair_override/RepairOverride.java
git commit -m "feat: add COMMON config with debug toggle"
```

---

### Task 19: Gate DEBUG logs on `debug` config

**Files:**
- Modify: `RepairOverride/src/main/java/net/denlille/repair_override/data/RepairOverrideLoader.java`
- Modify: `RepairOverride/src/main/java/net/denlille/repair_override/mixin/ItemMixin.java`
- Modify: `RepairOverride/src/main/java/net/denlille/repair_override/mixin/TieredItemMixin.java`
- Modify: `RepairOverride/src/main/java/net/denlille/repair_override/mixin/ArmorItemMixin.java`

- [ ] **Step 1: Add per-override DEBUG logs at load time**

In `RepairOverrideLoader.apply(...)`, just before the line `result.put(item, ingredient);`, add:

```java
                if (ModConfigs.COMMON.debug.get()) {
                    RepairOverride.LOGGER.debug("[RepairOverride] {} <- {}", itemIdStr, ingredientJson);
                }
```

Add the import at the top:

```java
import net.denlille.repair_override.config.ModConfigs;
```

- [ ] **Step 2: Add runtime DEBUG log in all three Mixins**

In each of `ItemMixin`, `TieredItemMixin`, `ArmorItemMixin`, modify the method body to:

```java
    @Inject(method = "isValidRepairItem", at = @At("HEAD"), cancellable = true)
    private void repair_override$applyOverride(ItemStack toRepair, ItemStack repair,
                                                CallbackInfoReturnable<Boolean> cir) {
        Ingredient override = RepairOverrideRegistry.get(toRepair.getItem());
        if (override == null) return;

        boolean result = override.test(repair);
        if (ModConfigs.COMMON.debug.get()) {
            RepairOverride.LOGGER.debug("[RepairOverride] {} + {} = {}",
                    toRepair.getItem(), repair.getItem(), result);
        }
        cir.setReturnValue(result);
    }
```

Add the imports at the top of each Mixin file:

```java
import net.denlille.repair_override.RepairOverride;
import net.denlille.repair_override.config.ModConfigs;
```

- [ ] **Step 3: Compile**

```bash
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew compileJava
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 4: Commit**

```bash
git add src/main/java/net/denlille/repair_override/data/RepairOverrideLoader.java src/main/java/net/denlille/repair_override/mixin/
git commit -m "feat: gate DEBUG logs on debug config flag"
```

---

### Task 20: Verify config + DEBUG logging in-game

**Files:** none (manual test)

- [ ] **Step 1: Launch and verify default (debug=false)**

```bash
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew runClient
```

Confirm the config file is generated at `run/config/repair_override-common.toml` after first launch. It should contain `debug = false`.

In the log, `[RepairOverride] Loaded 3 override(s)` should appear, but **no** per-override `<-` lines. Use the anvil — no per-match log lines should appear either.

- [ ] **Step 2: Enable debug and verify verbose logs**

Stop the client. Edit `run/config/repair_override-common.toml` and set `debug = true`. Launch again.

Now `/reload` and verify per-override log lines:

```
[RepairOverride] minecraft:diamond_pickaxe <- {"item":"minecraft:gold_ingot"}
[RepairOverride] minecraft:trident <- [{...},{...}]
[RepairOverride] minecraft:elytra <- {"tag":"forge:leather"}
```

Put a Diamond Pickaxe + Gold in the anvil: a per-match log should appear:

```
[RepairOverride] minecraft:diamond_pickaxe + minecraft:gold_ingot = true
```

- [ ] **Step 3: Commit a marker**

```bash
git commit --allow-empty -m "test: config and DEBUG logging verified"
```

---

### Task 21: Quality Equipment integration test (THE critical test)

**Files:** none (manual test, requires Quality Equipment in dev runtime)

This is the test that justifies the entire mod's existence.

- [ ] **Step 1: Add Quality Equipment to the dev runtime**

Copy the JAR into the dev mods folder:

```bash
mkdir -p "C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/run/mods"
cp "C:/Users/antoi/curseforge/minecraft/Instances/Prodigium Reforged 1.20 port/mods/quality_equipment-1.6-forge_neoforge-1.20.1.jar" \
   "C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride/run/mods/"
```

- [ ] **Step 2: Launch and verify both mods load**

```bash
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew runClient
```

In the log, both `[RepairOverride] Loaded 3 override(s)` and Quality Equipment's startup messages should appear, with no Mixin errors.

- [ ] **Step 3: Build a Reforging Station and test the Trident case**

In-game:
- Give yourself a Reforging Station (Quality Equipment block; check JEI for the recipe).
- Give yourself a Trident with a quality (Quality Equipment auto-applies qualities to tools — pick one up from a kill or use commands).
- Give yourself Prismarine Shards.

Open the Reforging Station. Place: Trident in equipment slot, Prismarine Shard in material slot.

Expected: The Reforging Station **accepts** the combination and offers to reforge the quality. Without RepairOverride, it would reject because Trident has no native repair ingredient. This is the proof that the deep Mixin path works through Quality Equipment.

- [ ] **Step 4: Test the override case (Diamond Pickaxe + Gold)**

Same procedure with a Diamond Pickaxe + Gold Ingot. Expected: Reforging Station accepts (using our override).

Then try Diamond Pickaxe + Diamond. Expected: Reforging Station **rejects** (replacement mode, vanilla diamond no longer counts).

- [ ] **Step 5: Commit Phase 3 milestone**

```bash
git commit --allow-empty -m "milestone: Phase 3 complete — verified against Quality Equipment"
```

---

### Task 22: Final code review

**Files:** none (review only)

- [ ] **Step 1: Dispatch the code-reviewer agent**

Launch `superpowers:code-reviewer` with:

> Final review of RepairOverride before release. Spec at `docs/2026-05-14-repair-override-design.md`. Look at the entire `src/main/` tree. Focus on:
> 1. Production-readiness: error handling, edge cases (missing item field, malformed JSON, empty ingredient, non-damageable target).
> 2. Mixin correctness for all three classes — any way an override might fail to apply when expected.
> 3. Code style: naming, comments (only where non-obvious), no dead code.
> 4. Resource leaks, classloader issues, init order assumptions.
> 5. Compatibility risks with TerraBlender, Apotheosis, Tinkers' Construct, or other common Forge mods.

- [ ] **Step 2: Address findings**

Fix as follow-up commits. Re-run `compileJava` and the Quality Equipment test (Task 21 Step 3) after substantial changes.

---

### Task 23: JAR build — ON USER REQUEST ONLY

**Files:** none (build only)

Do NOT run this automatically. Wait for the user to explicitly request a JAR build.

- [ ] **Step 1: When user asks for the JAR**

```bash
cd "C:/Users/antoi/Desktop/prodigium/Minecraft mods/RepairOverride"
JAVA_HOME="C:/Users/antoi/.gradle/jdks/eclipse_adoptium-17-amd64-windows/jdk-17.0.17+10" ./gradlew build
```

Expected: `BUILD SUCCESSFUL`. Output JAR at `build/libs/repair_override-0.1.0-1.20.1.jar`.

- [ ] **Step 2: Inform the user of the output path**

Report back the JAR location and remind them that the test datapack is bundled inside (they can override by shipping their own datapack in their world).

---

## Phase Summary

| Phase | Deliverable | Acceptance |
|---|---|---|
| 1 | Mixin core + hardcoded test | Diamond pickaxe repairs with gold, not diamond, in vanilla anvil |
| 2 | Datapack loader + 3 example overrides | `/reload` works; Trident repairable; tag-based Elytra repairable |
| 3 | Config TOML + Quality Equipment validation | Reforging Station accepts Trident + Prismarine; `debug=true` produces verbose logs |
