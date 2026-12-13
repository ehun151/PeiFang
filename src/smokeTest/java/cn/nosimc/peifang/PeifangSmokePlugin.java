package cn.nosimc.peifang;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.logging.Level;

/** Runs against an isolated real Paper server; never packaged into the release JAR. */
public final class PeifangSmokePlugin extends PeifangPlugin {
    private RecipeStore store;
    private RecipeMenus menus;
    private FakePlayer fake;
    private int assertions;
    private boolean failed;

    @Override public void onEnable() {
        super.onEnable();
        if (!isEnabled()) return;
        later(() -> {
            store = field("store", RecipeStore.class);
            menus = field("menus", RecipeMenus.class);
            if (Boolean.getBoolean("peifang.verify")) {
                RecipeSpec restored = store.get("smoke_persist");
                check(restored != null, "restart restored recipe");
                check(Bukkit.craftItem(restored.matrix(), world()).equals(restored.result()), "restart crafting works");
                finish("PASS_RESTART");
            } else {
                nativeTests();
                guiStart();
            }
        });
    }

    private <T> T field(String name, Class<T> type) throws Exception {
        Field field = PeifangPlugin.class.getDeclaredField(name); field.setAccessible(true);
        return type.cast(field.get(this));
    }

    private void nativeTests() throws Exception {
        check(store.list().isEmpty(), "fresh isolated recipe file");
        ItemStack result = named(Material.DIAMOND, "§a测试成品", 7);
        ItemStack echo = named(Material.ECHO_SHARD, "§b特殊回响碎片", 12);
        ItemStack heart = named(Material.HEART_OF_THE_SEA, "§d特殊海洋之心", 5);
        ItemStack[] matrix = new ItemStack[9]; matrix[0] = echo; matrix[2] = heart; matrix[8] = echo;
        RecipeSpec spec = new RecipeSpec("smoke_persist", result, matrix, true);
        check(spec.ingredient(0).getAmount() == 1, "one ingredient per slot");
        result.setAmount(1); echo.setAmount(1);
        check(spec.result().getAmount() == 7, "result clone and amount");
        ItemStack exposed = spec.result(); exposed.setAmount(2);
        check(spec.result().getAmount() == 7, "immutable result accessor");
        store.save(spec, null);
        check(Bukkit.craftItem(spec.matrix(), world()).equals(spec.result()), "native exact crafting with all metadata");
        ItemStack[] wrong = spec.matrix(); wrong[0] = new ItemStack(Material.ECHO_SHARD);
        check(RecipeSpec.empty(Bukkit.craftItem(wrong, world())), "plain item cannot replace custom ingredient");
        ItemStack[] mirrored = new ItemStack[9];
        for (int y = 0; y < 3; y++) for (int x = 0; x < 3; x++) mirrored[y * 3 + x] = spec.ingredient(y * 3 + 2 - x);
        check(Bukkit.craftItem(mirrored, world()).equals(spec.result()), "native mirrored recipe");
        expectFailure(() -> store.save(new RecipeSpec(spec.id, spec.result(), spec.matrix(), true), null), "stale concurrent creation rejected");
        expectFailure(() -> store.save(new RecipeSpec("duplicate", spec.result(), mirrored, true), null), "mirrored duplicate rejected");
        expectFailure(() -> store.save(new RecipeSpec("loose_overlap", spec.result(), mirrored, false), null), "mixed mode overlap rejected");
        RecipeSpec replacement = new RecipeSpec(spec.id, new ItemStack(Material.EMERALD, 3), spec.matrix(), true);
        store.save(replacement, spec);
        check(Bukkit.craftItem(spec.matrix(), world()).getType() == Material.EMERALD, "editing updates native output");
        expectFailure(() -> store.save(spec, spec), "stale edit rejected");
        store.save(spec, replacement);

        Path blocked = getDataFolder().toPath().resolve("recipes.yml.tmp");
        Files.createDirectory(blocked);
        expectFailure(() -> store.save(replacement, spec), "failed persistence reports failure");
        Files.delete(blocked);
        check(store.get(spec.id) == spec, "failed save leaves original snapshot");
        check(Bukkit.craftItem(spec.matrix(), world()).equals(spec.result()), "failed save rolls back native recipe");

        ItemStack[] loose = new ItemStack[9]; loose[0] = new ItemStack(Material.ECHO_SHARD); loose[4] = new ItemStack(Material.NETHER_STAR);
        RecipeSpec material = new RecipeSpec("smoke_material", new ItemStack(Material.POTATO, 16), loose, false);
        store.save(material, null);
        loose[0] = named(Material.ECHO_SHARD, "允许有名字的材料", 9);
        check(Bukkit.craftItem(loose, world()).getAmount() == 16, "material-only matching ignores metadata");
        store.delete(material);
        check(RecipeSpec.empty(Bukkit.craftItem(loose, world())), "deleted recipe is unregistered");

        ItemStack[] vanilla = new ItemStack[9]; vanilla[0] = new ItemStack(Material.OAK_LOG);
        expectFailure(() -> store.save(new RecipeSpec("vanilla_conflict", new ItemStack(Material.DIAMOND), vanilla, false), null), "vanilla conflict rejected");
        check(Bukkit.craftItem(vanilla, world()).getType() == Material.OAK_PLANKS, "vanilla recipe retained");

        store.unregister();
        RecipeStore loaded = new RecipeStore(this); loaded.load();
        check(loaded.get(spec.id).result().equals(spec.result()), "YAML preserves complete output metadata");
        check(loaded.get(spec.id).ingredient(2).equals(spec.ingredient(2)), "YAML preserves ingredient metadata");
        loaded.unregister();
        check(Bukkit.addRecipe(spec.toBukkit(this)), "restore after YAML roundtrip");
    }

