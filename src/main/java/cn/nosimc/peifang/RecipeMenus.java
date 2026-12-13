package cn.nosimc.peifang;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

/** All GUI items are templates. No event ever transfers a preview into a player's inventory. */
final class RecipeMenus implements Listener {
    private static final int[] GRID = {10, 11, 12, 19, 20, 21, 28, 29, 30};
    private final PeifangPlugin plugin;
    private final RecipeStore store;

    RecipeMenus(PeifangPlugin plugin, RecipeStore store) { this.plugin = plugin; this.store = store; }

    private enum Screen { BROWSE, RESULT, INGREDIENTS, DETAIL, DELETE }
    private static final class Draft {
        final String id;
        final RecipeSpec expected;
        ItemStack result;
        final ItemStack[] matrix;
        boolean exact;
        Draft(String id, RecipeSpec expected) {
            this.id = id; this.expected = expected;
            result = expected == null ? null : expected.result();
            matrix = expected == null ? new ItemStack[9] : expected.matrix();
            exact = expected == null || expected.exact;
        }
    }

    private final class Menu implements InventoryHolder {
        final UUID owner;
        final Screen screen;
        final boolean admin;
        final Inventory inventory;
        int page;
        int selected;
        boolean busy;
        Draft draft;
        RecipeSpec viewed;
        List<RecipeSpec> entries = List.of();
        Menu(Player player, Screen screen, boolean admin, int size, String title) {
            owner = player.getUniqueId(); this.screen = screen; this.admin = admin;
            inventory = Bukkit.createInventory(this, size, Component.text(title));
        }
        @Override public Inventory getInventory() { return inventory; }
        RecipeMenus getOuter() { return RecipeMenus.this; }
    }

    void closeAll() {
        for (Player player : Bukkit.getOnlinePlayers()) if (menu(player.getOpenInventory().getTopInventory()) != null) player.closeInventory();
    }

    void browse(Player player, boolean admin, int requestedPage) {
        List<RecipeSpec> entries = store.list();
        int pages = Math.max(1, (entries.size() + 44) / 45);
        int page = Math.max(0, Math.min(requestedPage, pages - 1));
        Menu menu = new Menu(player, Screen.BROWSE, admin, 54, (admin ? "配方管理" : "合成配方图鉴") + " · " + (page + 1) + "/" + pages);
        menu.entries = entries; menu.page = page;
        for (int slot = 0; slot < 45 && page * 45 + slot < entries.size(); slot++) {
            RecipeSpec spec = entries.get(page * 45 + slot);
            menu.inventory.setItem(slot, decorate(spec.result(), "配方ID：" + spec.id,
                admin ? "左键编辑 · Shift+右键删除" : "左键查看 3×3 材料摆法"));
        }
        for (int slot = 45; slot < 54; slot++) menu.inventory.setItem(slot, filler());
        if (page > 0) menu.inventory.setItem(45, button(Material.ARROW, "上一页"));
        if (page + 1 < pages) menu.inventory.setItem(53, button(Material.ARROW, "下一页"));
        menu.inventory.setItem(49, admin ? button(Material.CRAFTING_TABLE, "新建配方", "先选成品，再摆放 3×3 材料")
            : button(Material.BOOK, "自定义配方图鉴", "这里展示本插件保存的所有自定义配方", "在原版工作台中按图摆放即可合成"));
        menu.inventory.setItem(50, button(Material.BARRIER, "关闭"));
        if (entries.isEmpty()) menu.inventory.setItem(22, button(Material.PAPER, "暂无自定义配方", admin ? "点击下方工作台创建第一个配方" : "请等待管理员添加配方"));
        player.openInventory(menu.inventory);
    }

    void create(Player player, String id) { result(player, new Draft(id, null), 0); }

    private void result(Player player, Draft draft, int page) {
        Menu menu = new Menu(player, Screen.RESULT, true, 27, "设置合成成品 · " + draft.id);
        menu.draft = draft; menu.page = page;
        fill(menu); renderResult(menu);
        player.openInventory(menu.inventory);
    }

