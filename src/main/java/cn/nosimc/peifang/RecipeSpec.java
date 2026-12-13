package cn.nosimc.peifang;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.plugin.Plugin;

final class RecipeSpec {
    final String id;
    final boolean exact;
    private final ItemStack result;
    private final ItemStack[] matrix;
    private final GridLayout layout;

    RecipeSpec(String id, ItemStack result, ItemStack[] matrix, boolean exact) {
        if (id == null || !id.matches("[a-z0-9_-]{1,48}"))
            throw new IllegalArgumentException("配方ID只能使用小写字母、数字、下划线或短横线，最长48位。");
        if (empty(result) || result.getAmount() < 1 || result.getAmount() > result.getMaxStackSize())
            throw new IllegalArgumentException("请选择有效成品，数量不能超过该物品的堆叠上限。");
        if (matrix == null || matrix.length != 9) throw new IllegalArgumentException("材料必须是九个格子。");
        this.id = id; this.exact = exact; this.result = result.clone();
        this.matrix = new ItemStack[9];
        boolean[] occupied = new boolean[9];
        for (int i = 0; i < 9; i++) if (!empty(matrix[i])) {
            this.matrix[i] = matrix[i].asOne(); occupied[i] = true;
        }
        this.layout = GridLayout.of(occupied);
    }

    static boolean empty(ItemStack stack) { return stack == null || stack.getType().isAir(); }
    ItemStack result() { return result.clone(); }
    ItemStack ingredient(int index) { return matrix[index] == null ? null : matrix[index].clone(); }
    ItemStack[] matrix() {
        ItemStack[] copy = new ItemStack[9];
        for (int i = 0; i < 9; i++) copy[i] = ingredient(i);
        return copy;
    }
    NamespacedKey key(Plugin plugin) { return new NamespacedKey(plugin, id); }

    ShapedRecipe toBukkit(Plugin plugin) {
        ShapedRecipe recipe = new ShapedRecipe(key(plugin), result());
        recipe.shape(layout.shape());
        recipe.setGroup("peifang");
        for (int i = 0; i < 9; i++) if (matrix[i] != null) {
            RecipeChoice choice = exact ? new RecipeChoice.ExactChoice(matrix[i].clone())
                : new RecipeChoice.MaterialChoice(matrix[i].getType());
            recipe.setIngredient((char) ('A' + i), choice);
        }
        return recipe;
    }

    boolean sameIngredients(RecipeSpec other) {
        if (layout.width != other.layout.width || layout.height != other.layout.height) return false;
        return sameIngredients(other, false) || sameIngredients(other, true);
    }

    private boolean sameIngredients(RecipeSpec other, boolean mirror) {
        for (int y = 0; y < layout.height; y++) for (int x = 0; x < layout.width; x++) {
            int a = layout.cell(x, y, false), b = other.layout.cell(x, y, mirror);
            if ((a < 0) != (b < 0)) return false;
            if (a >= 0 && (exact && other.exact ? !matrix[a].isSimilar(other.matrix[b]) : matrix[a].getType() != other.matrix[b].getType())) return false;
        }
        return true;
    }
}