    private void guiStart() {
        fake = new FakePlayer();
        fake.items[0] = named(Material.AMETHYST_SHARD, "GUI成品", 8);
        fake.items[1] = named(Material.ECHO_SHARD, "GUI材料一", 12);
        fake.items[2] = named(Material.NETHER_STAR, "GUI材料二", 4);
        menus.create(fake.player, "gui_recipe");
        int size = fake.top().getSize();
        click(size, ClickType.LEFT);
        check(fake.top().getItem(13).equals(fake.items[0]), "result selected from inventory");
        check(fake.items[0].getAmount() == 8, "sample selection consumes nothing");
        click(15, ClickType.LEFT);
        check(fake.top().getItem(13).getAmount() == 9, "output quantity button");
        for (ClickType type : new ClickType[]{ClickType.NUMBER_KEY, ClickType.SWAP_OFFHAND, ClickType.DOUBLE_CLICK, ClickType.DROP, ClickType.CONTROL_DROP, ClickType.MIDDLE})
            check(click(13, type).isCancelled(), "blocked transfer: " + type);
        click(22, ClickType.LEFT);
        later(this::guiIngredients);
    }

    private void guiIngredients() {
        check(fake.top().getSize() == 45, "advanced to ingredient screen");
        click(10, ClickType.LEFT); click(46, ClickType.LEFT);
        check(fake.top().getItem(10).getAmount() == 1 && fake.items[1].getAmount() == 12, "ingredient copied as one");
        click(11, ClickType.LEFT); click(47, ClickType.LEFT);
        fake.cursor = fake.items[1].clone();
        Map<Integer, ItemStack> dragSlots = new HashMap<>(); dragSlots.put(19, fake.items[1].asOne()); dragSlots.put(20, fake.items[1].asOne());
        InventoryDragEvent drag = new InventoryDragEvent(fake.view, fake.cursor.clone(), fake.cursor.clone(), false, dragSlots);
        menus.onDrag(drag);
        check(drag.isCancelled() && fake.cursor.getAmount() == 12, "drag copies without changing cursor");
        check(fake.top().getItem(19).getAmount() == 1 && fake.top().getItem(20).getAmount() == 1, "drag fills ingredient slots");
        click(19, ClickType.RIGHT); click(20, ClickType.RIGHT);
        fake.cursor = null;
        click(43, ClickType.LEFT); click(43, ClickType.LEFT);
        later(this::guiSaved);
    }