    private void renderResult(Menu menu) {
        menu.inventory.setItem(4, button(Material.BOOK, "第一步：选择合成成品", "点击背包物品复制成品样板（不消耗物品）", "也可拿着物品点击中央成品格", "保留名称、附魔、自定义模型和数据"));
        menu.inventory.setItem(11, button(Material.RED_DYE, "减少产出数量", "左键 -1 · Shift+左键 -10"));
        menu.inventory.setItem(13, RecipeSpec.empty(menu.draft.result) ? button(Material.ITEM_FRAME, "请选择成品", "点击背包中的物品", "右键此格清空样板") : menu.draft.result.clone());
        menu.inventory.setItem(15, button(Material.LIME_DYE, "增加产出数量", "左键 +1 · Shift+左键 +10", "最大不超过该物品的堆叠上限"));
        menu.inventory.setItem(18, button(Material.ARROW, "返回配方管理", "放弃本次未保存的修改"));
        menu.inventory.setItem(22, button(Material.CRAFTING_TABLE, "下一步：设置 3×3 材料"));
        menu.inventory.setItem(26, button(Material.BARRIER, "关闭并放弃修改"));
    }

    private void ingredients(Player player, Draft draft, int page) {
        Menu menu = new Menu(player, Screen.INGREDIENTS, true, 45, "设置 3×3 合成材料");
        menu.draft = draft; menu.page = page;
        fill(menu); renderIngredients(menu);
        player.openInventory(menu.inventory);
    }

    private void renderIngredients(Menu menu) {
        for (int i = 0; i < 9; i++) {
            ItemStack sample = menu.draft.matrix[i];
            menu.inventory.setItem(GRID[i], RecipeSpec.empty(sample) ? button(i == menu.selected ? Material.LIME_STAINED_GLASS_PANE : Material.WHITE_STAINED_GLASS_PANE,
                (i == menu.selected ? "当前选择：" : "选择材料格：") + (i / 3 + 1) + "行" + (i % 3 + 1) + "列", "先点此格，再点背包材料", "右键清空 · 也可用鼠标样板拖放") : sample.clone());
        }
        menu.inventory.setItem(4, button(Material.BOOK, "第二步：摆放合成材料", "选择左侧格子，再点击背包物品复制样板", "每格每次合成消耗 1 个材料", "可拖动鼠标中的样板填充多个材料格", "当前选择：" + (menu.selected / 3 + 1) + "行" + (menu.selected % 3 + 1) + "列"));
        menu.inventory.setItem(23, button(Material.ARROW, "合成得到 →"));
        menu.inventory.setItem(24, menu.draft.result.clone());
        menu.inventory.setItem(36, button(Material.ARROW, "上一步：调整成品", "当前材料摆法会保留"));
        menu.inventory.setItem(38, button(Material.COMPARATOR, "匹配模式：" + (menu.draft.exact ? "精确物品" : "仅物品类型"),
            menu.draft.exact ? "要求材料名称、附魔及自定义数据相同" : "只检查材料类型，忽略名称和其他数据", "点击切换（默认精确物品）"));
        menu.inventory.setItem(40, button(Material.BARRIER, "清空全部材料"));
        menu.inventory.setItem(43, button(Material.LIME_CONCRETE, "保存并启用配方", "保存后立即可以在原版工作台中合成", "排列规则与原版相同，可平移和水平镜像"));
        menu.inventory.setItem(44, button(Material.OAK_DOOR, "关闭并放弃修改"));
    }

    private void detail(Player player, RecipeSpec spec, int page) {
        Menu menu = new Menu(player, Screen.DETAIL, false, 45, "配方详情 · " + spec.id);
        menu.viewed = spec; menu.page = page;
        fill(menu);
        for (int i = 0; i < 9; i++) menu.inventory.setItem(GRID[i], spec.ingredient(i));
        menu.inventory.setItem(4, button(Material.BOOK, "工作台合成摆法", "按左侧 3×3 摆放材料，每格每次消耗 1 个", "空格请留空；排列可平移和水平镜像", "匹配：" + (spec.exact ? "精确物品（包括名称、附魔及数据）" : "仅物品类型")));
        menu.inventory.setItem(23, button(Material.ARROW, "合成得到 →"));
        menu.inventory.setItem(24, spec.result());
        menu.inventory.setItem(36, button(Material.ARROW, "返回配方列表"));
        menu.inventory.setItem(44, button(Material.BARRIER, "关闭"));
        player.openInventory(menu.inventory);
    }

