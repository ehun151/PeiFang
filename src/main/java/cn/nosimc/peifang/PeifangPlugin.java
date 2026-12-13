package cn.nosimc.peifang;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

public class PeifangPlugin extends JavaPlugin {
    private RecipeStore store;
    private RecipeMenus menus;

    @Override public void onEnable() {
        store = new RecipeStore(this);
        try { store.load(); }
        catch (Exception error) {
            getLogger().log(Level.SEVERE, "配方加载失败，已停止启用插件以保留原文件。", error);
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        menus = new RecipeMenus(this, store);
        Bukkit.getPluginManager().registerEvents(menus, this);
        getLogger().info("已加载 " + store.list().size() + " 个自定义工作台配方。");
    }

    @Override public void onDisable() {
        if (menus != null) menus.closeAll();
        if (store != null) store.unregister();
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) { sender.sendMessage("此指令需要玩家在游戏内使用。"); return true; }
        boolean admin = command.getName().equalsIgnoreCase("peifangadmin");
        if (!player.hasPermission(admin ? "peifang.admin" : "peifang.use")) {
            player.sendMessage("§c你没有使用此指令的权限。"); return true;
        }
        if (admin && args.length > 0) {
            if (args[0].equalsIgnoreCase("create") && args.length <= 2) {
                String id = args.length == 2 ? args[1] : "recipe_" + UUID.randomUUID().toString().substring(0, 8);
                if (!id.matches("[a-z0-9_-]{1,48}")) player.sendMessage("§c配方ID须为1～48位小写字母、数字、下划线或短横线。");
                else if (store.get(id) != null) player.sendMessage("§c此ID已存在，请在管理器中点击对应配方进行编辑。");
                else menus.create(player, id);
            } else player.sendMessage("§e用法：/peifangadmin 或 /peifangadmin create [配方ID]");
            return true;
        }
        menus.browse(player, admin, 0);
        return true;
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("peifangadmin") && sender.hasPermission("peifang.admin") && args.length == 1)
            return List.of("create").stream().filter(s -> s.startsWith(args[0].toLowerCase(java.util.Locale.ROOT))).toList();
        return List.of();
    }
}