    private void guiSaved() {
        RecipeSpec gui = store.get("gui_recipe");
        check(gui != null && gui.result().getAmount() == 9, "GUI save committed once");
        check(Bukkit.craftItem(gui.matrix(), world()).equals(gui.result()), "GUI-defined recipe crafts on real server");
        menus.browse(fake.player, false, 0);
        check(fake.top().getSize() == 54, "player browser opened");
        check(click(0, ClickType.NUMBER_KEY).isCancelled(), "viewer cannot take list icon");
        int index = store.list().indexOf(gui);
        click(index, ClickType.LEFT);
        later(this::guiDetail);
    }

    private void guiDetail() {
        RecipeSpec gui = store.get("gui_recipe");
        check(fake.top().getSize() == 45 && fake.top().getItem(24).equals(gui.result()), "player detail shows exact result");
        check(click(24, ClickType.SHIFT_LEFT).isCancelled(), "viewer cannot shift-take result");
        check(fake.items[0].getAmount() == 8 && fake.items[1].getAmount() == 12 && fake.items[2].getAmount() == 4, "all source inventory stacks preserved");
        menus.browse(fake.player, true, 0);
        click(store.list().indexOf(gui), ClickType.SHIFT_RIGHT);
        later(() -> {
            check(fake.top().getSize() == 27, "delete requires confirmation");
            check(store.get(gui.id) != null, "not deleted before confirmation");
            click(11, ClickType.LEFT);
            later(() -> {
                check(store.get(gui.id) == null, "GUI delete committed");
                check(RecipeSpec.empty(Bukkit.craftItem(gui.matrix(), world())), "GUI delete removes native crafting");
                menus.create(fake.player, "unsaved");
                click(27, ClickType.LEFT); click(22, ClickType.LEFT);
                fake.player.closeInventory();
                later(this::guiClosed);
            });
        });
    }

    private void guiClosed() throws Exception {
        check(store.get("unsaved") == null, "closed unsaved draft discarded");
        menus.create(fake.player, "permission_test");
        fake.allowed = false;
        check(click(27, ClickType.LEFT).isCancelled(), "revoked permission blocks editing");
        fake.allowed = true;
        for (int i = 0; i < 46; i++) {
            ItemStack[] cells = new ItemStack[9]; cells[0] = named(Material.ECHO_SHARD, "分页材料" + i, 1);
            store.save(new RecipeSpec("page_" + i, new ItemStack(Material.PAPER), cells, true), null);
        }
        menus.browse(fake.player, false, 0);
        click(53, ClickType.LEFT);
        later(() -> {
            check(fake.top().getItem(45).getType() == Material.ARROW, "pagination advances to second page");
            click(45, ClickType.LEFT);
            later(() -> {
                check(fake.top().getItem(53).getType() == Material.ARROW, "pagination returns to first page");
                for (RecipeSpec spec : store.list()) if (spec.id.startsWith("page_")) store.delete(spec);
                check(store.list().size() == 1, "only persisted restart fixture retained");
                finish("PASS");
            });
        });
    }

    private InventoryClickEvent click(int raw, ClickType type) {
        InventoryClickEvent event = new InventoryClickEvent(fake.view, InventoryType.SlotType.CONTAINER, raw, type, InventoryAction.UNKNOWN, type == ClickType.NUMBER_KEY ? 0 : -1);
        menus.onClick(event);
        check(event.isCancelled(), "GUI click always cancelled");
        return event;
    }

