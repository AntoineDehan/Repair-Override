package net.denlille.repair_override.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import net.denlille.repair_override.RepairOverride;
import net.denlille.repair_override.config.ModConfigs;
import net.minecraft.ResourceLocationException;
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
        Map<Item, ResourceLocation> sources = new HashMap<>();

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
                Ingredient ingredient = Ingredient.fromJson(ingredientJson, true);
                if (ingredient.isEmpty()) {
                    RepairOverride.LOGGER.warn("[RepairOverride] Ingredient is empty for '{}' (from {}): item will become non-repairable", itemIdStr, fileId);
                }

                if (ModConfigs.COMMON.debug.get()) {
                    RepairOverride.LOGGER.debug("[RepairOverride] {} <- {}", itemIdStr, ingredientJson);
                }

                ResourceLocation previousFile = sources.get(item);
                if (previousFile != null) {
                    RepairOverride.LOGGER.warn("[RepairOverride] Conflict on '{}': '{}' overrides '{}'", itemIdStr, fileId, previousFile);
                }
                sources.put(item, fileId);
                result.put(item, ingredient);
            } catch (ResourceLocationException ex) {
                RepairOverride.LOGGER.error("[RepairOverride] Invalid resource location in {}: {}", fileId, ex.getMessage());
            } catch (JsonSyntaxException ex) {
                RepairOverride.LOGGER.error("[RepairOverride] Malformed JSON in {}: {}", fileId, ex.getMessage());
            } catch (IllegalArgumentException ex) {
                RepairOverride.LOGGER.error("[RepairOverride] Validation failed in {}: {}", fileId, ex.getMessage());
            }
        }

        RepairOverrideRegistry.replaceAll(result);
        RepairOverride.LOGGER.info("[RepairOverride] Loaded {} override(s)", result.size());
    }
}
