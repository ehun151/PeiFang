package cn.nosimc.peifang;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Registry writes run on the global scheduler; readers see an immutable snapshot. */
final class RecipeStore {
    private final PeifangPlugin plugin;
    private final Path file;
    private volatile Map<String, RecipeSpec> recipes = Map.of();

    RecipeStore(PeifangPlugin plugin) {
        this.plugin = plugin;
        this.file = plugin.getDataFolder().toPath().resolve("recipes.yml");
    }

    List<RecipeSpec> list() { return List.copyOf(recipes.values()); }
    RecipeSpec get(String id) { return recipes.get(id); }

    void load() throws IOException, InvalidConfigurationException {
        if (!Files.exists(file)) { persist(Map.of()); return; }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(file.toFile());
        if (yaml.getInt("schema-version", 1) != 1) throw new IOException("不支持此配方文件版本。");
        Map<String, RecipeSpec> next = new LinkedHashMap<>();
        ConfigurationSection root = yaml.getConfigurationSection("recipes");
        if (root == null && yaml.contains("recipes")) throw new IOException("recipes 必须是配置节。");
        if (root != null) for (String id : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(id);
            if (section == null) throw new IOException("无效的配方配置：" + id);
            ItemStack[] matrix = new ItemStack[9];
            for (int i = 0; i < 9; i++) matrix[i] = section.getItemStack("matrix." + i);
            RecipeSpec spec = new RecipeSpec(id, section.getItemStack("result"), matrix, section.getBoolean("exact", true));
            validateDuplicate(next, spec);
            next.put(id, spec);
        }
        List<RecipeSpec> registered = new ArrayList<>();
        try {
            for (RecipeSpec spec : next.values()) {
                if (!Bukkit.addRecipe(spec.toBukkit(plugin))) throw new IllegalStateException("注册配方失败：" + spec.id);
                registered.add(spec);
            }
        } catch (RuntimeException error) {
            for (RecipeSpec spec : registered) Bukkit.removeRecipe(spec.key(plugin));
            throw error;
        }
        recipes = Collections.unmodifiableMap(next);
    }

    void save(RecipeSpec next, RecipeSpec expected) throws IOException {
        RecipeSpec old = recipes.get(next.id);
        if (old != expected) throw new IllegalStateException("此配方已被另一位管理员修改，请重新打开编辑。");
        validateDuplicate(recipes, next);
        if (!Bukkit.getWorlds().isEmpty()) {
            var existing = Bukkit.getCraftingRecipe(next.matrix(), Bukkit.getWorlds().getFirst());
            if (existing != null && (!(existing instanceof org.bukkit.Keyed keyed) || old == null || !keyed.getKey().equals(old.key(plugin))))
                throw new IllegalArgumentException("此材料摆法已被服务端其他配方占用，请更换材料或排列。");
        }
        Map<String, RecipeSpec> changed = new LinkedHashMap<>(recipes);
        changed.put(next.id, next);
        if (old != null) Bukkit.removeRecipe(old.key(plugin));
        try {
            if (!Bukkit.addRecipe(next.toBukkit(plugin))) throw new IllegalStateException("服务端拒绝注册配方。");
            persist(changed);
        } catch (IOException | RuntimeException error) {
            Bukkit.removeRecipe(next.key(plugin));
            if (old != null) restore(old);
            throw error;
        }
        recipes = Collections.unmodifiableMap(changed);
    }

    void delete(RecipeSpec expected) throws IOException {
        if (recipes.get(expected.id) != expected) throw new IllegalStateException("此配方已被修改，请重新打开。");
        Map<String, RecipeSpec> changed = new LinkedHashMap<>(recipes);
        changed.remove(expected.id);
        Bukkit.removeRecipe(expected.key(plugin));
        try { persist(changed); }
        catch (IOException | RuntimeException error) { restore(expected); throw error; }
        recipes = Collections.unmodifiableMap(changed);
    }

    void unregister() { for (RecipeSpec spec : recipes.values()) Bukkit.removeRecipe(spec.key(plugin)); }

    private void restore(RecipeSpec spec) {
        if (!Bukkit.addRecipe(spec.toBukkit(plugin))) plugin.getLogger().severe("回滚配方失败：" + spec.id);
    }

    private static void validateDuplicate(Map<String, RecipeSpec> entries, RecipeSpec spec) {
        for (RecipeSpec other : entries.values()) if (!other.id.equals(spec.id) && spec.sameIngredients(other))
            throw new IllegalArgumentException("材料排列与配方 " + other.id + " 重复，请编辑原配方或更换材料。");
    }

    private void persist(Map<String, RecipeSpec> entries) throws IOException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("schema-version", 1);
        yaml.createSection("recipes");
        for (RecipeSpec spec : entries.values()) {
            String base = "recipes." + spec.id + ".";
            yaml.set(base + "result", spec.result()); yaml.set(base + "exact", spec.exact);
            for (int i = 0; i < 9; i++) yaml.set(base + "matrix." + i, spec.ingredient(i));
        }
        Files.createDirectories(file.getParent());
        Path temporary = file.resolveSibling("recipes.yml.tmp");
        Files.writeString(temporary, yaml.saveToString(), StandardCharsets.UTF_8);
        try { Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
        catch (AtomicMoveNotSupportedException ignored) { Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING); }
    }
}