    private void confirmDelete(Player player, RecipeSpec spec, int page) {
        Menu menu = new Menu(player, Screen.DELETE, true, 27, "确认删除此配方？");
        menu.viewed = spec; menu.page = page;
        fill(menu);
        menu.inventory.setItem(4, button(Material.PAPER, "配方ID：" + spec.id, "删除后将不能再通过此配方合成", "已合成的物品会保留"));
        menu.inventory.setItem(13, spec.result());
        menu.inventory.setItem(11, button(Material.RED_CONCRETE, "确认删除"));
        menu.inventory.setItem(15, button(Material.LIME_CONCRETE, "取消，返回管理器"));
        player.openInventory(menu.inventory);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        Menu menu = menu(event.getView().getTopInventory());
        if (menu == null) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || !authorized(player, menu) || menu.busy) return;
        ClickType click = event.getClick();
        if (click != ClickType.LEFT && click != ClickType.RIGHT && click != ClickType.SHIFT_LEFT && click != ClickType.SHIFT_RIGHT) return;
        int raw = event.getRawSlot();
        if (raw < 0) return;
        if (raw >= menu.inventory.getSize()) {
            if (event.getClickedInventory() == player.getInventory() && click == ClickType.LEFT && !RecipeSpec.empty(event.getCurrentItem()))
                copySample(menu, event.getCurrentItem());
            return;
        }
        switch (menu.screen) {
            case BROWSE -> {
                int index = menu.page * 45 + raw;
                if (raw < 45 && index < menu.entries.size()) {
                    RecipeSpec spec = store.get(menu.entries.get(index).id);
                    if (spec == null) { player.sendMessage("§e配方已被删除，正在刷新列表。"); navigate(player, menu, () -> browse(player, menu.admin, menu.page)); }
                    else if (!menu.admin) navigate(player, menu, () -> detail(player, spec, menu.page));
                    else if (click == ClickType.SHIFT_RIGHT) navigate(player, menu, () -> confirmDelete(player, spec, menu.page));
                    else if (click == ClickType.LEFT) navigate(player, menu, () -> result(player, new Draft(spec.id, spec), menu.page));
                } else if (raw == 45 && menu.page > 0) navigate(player, menu, () -> browse(player, menu.admin, menu.page - 1));
                else if (raw == 53 && (menu.page + 1) * 45 < menu.entries.size()) navigate(player, menu, () -> browse(player, menu.admin, menu.page + 1));
                else if (raw == 49 && menu.admin) navigate(player, menu, () -> create(player, "recipe_" + UUID.randomUUID().toString().substring(0, 8)));
                else if (raw == 50) navigate(player, menu, player::closeInventory);
            }
            case RESULT -> {
                if (raw == 13) {
                    if (click == ClickType.RIGHT) menu.draft.result = null;
                    else if (click == ClickType.LEFT && !RecipeSpec.empty(event.getCursor())) setResult(menu.draft, event.getCursor());
                    renderResult(menu);
                } else if ((raw == 11 || raw == 15) && (click == ClickType.LEFT || click == ClickType.SHIFT_LEFT) && !RecipeSpec.empty(menu.draft.result)) {
                    int delta = click == ClickType.SHIFT_LEFT ? 10 : 1;
                    int amount = menu.draft.result.getAmount() + (raw == 11 ? -delta : delta);
                    menu.draft.result.setAmount(Math.max(1, Math.min(menu.draft.result.getMaxStackSize(), amount)));
                    renderResult(menu);
                } else if (raw == 22) {
                    if (RecipeSpec.empty(menu.draft.result)) player.sendMessage("§c请先点击背包中的物品选择成品。");
                    else navigate(player, menu, () -> ingredients(player, menu.draft, menu.page));
                } else if (raw == 18) navigate(player, menu, () -> browse(player, true, menu.page));
                else if (raw == 26) navigate(player, menu, player::closeInventory);
            }
            case INGREDIENTS -> {
                int cell = gridIndex(raw);
                if (cell >= 0) {
                    menu.selected = cell;
                    if (click == ClickType.RIGHT) menu.draft.matrix[cell] = null;
                    else if (click == ClickType.LEFT && !RecipeSpec.empty(event.getCursor())) menu.draft.matrix[cell] = event.getCursor().asOne();
                    renderIngredients(menu);
                } else if (raw == 36) navigate(player, menu, () -> result(player, menu.draft, menu.page));
                else if (raw == 38) { menu.draft.exact = !menu.draft.exact; renderIngredients(menu); }
                else if (raw == 40) { Arrays.fill(menu.draft.matrix, null); renderIngredients(menu); }
                else if (raw == 43) save(player, menu);
                else if (raw == 44) navigate(player, menu, player::closeInventory);
            }
            case DETAIL -> {
                if (raw == 36) navigate(player, menu, () -> browse(player, false, menu.page));
                else if (raw == 44) navigate(player, menu, player::closeInventory);
            }
            case DELETE -> {
                if (raw == 11) navigate(player, menu, () -> {
                    try { store.delete(menu.viewed); player.sendMessage("§a已删除配方：" + menu.viewed.id); browse(player, true, menu.page); }
                    catch (Exception error) { fail(player, menu, error); }
                });
                else if (raw == 15) navigate(player, menu, () -> browse(player, true, menu.page));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        Menu menu = menu(event.getView().getTopInventory());
        if (menu == null) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || !authorized(player, menu) || menu.busy || RecipeSpec.empty(event.getOldCursor())) return;
        // A drag copies templates only when every destination is an editable sample slot.
        if (menu.screen == Screen.INGREDIENTS && event.getRawSlots().stream().allMatch(slot -> gridIndex(slot) >= 0)) {
            for (int raw : event.getRawSlots()) menu.draft.matrix[gridIndex(raw)] = event.getOldCursor().asOne();
            renderIngredients(menu);
        } else if (menu.screen == Screen.RESULT && event.getRawSlots().size() == 1 && event.getRawSlots().contains(13)) {
            setResult(menu.draft, event.getOldCursor()); renderResult(menu);
        }
    }