    private World world() { return Bukkit.getWorlds().getFirst(); }
    private ItemStack named(Material type, String name, int amount) {
        ItemStack stack = new ItemStack(type, amount);
        var meta = stack.getItemMeta();
        meta.displayName(Component.text(name)); meta.lore(List.of(Component.text("自定义Lore")));
        meta.setCustomModelData(12345);
        meta.getPersistentDataContainer().set(new NamespacedKey(this, "smoke"), PersistentDataType.STRING, name);
        stack.setItemMeta(meta); return stack;
    }
    private void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
        getLogger().info("CHECK " + assertions + ": " + message);
    }
    private void expectFailure(Throwing action, String message) throws Exception {
        boolean thrown = false;
        try { action.run(); } catch (java.io.IOException | IllegalArgumentException | IllegalStateException expected) { thrown = true; }
        check(thrown, message);
    }
    @FunctionalInterface private interface Throwing { void run() throws Exception; }
    private void later(Throwing action) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (failed) return;
            try { action.run(); }
            catch (Throwable error) {
                failed = true; getLogger().log(Level.SEVERE, "SMOKE FAILED", error);
                try { Files.writeString(Path.of("smoke-result.txt"), "FAIL " + error); } catch (Exception ignored) { }
                Bukkit.shutdown();
            }
        }, 2L);
    }
    private void finish(String status) throws Exception {
        Files.writeString(Path.of("smoke-result.txt"), status + " assertions=" + assertions);
        getLogger().info("SMOKE " + status + ": " + assertions + " assertions");
        Bukkit.shutdown();
    }

    private static Object fallback(Class<?> type) {
        if (!type.isPrimitive() || type == void.class) return null;
        if (type == boolean.class) return false;
        if (type == long.class) return 0L;
        if (type == double.class) return 0d;
        if (type == float.class) return 0f;
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == char.class) return (char) 0;
        return 0;
    }

    private static final class FakePlayer {
        final UUID id = UUID.randomUUID();
        final ItemStack[] items = new ItemStack[41];
        Player player;
        PlayerInventory inventory;
        InventoryView view;
        ItemStack cursor;
        boolean allowed = true;
        FakePlayer() {
            inventory = (PlayerInventory) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{PlayerInventory.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getItem" -> items[(Integer) args[0]];
                case "setItem" -> { items[(Integer) args[0]] = (ItemStack) args[1]; yield null; }
                case "getSize" -> 41;
                case "getType" -> InventoryType.PLAYER;
                case "getHolder" -> player;
                case "getContents", "getStorageContents" -> items.clone();
                default -> fallback(method.getReturnType());
            });
            player = (Player) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{Player.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getUniqueId" -> id;
                case "getName" -> "SmokeAdmin";
                case "hasPermission", "isOp" -> allowed;
                case "isOnline" -> true;
                case "getInventory" -> inventory;
                case "getOpenInventory" -> view;
                case "openInventory" -> { view = makeView((Inventory) args[0]); yield view; }
                case "closeInventory" -> { view = makeView(Bukkit.createInventory(null, 9)); yield null; }
                case "getItemOnCursor" -> cursor;
                case "setItemOnCursor" -> { cursor = (ItemStack) args[0]; yield null; }
                case "getWorld" -> Bukkit.getWorlds().getFirst();
                case "equals" -> proxy == args[0];
                case "hashCode" -> id.hashCode();
                default -> fallback(method.getReturnType());
            });
            view = makeView(Bukkit.createInventory(null, 9));
        }
        Inventory top() { return view.getTopInventory(); }
        InventoryView makeView(Inventory top) {
            return (InventoryView) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{InventoryView.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getTopInventory" -> top;
                case "getBottomInventory" -> inventory;
                case "getPlayer" -> player;
                case "getType" -> InventoryType.CHEST;
                case "getItem" -> (Integer) args[0] < top.getSize() ? top.getItem((Integer) args[0]) : items[(Integer) args[0] - top.getSize()];
                case "getCursor" -> cursor;
                case "getInventory" -> (Integer) args[0] < 0 ? null : (Integer) args[0] < top.getSize() ? top : inventory;
                case "convertSlot" -> (Integer) args[0] < top.getSize() ? args[0] : (Integer) args[0] - top.getSize();
                case "countSlots" -> top.getSize() + 41;
                case "getSlotType" -> InventoryType.SlotType.CONTAINER;
                case "getTitle", "getOriginalTitle" -> "Smoke";
                default -> fallback(method.getReturnType());
            });
        }
    }
}
