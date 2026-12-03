package me.easyclaim;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class EasyClaim extends JavaPlugin implements Listener, CommandExecutor {
    private final Map<UUID, Location> pos1 = new HashMap<>();
    private final Map<UUID, Location> pos2 = new HashMap<>();
    private final Map<String, Claim> claims = new LinkedHashMap<>();
    private BukkitTask previewTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadClaims();
        for (String cmd : List.of("wand", "claim", "addmember", "removemember", "delregion", "regions", "pvp")) {
            Objects.requireNonNull(getCommand(cmd)).setExecutor(this);
        }
        getServer().getPluginManager().registerEvents(this, this);
        previewTask = Bukkit.getScheduler().runTaskTimer(this, this::showSelectionPreviews, 2L, 5L);
        getLogger().info("EasyClaim enabled.");
    }

    @Override
    public void onDisable() {
        if (previewTask != null) previewTask.cancel();
        saveClaims();
    }

    private String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private Claim findClaim(String name) {
        return claims.get(key(name));
    }

    private boolean canManage(Player player, Claim claim) {
        return player.hasPermission("easyclaim.admin") || claim.owner.equals(player.getUniqueId());
    }

    private boolean canBuild(Player player, Claim claim) {
        return canManage(player, claim) || claim.members.contains(player.getUniqueId());
    }

    private Claim at(Location location) {
        for (Claim claim : claims.values()) {
            if (claim.contains(location)) return claim;
        }
        return null;
    }

    private void msg(CommandSender sender, String message) {
        sender.sendMessage(ChatColor.GOLD + "[EasyClaim] " + ChatColor.RESET + message);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player) && !command.getName().equalsIgnoreCase("regions")) {
            msg(sender, "Эта команда доступна только игроку.");
            return true;
        }
        Player p = sender instanceof Player pl ? pl : null;
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "wand" -> {
                if (p == null) return true;
                ItemStack axe = new ItemStack(Material.WOODEN_AXE);
                ItemMeta meta = axe.getItemMeta();
                meta.setDisplayName(ChatColor.GOLD + "Claim Wand");
                meta.setLore(List.of(ChatColor.GRAY + "ЛКМ: первая точка", ChatColor.GRAY + "ПКМ: вторая точка"));
                axe.setItemMeta(meta);
                p.getInventory().addItem(axe);
                msg(p, "Топор выдан. ЛКМ и ПКМ по блокам выбирают углы региона.");
            }
            case "claim" -> {
                if (p == null) return true;
                if (args.length != 1) { msg(p, "Использование: /claim <название>"); return true; }
                if (!pos1.containsKey(p.getUniqueId()) || !pos2.containsKey(p.getUniqueId())) {
                    msg(p, "Сначала выбери обе точки топором /wand.");
                    return true;
                }
                String id = key(args[0]);
                if (claims.containsKey(id)) { msg(p, "Регион с таким названием уже существует."); return true; }
                Claim created = new Claim(args[0], p.getUniqueId(), pos1.get(p.getUniqueId()), pos2.get(p.getUniqueId()));
                for (Claim other : claims.values()) {
                    if (created.overlaps(other)) { msg(p, "Этот регион пересекается с другим приватом."); return true; }
                }
                claims.put(id, created);
                saveClaims();
                pos1.remove(p.getUniqueId());
                pos2.remove(p.getUniqueId());
                msg(p, "Регион " + args[0] + " создан.");
            }
            case "addmember", "removemember" -> {
                if (p == null) return true;
                if (args.length != 2) { msg(p, "Использование: /" + label + " <регион> <игрок>"); return true; }
                Claim claim = findClaim(args[0]);
                if (claim == null) { msg(p, "Регион не найден."); return true; }
                if (!canManage(p, claim)) { msg(p, "Ты не владелец этого региона."); return true; }
                OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                if (command.getName().equalsIgnoreCase("addmember")) {
                    claim.members.add(target.getUniqueId());
                    msg(p, "Игрок " + args[1] + " добавлен в регион.");
                } else {
                    claim.members.remove(target.getUniqueId());
                    msg(p, "Игрок " + args[1] + " удалён из региона.");
                }
                saveClaims();
            }
            case "delregion" -> {
                if (p == null) return true;
                if (args.length != 1) { msg(p, "Использование: /delregion <регион>"); return true; }
                Claim claim = findClaim(args[0]);
                if (claim == null) { msg(p, "Регион не найден."); return true; }
                if (!canManage(p, claim)) { msg(p, "Ты не владелец этого региона."); return true; }
                claims.remove(key(args[0]));
                saveClaims();
                msg(p, "Регион удалён.");
            }
            case "regions" -> {
                if (p == null) {
                    claims.values().forEach(c -> msg(sender, c.name + " (" + Bukkit.getOfflinePlayer(c.owner).getName() + ")"));
                } else {
                    List<String> own = claims.values().stream()
                            .filter(c -> canManage(p, c))
                            .map(c -> c.name).toList();
                    msg(p, own.isEmpty() ? "У тебя пока нет регионов." : "Твои регионы: " + String.join(", ", own));
                }
            }
            case "pvp" -> {
                if (p == null) return true;
                if (args.length != 2 || !(args[1].equalsIgnoreCase("on") || args[1].equalsIgnoreCase("off"))) {
                    msg(p, "Использование: /pvp <регион> <on|off>"); return true;
                }
                Claim claim = findClaim(args[0]);
                if (claim == null) { msg(p, "Регион не найден."); return true; }
                if (!canManage(p, claim)) { msg(p, "Ты не владелец этого региона."); return true; }
                claim.pvp = args[1].equalsIgnoreCase("on");
                saveClaims();
                msg(p, "PvP " + (claim.pvp ? "включено." : "выключено."));
            }
        }
        return true;
    }

    @EventHandler
    public void onWandUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getClickedBlock() == null) return;
        ItemStack item = event.getItem();
        if (item == null || item.getType() != Material.WOODEN_AXE || !item.hasItemMeta()
                || !ChatColor.stripColor(item.getItemMeta().getDisplayName()).equals("Claim Wand")) return;

        event.setCancelled(true);
        Player player = event.getPlayer();
        Location selected = event.getClickedBlock().getLocation();
        if (event.getAction() == Action.LEFT_CLICK_BLOCK) {
            pos1.put(player.getUniqueId(), selected);
            msg(player, "Первая точка: " + coords(selected));
        } else if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            pos2.put(player.getUniqueId(), selected);
            msg(player, "Вторая точка: " + coords(selected));
        }
    }

    /** Draws a private, client-side particle outline for each player's current selection. */
    private void showSelectionPreviews() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            Location a = pos1.get(id);
            Location b = pos2.get(id);
            if (a == null || b == null || a.getWorld() == null || !a.getWorld().equals(b.getWorld())) continue;

            double minX = Math.min(a.getBlockX(), b.getBlockX()) + 0.5;
            double minY = Math.min(a.getBlockY(), b.getBlockY()) + 0.5;
            double minZ = Math.min(a.getBlockZ(), b.getBlockZ()) + 0.5;
            double maxX = Math.max(a.getBlockX(), b.getBlockX()) + 0.5;
            double maxY = Math.max(a.getBlockY(), b.getBlockY()) + 0.5;
            double maxZ = Math.max(a.getBlockZ(), b.getBlockZ()) + 0.5;

            Location[] corners = {
                    new Location(a.getWorld(), minX, minY, minZ), new Location(a.getWorld(), maxX, minY, minZ),
                    new Location(a.getWorld(), minX, minY, maxZ), new Location(a.getWorld(), maxX, minY, maxZ),
                    new Location(a.getWorld(), minX, maxY, minZ), new Location(a.getWorld(), maxX, maxY, minZ),
                    new Location(a.getWorld(), minX, maxY, maxZ), new Location(a.getWorld(), maxX, maxY, maxZ)
            };
            int[][] edges = {{0,1},{0,2},{1,3},{2,3},{4,5},{4,6},{5,7},{6,7},{0,4},{1,5},{2,6},{3,7}};
            for (int[] edge : edges) drawPreviewEdge(player, corners[edge[0]], corners[edge[1]]);
        }
    }

    private void drawPreviewEdge(Player player, Location start, Location end) {
        double dx = end.getX() - start.getX();
        double dy = end.getY() - start.getY();
        double dz = end.getZ() - start.getZ();
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        // Keep particle count bounded even for very large selections.
        int steps = Math.max(1, Math.min(40, (int) Math.ceil(length * 1.5)));
        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(70, 220, 255), 0.8f);
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            Location point = new Location(start.getWorld(), start.getX() + dx * t,
                    start.getY() + dy * t, start.getZ() + dz * t);
            player.spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, dust);
        }
    }

    private String coords(Location l) {
        return l.getBlockX() + ", " + l.getBlockY() + ", " + l.getBlockZ();
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        Claim claim = at(event.getBlock().getLocation());
        if (claim != null && !canBuild(event.getPlayer(), claim)) {
            event.setCancelled(true);
            msg(event.getPlayer(), "Это чужой приват.");
        }
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent event) {
        Claim claim = at(event.getBlock().getLocation());
        if (claim != null && !canBuild(event.getPlayer(), claim)) {
            event.setCancelled(true);
            msg(event.getPlayer(), "Это чужой приват.");
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getClickedBlock() == null) return;
        ItemStack item = event.getItem();
        if (item != null && item.getType() == Material.WOODEN_AXE && item.hasItemMeta()
                && ChatColor.stripColor(item.getItemMeta().getDisplayName()).equals("Claim Wand")) return;
        Claim claim = at(event.getClickedBlock().getLocation());
        if (claim != null && !canBuild(event.getPlayer(), claim)) {
            event.setCancelled(true);
            msg(event.getPlayer(), "У тебя нет доступа к этому региону.");
        }
    }

    @EventHandler
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        if (event.getInventory().getLocation() == null) return;
        Claim claim = at(event.getInventory().getLocation());
        if (claim != null && !canBuild(player, claim)) event.setCancelled(true);
    }

    @EventHandler
    public void onPvp(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker) || !(event.getEntity() instanceof Player victim)) return;
        Claim a = at(attacker.getLocation());
        Claim v = at(victim.getLocation());
        if ((a != null && !a.pvp) || (v != null && !v.pvp)) event.setCancelled(true);
    }

    private void loadClaims() {
        File file = new File(getDataFolder(), "claims.yml");
        if (!file.exists()) return;
        var config = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(file);
        for (String id : config.getKeys(false)) {
            String base = id + ".";
            try {
                String name = config.getString(base + "name");
                UUID owner = UUID.fromString(config.getString(base + "owner"));
                String worldName = config.getString(base + "world");
                World world = Bukkit.getWorld(worldName);
                if (world == null) continue;
                Location p1 = new Location(world, config.getInt(base + "x1"), config.getInt(base + "y1"), config.getInt(base + "z1"));
                Location p2 = new Location(world, config.getInt(base + "x2"), config.getInt(base + "y2"), config.getInt(base + "z2"));
                Claim claim = new Claim(name, owner, p1, p2);
                for (String member : config.getStringList(base + "members")) claim.members.add(UUID.fromString(member));
                claim.pvp = config.getBoolean(base + "pvp", false);
                claims.put(key(name), claim);
            } catch (Exception ex) {
                getLogger().warning("Could not load claim " + id + ": " + ex.getMessage());
            }
        }
    }

    private void saveClaims() {
        org.bukkit.configuration.file.YamlConfiguration config = new org.bukkit.configuration.file.YamlConfiguration();
        for (Claim c : claims.values()) {
            String base = key(c.name) + ".";
            config.set(base + "name", c.name);
            config.set(base + "owner", c.owner.toString());
            config.set(base + "world", c.worldName);
            config.set(base + "x1", c.x1); config.set(base + "y1", c.y1); config.set(base + "z1", c.z1);
            config.set(base + "x2", c.x2); config.set(base + "y2", c.y2); config.set(base + "z2", c.z2);
            config.set(base + "members", c.members.stream().map(UUID::toString).toList());
            config.set(base + "pvp", c.pvp);
        }
        try {
            if (!getDataFolder().exists()) getDataFolder().mkdirs();
            config.save(new File(getDataFolder(), "claims.yml"));
        } catch (IOException ex) {
            getLogger().severe("Could not save claims: " + ex.getMessage());
        }
    }

    private static final class Claim {
        final String name;
        final UUID owner;
        final Set<UUID> members = new HashSet<>();
        final String worldName;
        final int x1, y1, z1, x2, y2, z2;
        boolean pvp = false;

        Claim(String name, UUID owner, Location a, Location b) {
            this.name = name; this.owner = owner; this.worldName = a.getWorld().getName();
            x1 = Math.min(a.getBlockX(), b.getBlockX()); x2 = Math.max(a.getBlockX(), b.getBlockX());
            y1 = Math.min(a.getBlockY(), b.getBlockY()); y2 = Math.max(a.getBlockY(), b.getBlockY());
            z1 = Math.min(a.getBlockZ(), b.getBlockZ()); z2 = Math.max(a.getBlockZ(), b.getBlockZ());
        }

        boolean contains(Location l) {
            return l.getWorld() != null && l.getWorld().getName().equals(worldName)
                    && l.getBlockX() >= x1 && l.getBlockX() <= x2
                    && l.getBlockY() >= y1 && l.getBlockY() <= y2
                    && l.getBlockZ() >= z1 && l.getBlockZ() <= z2;
        }

        boolean overlaps(Claim c) {
            return worldName.equals(c.worldName)
                    && x1 <= c.x2 && x2 >= c.x1
                    && y1 <= c.y2 && y2 >= c.y1
                    && z1 <= c.z2 && z2 >= c.z1;
        }
    }
}