    private void save(Player player, Menu menu) {
        final RecipeSpec next;
        try { next = new RecipeSpec(menu.draft.id, menu.draft.result, menu.draft.matrix, menu.draft.exact); }
        catch (IllegalArgumentException error) { player.sendMessage("§c" + error.getMessage()); return; }
        navigate(player, menu, () -> {
            try {
                store.save(next, menu.draft.expected);
                player.sendMessage("§a配方已保存并启用：" + next.id + "。玩家可通过 /peifang 查看。");
                browse(player, true, menu.page);
            } catch (Exception error) { fail(player, menu, error); }
        });
    }

    private void fail(Player player, Menu menu, Exception error) {
        menu.busy = false;
        player.sendMessage("§c操作失败：" + error.getMessage());
        if (!(error instanceof IllegalArgumentException) && !(error instanceof IllegalStateException))
            plugin.getLogger().log(Level.WARNING, "无法保存配方操作", error);
    }

    private void copySample(Menu menu, ItemStack sample) {
        if (menu.screen == Screen.RESULT) { setResult(menu.draft, sample); renderResult(menu); }
        else if (menu.screen == Screen.INGREDIENTS) { menu.draft.matrix[menu.selected] = sample.asOne(); renderIngredients(menu); }
    }

    private static void setResult(Draft draft, ItemStack sample) {
        draft.result = sample.clone();
        draft.result.setAmount(Math.max(1, Math.min(draft.result.getMaxStackSize(), draft.result.getAmount())));
    }

    private boolean authorized(Player player, Menu menu) {
        if (!menu.owner.equals(player.getUniqueId())) return false;
        if (player.hasPermission(menu.admin ? "peifang.admin" : "peifang.use")) return true;
        player.sendMessage("§c你已没有使用此界面的权限。");
        navigate(player, menu, player::closeInventory);
        return false;
    }

    private void navigate(Player player, Menu menu, Runnable action) {
        if (menu.busy) return;
        menu.busy = true;
        // InventoryClickEvent must finish before changing the player's open inventory.
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && player.getOpenInventory().getTopInventory() == menu.inventory) {
                if (player.hasPermission(menu.admin ? "peifang.admin" : "peifang.use")) action.run();
                else player.closeInventory();
            }
        });
    }

    private Menu menu(Inventory inventory) {
        return inventory.getHolder() instanceof RecipeMenus.Menu found && found.getOuter() == this ? found : null;
    }

    private static int gridIndex(int slot) {
        for (int i = 0; i < GRID.length; i++) if (GRID[i] == slot) return i;
        return -1;
    }

    private static void fill(Menu menu) { for (int i = 0; i < menu.inventory.getSize(); i++) menu.inventory.setItem(i, filler()); }
    private static ItemStack filler() { return button(Material.GRAY_STAINED_GLASS_PANE, " "); }
    private static ItemStack button(Material material, String title, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Component.text(title, NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        meta.lore(Arrays.stream(lore).map(line -> Component.text(line, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)).toList());
        stack.setItemMeta(meta);
        return stack;
    }

    private static ItemStack decorate(ItemStack original, String... lines) {
        ItemStack icon = original.clone();
        ItemMeta meta = icon.getItemMeta();
        List<Component> lore = new ArrayList<>();
        if (meta.hasLore() && meta.lore() != null) lore.addAll(meta.lore());
        lore.add(Component.empty());
        for (String line : lines) lore.add(Component.text(line, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        meta.lore(lore); icon.setItemMeta(meta);
        return icon;
    }
}
