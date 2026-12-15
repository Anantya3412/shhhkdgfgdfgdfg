package com.recxmc.rituals;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.entity.Item;
import org.bukkit.entity.ArmorStand;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.Location;
import org.bukkit.util.Vector;

import java.util.*;

public final class RecXMcRituals extends JavaPlugin implements Listener, TabExecutor {
    private final Map<String, String> weapons = new LinkedHashMap<>();
    private final Map<String, ItemStack[]> recipes = new HashMap<>();
    private final Map<UUID, Ritual> rituals = new HashMap<>();
    private final Map<UUID, String> editorWeapon = new HashMap<>();
    private final Map<UUID, Bounty> bounties = new HashMap<>();
    private final Map<UUID, Inventory> editorInventories = new HashMap<>();
    private final Map<UUID, String> recipeViewWeapon = new HashMap<>();
    private final Map<String, ItemStack> weaponIcons = new HashMap<>();
    private NamespacedKey recipeKey;

    @Override public void onEnable() {
        saveDefaultConfig(); recipeKey = new NamespacedKey(this, "ritual_recipe");
        loadWeapons(); loadRecipes();
        Objects.requireNonNull(getCommand("recxmc")).setExecutor(this);
        Objects.requireNonNull(getCommand("recxmc")).setTabCompleter(this);
        startBountyTicker();
        Bukkit.getPluginManager().registerEvents(this, this);
        getLogger().info("RecXMcRituals enabled. Original Altar weapon plugins are not modified.");
    }
    @Override public void onDisable() { for (Ritual r : new ArrayList<>(rituals.values())) r.finish(false); saveRecipes(); }

    private void loadWeapons() {
        weapons.clear(); ConfigurationSection s = getConfig().getConfigurationSection("weapons");
        if (s != null) for (String key : s.getKeys(false)) weapons.put(key.toLowerCase(Locale.ROOT), s.getString(key, key));
    }
    private void loadRecipes() {
        recipes.clear(); ConfigurationSection root = getConfig().getConfigurationSection("saved-recipes");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            List<?> raw = root.getList(id);
            if (raw == null || raw.size() != 9) continue;
            ItemStack[] matrix = new ItemStack[9];
            for (int i=0;i<9;i++) matrix[i] = raw.get(i) instanceof ItemStack item ? item : null;
            recipes.put(id, matrix);
        }
    }
    private void saveRecipes() {
        getConfig().set("saved-recipes", null);
        for (var e : recipes.entrySet()) getConfig().set("saved-recipes." + e.getKey(), Arrays.asList(e.getValue()));
        saveConfig();
    }
    private String color(String s) { return ChatColor.translateAlternateColorCodes('&', s); }
    private String keyFor(String input) {
        String q = input.toLowerCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
        if (weapons.containsKey(q)) return q;
        for (var e : weapons.entrySet()) if (e.getValue().equalsIgnoreCase(input)) return e.getKey();
        return null;
    }
    private ItemStack icon(String name, Material material) {
        ItemStack item = new ItemStack(material); ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color("&b&l" + name)); item.setItemMeta(meta); return item;
    }
    private ItemStack weaponIcon(String id) {
        ItemStack cached = weaponIcons.get(id);
        if (cached != null) {
            ItemStack copy = cached.clone();
            ItemMeta meta = copy.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(color("&b&l" + weapons.getOrDefault(id, id)));
                copy.setItemMeta(meta);
            }
            return copy;
        }
        return icon(weapons.getOrDefault(id, id), Material.NETHER_STAR);
    }

    private void loadMissingWeaponIcons(Player player, Inventory target, int index) {
        List<String> ids = new ArrayList<>(weapons.keySet());
        if (!player.isOnline() || !player.getOpenInventory().getTopInventory().equals(target) || index >= ids.size() || index >= 45) return;
        String id = ids.get(index);
        if (weaponIcons.containsKey(id)) {
            loadMissingWeaponIcons(player, target, index + 1);
            return;
        }
        ItemStack[] before = player.getInventory().getContents();
        boolean dispatched = Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                "giveweapon " + player.getName() + " " + id);
        if (!dispatched) {
            loadMissingWeaponIcons(player, target, index + 1);
            return;
        }
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!player.isOnline()) return;
            ItemStack obtained = extractNewItem(player, before);
            if (obtained != null) {
                weaponIcons.put(id, obtained.clone());
                ItemStack display = weaponIcon(id);
                ItemMeta meta = display.getItemMeta();
                if (meta != null) {
                    meta.setLore(List.of(color(recipes.containsKey(id) ? "&aClick to view recipe" : "&cRecipe not configured yet")));
                    display.setItemMeta(meta);
                }
                if (player.getOpenInventory().getTopInventory().equals(target)) target.setItem(index, display);
            }
            loadMissingWeaponIcons(player, target, index + 1);
        }, 3L);
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player) && args.length < 2) { sender.sendMessage("Use /recxmc ritual list from console."); return true; }
        if (!(args.length > 0 && (args[0].equalsIgnoreCase("recipes") || args[0].equalsIgnoreCase("recipe"))) && !sender.hasPermission("recxmc.admin")) { sender.sendMessage(color("&cNo permission.")); return true; }
        if (args.length == 0) { help(sender); return true; }
        if (args[0].equalsIgnoreCase("bounty")) {
            if (!sender.isOp()) { sender.sendMessage(color("&cOnly server operators can manage bounties.")); return true; }
            if (args.length >= 2 && args[1].equalsIgnoreCase("add")) {
                if (args.length < 4) { sender.sendMessage(color("&cUsage: /recxmc bounty add <player> <weapon name>")); return true; }
                Player target = Bukkit.getPlayerExact(args[2]);
                if (target == null) { sender.sendMessage(color("&cThat player must be online.")); return true; }
                String weaponId = keyFor(String.join(" ", Arrays.copyOfRange(args, 3, args.length)));
                if (weaponId == null) { sender.sendMessage(color("&cUnknown weapon. Use tab suggestions.")); return true; }
                Bounty old = bounties.remove(target.getUniqueId());
                if (old != null) old.bar.removeAll();
                int seconds = Math.max(1, getConfig().getInt("bounty.duration-seconds", 1800));
                Bounty bounty = new Bounty(target.getUniqueId(), weaponId, seconds);
                bounties.put(target.getUniqueId(), bounty);
                sender.sendMessage(color("&aBounty placed on &f" + target.getName() + " &afor &b" + weapons.get(weaponId) + "&a."));
                Bukkit.broadcastMessage(color("&c&lBOUNTY! &f" + target.getName() + " &chas a bounty: &b" + weapons.get(weaponId) + "&c!"));
                return true;
            }
            if (args.length >= 3 && args[1].equalsIgnoreCase("remove")) {
                Player target = Bukkit.getPlayerExact(args[2]);
                UUID targetId = target != null ? target.getUniqueId() : Bukkit.getOfflinePlayer(args[2]).getUniqueId();
                Bounty removed = bounties.remove(targetId);
                if (removed == null) sender.sendMessage(color("&cThat player has no active bounty."));
                else { removed.bar.removeAll(); sender.sendMessage(color("&aBounty removed.")); }
                return true;
            }
            if (args.length >= 2 && args[1].equalsIgnoreCase("list")) {
                sender.sendMessage(color("&bActive bounties: &f" + bounties.size()));
                for (Bounty b : bounties.values()) { Player target = Bukkit.getPlayer(b.target); sender.sendMessage(color("&7- &f" + (target == null ? b.target : target.getName()) + " &7| &b" + weapons.get(b.weapon) + " &7| &f" + formatTime(b.remaining))); }
                return true;
            }
            sender.sendMessage(color("&b/recxmc bounty add <player> <weapon>"));
            sender.sendMessage(color("&b/recxmc bounty remove <player>"));
            sender.sendMessage(color("&b/recxmc bounty list"));
            return true;
        }
        if (args[0].equalsIgnoreCase("recipes") || args[0].equalsIgnoreCase("recipe")) {
            if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
            openRecipeBook(p); return true;
        }
        if (args[0].equalsIgnoreCase("set") && args.length >= 2 && args[1].equalsIgnoreCase("recipy")) {
            if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
            openWeaponSelector(p); return true;
        }
        if (args[0].equalsIgnoreCase("ritual")) {
            if (args.length >= 2 && args[1].equalsIgnoreCase("start")) {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (args.length >= 3) { String id=keyFor(String.join(" ", Arrays.copyOfRange(args,2,args.length))); if(id==null){p.sendMessage(color("&cUnknown weapon. Use tab suggestions."));return true;} startRitual(p.getLocation(), id, p); }
                else openWeaponSelector(p);
                return true;
            }
            if (args.length >= 2 && args[1].equalsIgnoreCase("cancel")) {
                if (args.length >= 3) { String id=keyFor(String.join(" ", Arrays.copyOfRange(args,2,args.length))); Ritual found=null; for(Ritual r:rituals.values()) if(r.weapon.equals(id)){found=r;break;} if(found==null)sender.sendMessage("No matching ritual."); else {found.finish(false);sender.sendMessage("Ritual cancelled.");} }
                else if(sender instanceof Player p) { Ritual owned=null; for(Ritual r:rituals.values()) if(r.owner.equals(p.getUniqueId())) { owned=r; break; } if(owned!=null){owned.finish(false);p.sendMessage("Ritual cancelled.");} else p.sendMessage("You do not own an active ritual. Use /recxmc ritual cancel <weapon>.");}
                else sender.sendMessage("Use /recxmc ritual cancel <weapon>."); return true;
            }
            if (args.length >= 2 && args[1].equalsIgnoreCase("stop") && args.length >= 3 && args[2].equalsIgnoreCase("all")) { for(Ritual r:new ArrayList<>(rituals.values()))r.finish(false); sender.sendMessage("All rituals stopped.");return true; }
            if (args.length >= 2 && args[1].equalsIgnoreCase("list")) { sender.sendMessage(color("&bActive rituals: &f"+rituals.size())); for(Ritual r:rituals.values()) sender.sendMessage(color("&7- &b"+weapons.get(r.weapon)+" &7at &f"+coords(r.location))); return true; }
        }
        help(sender); return true;
    }
    private void help(CommandSender s) { s.sendMessage(color("&b/recxmc bounty add <player> <weapon>"));s.sendMessage(color("&b/recxmc ritual start [weapon]"));s.sendMessage(color("&b/recxmc ritual list|cancel [weapon]|stop all"));s.sendMessage(color("&b/recxmc set recipy"));s.sendMessage(color("&b/recxmc recipes")); }
    private String coords(Location l) { return l.getWorld().getName()+" "+l.getBlockX()+" "+l.getBlockY()+" "+l.getBlockZ(); }

    private void openWeaponSelector(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, color("&8CustomRecipes &7| &fSelect Weapon"));
        int slot = 0;
        for (String id : weapons.keySet()) {
            if (slot >= 45) break;
            ItemStack display = weaponIcon(id);
            ItemMeta meta = display.getItemMeta();
            if (meta != null) {
                meta.setLore(List.of(color(recipes.containsKey(id) ? "&aRecipe saved &7| &eClick to edit" : "&7Click to create recipe")));
                display.setItemMeta(meta);
            }
            inv.setItem(slot, display);
            slot++;
        }
        inv.setItem(49, icon("&cClose", Material.BARRIER));
        editorInventories.put(p.getUniqueId(), inv);
        p.openInventory(inv);
        loadMissingWeaponIcons(p, inv, 0);
    }

    private void openRecipeBook(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, color("&8Altar Weapon Recipes"));
        int slot = 0;
        for (String id : weapons.keySet()) {
            if (slot >= 45) break;
            ItemStack display = weaponIcon(id);
            ItemMeta meta = display.getItemMeta();
            if (meta != null) {
                meta.setLore(List.of(color(recipes.containsKey(id) ? "&aClick to view recipe" : "&cRecipe not configured yet")));
                display.setItemMeta(meta);
            }
            inv.setItem(slot, display);
            slot++;
        }
        inv.setItem(49, icon("&cClose", Material.BARRIER));
        editorInventories.put(p.getUniqueId(), inv);
        p.openInventory(inv);
        loadMissingWeaponIcons(p, inv, 0);
    }

    private void openRecipeViewer(Player p, String id) {
        Inventory inv = Bukkit.createInventory(null, 27, color("&8Recipe: " + weapons.get(id)));
        ItemStack[] recipe = recipes.get(id);
        if (recipe != null) for (int i = 0; i < 9; i++) if (recipe[i] != null) inv.setItem(9 + i, recipe[i].clone());
        inv.setItem(22, icon("Back to weapons", Material.ARROW));
        editorInventories.put(p.getUniqueId(), inv);
        recipeViewWeapon.put(p.getUniqueId(), id);
        p.openInventory(inv);
    }

    private void openRecipeEditor(Player p, String id) {
        Inventory inv = Bukkit.createInventory(null, 54, color("&8CustomRecipes &7| &f" + weapons.get(id)));
        ItemStack[] saved = recipes.get(id);
        int[] recipeSlots = {20, 21, 22, 29, 30, 31, 38, 39, 40};
        if (saved != null) {
            for (int i = 0; i < 9; i++) if (saved[i] != null) inv.setItem(recipeSlots[i], saved[i].clone());
        }
        inv.setItem(45, icon("&fSave Recipe", Material.PAPER));
        inv.setItem(46, icon("&aCreate Recipe", Material.LIME_DYE));
        inv.setItem(49, icon("&cCancel", Material.BARRIER));
        inv.setItem(52, icon("&cClear Recipe", Material.RED_DYE));
        editorWeapon.put(p.getUniqueId(), id);
        editorInventories.put(p.getUniqueId(), inv);
        p.openInventory(inv);
    }
    @EventHandler public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        Inventory top = e.getView().getTopInventory();
        if (editorInventories.get(p.getUniqueId()) != top) return;
        String title = ChatColor.stripColor(e.getView().getTitle());
        int raw = e.getRawSlot();

        if (title.startsWith("Altar Weapon Recipes")) {
            e.setCancelled(true);
            if (raw == 49) { p.closeInventory(); return; }
            if (raw < 0 || raw >= 45 || raw >= weapons.size()) return;
            String id = new ArrayList<>(weapons.keySet()).get(raw);
            openRecipeViewer(p, id);
            return;
        }
        if (title.startsWith("Recipe:") && recipeViewWeapon.containsKey(p.getUniqueId())) {
            e.setCancelled(true);
            if (raw == 22) openRecipeBook(p);
            return;
        }
        if (title.startsWith("CustomRecipes") && !editorWeapon.containsKey(p.getUniqueId())) {
            e.setCancelled(true);
            if (raw == 49) { p.closeInventory(); return; }
            if (raw < 0 || raw >= 45 || raw >= weapons.size()) return;
            String id = new ArrayList<>(weapons.keySet()).get(raw);
            openRecipeEditor(p, id);
            return;
        }
        if (title.startsWith("CustomRecipes") && editorWeapon.containsKey(p.getUniqueId())) {
            String id = editorWeapon.get(p.getUniqueId());
            int[] recipeSlots = {20, 21, 22, 29, 30, 31, 38, 39, 40};
            if (raw >= 0 && raw < 45) {
                boolean allowed = false;
                for (int slot : recipeSlots) if (slot == raw) allowed = true;
                if (!allowed) e.setCancelled(true);
                return;
            }
            e.setCancelled(true);
            if (raw == 45 || raw == 46) {
                ItemStack[] matrix = new ItemStack[9];
                for (int i = 0; i < 9; i++) {
                    ItemStack it = top.getItem(recipeSlots[i]);
                    matrix[i] = it == null ? null : it.clone();
                }
                boolean hasItem = Arrays.stream(matrix).anyMatch(it -> it != null && it.getType() != Material.AIR);
                if (!hasItem) { p.sendMessage(color("&cPlace at least one ingredient first.")); return; }
                recipes.put(id, matrix);
                saveRecipes();
                p.sendMessage(color("&aRecipe saved for &b" + weapons.get(id)));
                p.closeInventory();
            } else if (raw == 49) {
                p.closeInventory();
            } else if (raw == 52) {
                for (int slot : recipeSlots) top.setItem(slot, null);
            }
        }
    }
    @EventHandler public void onRecipeDrag(InventoryDragEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        Inventory top = e.getView().getTopInventory();
        if (editorInventories.get(p.getUniqueId()) != top || !editorWeapon.containsKey(p.getUniqueId())) return;
        int[] allowed = {20, 21, 22, 29, 30, 31, 38, 39, 40};
        for (int raw : e.getRawSlots()) {
            if (raw < top.getSize()) {
                boolean valid = false;
                for (int slot : allowed) if (slot == raw) valid = true;
                if (!valid) { e.setCancelled(true); return; }
            }
        }
    }

    @EventHandler public void onClose(InventoryCloseEvent e) { UUID id=e.getPlayer().getUniqueId(); if(editorInventories.get(id)==e.getInventory()){editorInventories.remove(id);editorWeapon.remove(id);recipeViewWeapon.remove(id);} }

    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true) public void onPrepareCraft(PrepareItemCraftEvent e) {
        if(e.getInventory().getResult()==null)return;
        ItemStack[] matrix=e.getInventory().getMatrix();
        for(var entry:recipes.entrySet()) if(matches(matrix,entry.getValue())) { e.getInventory().setResult(icon("&bRitual: "+weapons.get(entry.getKey()),Material.NETHER_STAR)); return; }
    }
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true) public void onCraft(CraftItemEvent e) {
        ItemStack[] matrix=e.getInventory().getMatrix(); String found=null;
        for(var entry:recipes.entrySet()) if(matches(matrix,entry.getValue())) {found=entry.getKey();break;}
        if(found==null)return; e.setCancelled(true);
        if(!(e.getWhoClicked() instanceof Player p))return;
        Location at=e.getInventory().getLocation(); if(at==null)at=p.getLocation();
        for(int i=0;i<9;i++){ItemStack need=recipes.get(found)[i]; if(need!=null && need.getType()!=Material.AIR){ItemStack have=e.getInventory().getMatrix()[i]; if(have!=null){have.setAmount(have.getAmount()-need.getAmount()); if(have.getAmount()<=0)e.getInventory().setItem(i,null);}}}
        startRitual(at.clone().add(.5,1,.5),found,p); e.getInventory().setResult(null);
    }
    private boolean matches(ItemStack[] have,ItemStack[] need) {
        if(have==null||need==null||have.length!=9)return false;
        for(int i=0;i<9;i++){ItemStack a=have[i],b=need[i]; if(b==null||b.getType()==Material.AIR){if(a!=null&&a.getType()!=Material.AIR)return false;} else if(a==null||!a.isSimilar(b)||a.getAmount()<b.getAmount())return false;}
        return true;
    }

    private void startRitual(Location loc,String id,Player owner) {
        if(getConfig().getBoolean("ritual.one-active-ritual-per-world")) for(Ritual r:rituals.values()) if(r.location.getWorld().equals(loc.getWorld())){owner.sendMessage(color("&cA ritual is already active in this world."));return;}
        Ritual r=new Ritual(loc,id,owner.getUniqueId()); rituals.put(UUID.randomUUID(),r); r.begin();
    }
    private final class Ritual {
        final Location location; final String weapon; final UUID owner; final int duration; int elapsed=0; final BossBar bar;
        BukkitRunnable task; Item floatingWeapon; ArmorStand floatingName;
        Ritual(Location l,String w,UUID o){location=l.clone();weapon=w;owner=o;duration=Math.max(5,getConfig().getInt("ritual.duration-seconds",60));bar=Bukkit.createBossBar("",BarColor.BLUE,BarStyle.SEGMENTED_20);}
        void begin(){bar.setVisible(true);for(Player p:location.getWorld().getPlayers())if(p.getLocation().distanceSquared(location)<10000)bar.addPlayer(p); spawnRitualWeapon(this);
            task=new BukkitRunnable(){public void run(){if(!location.getChunk().isLoaded())location.getChunk().load(); elapsed++; double remain=Math.max(0,duration-elapsed);bar.setProgress(Math.max(0,remain/duration));bar.setTitle(color(getConfig().getString("ritual.bossbar-title","&b{weapon} &7| &f{time}s &7| &f{x} {y} {z}").replace("{weapon}",weapons.get(weapon)).replace("{time}",String.valueOf((int)remain)).replace("{world}",location.getWorld().getName()).replace("{x}",String.valueOf(location.getBlockX())).replace("{y}",String.valueOf(location.getBlockY())).replace("{z}",String.valueOf(location.getBlockZ()))));
                for(Player p:location.getWorld().getPlayers())if(p.getLocation().distanceSquared(location)<10000&&!bar.getPlayers().contains(p))bar.addPlayer(p);
                Particle particle;try{particle=Particle.valueOf(getConfig().getString("ritual.particle","END_ROD"));}catch(Exception ex){particle=Particle.END_ROD;}
                location.getWorld().spawnParticle(particle,location.clone().add(0,.4,0),getConfig().getInt("ritual.particle-count",18),getConfig().getDouble("ritual.particle-radius",1.5),.5,getConfig().getDouble("ritual.particle-radius",1.5),.02);
                if(elapsed>=duration){finish(true);cancel();}
            }};task.runTaskTimer(RecXMcRituals.this,0,20);
            location.getWorld().playSound(location,Sound.BLOCK_BEACON_POWER_SELECT,1,1);
        }
        void finish(boolean reward) {
            if (task != null) task.cancel();
            bar.removeAll();
            bar.setVisible(false);
            rituals.values().removeIf(v -> v == this);
            if (floatingWeapon != null && floatingWeapon.isValid()) {
                floatingWeapon.setGravity(true);
                floatingWeapon.setPickupDelay(20);
                floatingWeapon.setVelocity(new Vector(0, -0.35, 0));
                // Keep the glow on the real weapon after it is released.
            } else if (reward) {
                getLogger().warning("Ritual ended without a captured original weapon item: " + weapons.get(weapon));
            }
            // The nameplate is a separate, stationary entity at the altar. It never
            // follows the dropped weapon and fades out shortly after the reward appears.
            if (floatingName != null && floatingName.isValid()) {
                if (reward) {
                    Bukkit.getScheduler().runTaskLater(RecXMcRituals.this, () -> {
                        if (floatingName.isValid()) floatingName.remove();
                    }, 100L);
                } else {
                    floatingName.remove();
                }
            }
        }
    }
    private void spawnRitualWeapon(Ritual ritual) {
        Player receiver = Bukkit.getPlayer(ritual.owner);
        if (receiver == null) return;
        ItemStack[] before = receiver.getInventory().getContents();
        boolean dispatched = Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                "giveweapon " + receiver.getName() + " " + ritual.weapon);
        if (!dispatched) {
            receiver.sendMessage(color("&cOriginal Altar giveweapon command was unavailable."));
            return;
        }
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!rituals.containsValue(ritual)) return;
            ItemStack original = extractNewItem(receiver, before);
            if (original == null) {
                receiver.sendMessage(color("&cCould not capture the original Altar weapon. Check the /giveweapon command."));
                return;
            }
            weaponIcons.putIfAbsent(ritual.weapon, original.clone());
            Location displayAt = ritual.location.clone().add(0.5, 1.35, 0.5);
            Item floating = ritual.location.getWorld().dropItem(displayAt, original);
            ritual.floatingWeapon = floating;
            floating.setGravity(false);
            floating.setVelocity(new Vector(0, 0, 0));
            floating.setPickupDelay(Integer.MAX_VALUE);
            floating.setInvulnerable(true);
            floating.setGlowing(true);
            floating.setCustomName(null);
            floating.setCustomNameVisible(false);

            ArmorStand name = ritual.location.getWorld().spawn(displayAt.clone().add(0, 0.85, 0), ArmorStand.class, stand -> {
                stand.setInvisible(true);
                stand.setMarker(true);
                stand.setGravity(false);
                stand.setInvulnerable(true);
                stand.setCustomName(color("&c&l" + weapons.getOrDefault(ritual.weapon, ritual.weapon)));
                stand.setCustomNameVisible(true);
                stand.setPersistent(false);
                stand.setSilent(true);
            });
            ritual.floatingName = name;

            new BukkitRunnable() {
                double angle = 0;
                @Override public void run() {
                    if (!floating.isValid() || !rituals.containsValue(ritual)) {
                        cancel();
                        return;
                    }
                    angle += Math.PI / 90.0;
                    Location next = displayAt.clone().add(0, Math.sin(angle) * 0.16, 0);
                    next.setYaw((float) Math.toDegrees(angle));
                    floating.teleport(next);
                }
            }.runTaskTimer(this, 1L, 1L);
        }, 2L);
    }

    private ItemStack extractNewItem(Player receiver, ItemStack[] before) {
        ItemStack[] after = receiver.getInventory().getContents();
        for (int i = 0; i < after.length; i++) {
            ItemStack current = after[i];
            ItemStack previous = before[i];
            if (current == null) continue;
            if (previous == null || !current.isSimilar(previous) || current.getAmount() > previous.getAmount()) {
                ItemStack result = current.clone();
                if (previous != null && current.isSimilar(previous)) result.setAmount(current.getAmount() - previous.getAmount());
                if (previous == null || !current.isSimilar(previous)) receiver.getInventory().setItem(i, null);
                else current.setAmount(previous.getAmount());
                if (result.getAmount() > 0) return result;
            }
        }
        return null;
    }
    private String formatTime(int seconds) { return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60); }
    private void startBountyTicker() {
        new BukkitRunnable() { @Override public void run() {
            for (Bounty bounty : new ArrayList<>(bounties.values())) {
                Player target = Bukkit.getPlayer(bounty.target);
                if (target == null || !target.isOnline()) {
                    bounty.bar.removeAll();
                } else {
                    bounty.bar.setTitle(color(getConfig().getString("bounty.bossbar-title", "&cBOUNTY: &f{player} &8| &b{weapon} &8| &f{time} &8| &e{x} {y} {z}")
                            .replace("{player}", target.getName()).replace("{weapon}", weapons.get(bounty.weapon))
                            .replace("{time}", formatTime(bounty.remaining)).replace("{world}", target.getWorld().getName())
                            .replace("{x}", String.valueOf(target.getLocation().getBlockX())).replace("{y}", String.valueOf(target.getLocation().getBlockY())).replace("{z}", String.valueOf(target.getLocation().getBlockZ()))));
                    for (Player viewer : Bukkit.getOnlinePlayers()) if (!bounty.bar.getPlayers().contains(viewer)) bounty.bar.addPlayer(viewer);
                    bounty.bar.setProgress(Math.max(0.0, Math.min(1.0, bounty.remaining / (double) bounty.initialDuration)));
                }
                bounty.remaining--;
                if (bounty.remaining <= 0) {
                    bounties.remove(bounty.target); bounty.bar.removeAll();
                    if (target != null) target.sendMessage(color("&cYour bounty has expired."));
                    Bukkit.broadcastMessage(color("&7The bounty on &f" + (target == null ? "a player" : target.getName()) + " &7has expired."));
                }
            }
        }}.runTaskTimer(this, 20L, 20L);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBountyDeath(PlayerDeathEvent event) {
        Player target = event.getEntity(); Bounty bounty = bounties.remove(target.getUniqueId());
        if (bounty == null) return;
        bounty.bar.removeAll(); Player killer = target.getKiller();
        if (killer == null) { Bukkit.broadcastMessage(color("&cThe bounty on " + target.getName() + " ended, but there was no player killer.")); return; }
        giveOriginalWeaponToPlayer(killer, bounty.weapon);
        Bukkit.broadcastMessage(color("&6&lBOUNTY CLAIMED! &f" + killer.getName() + " &7killed &f" + target.getName() + " &7and claimed &b" + weapons.get(bounty.weapon) + "&7!"));
    }
    private void giveOriginalWeaponToPlayer(Player receiver, String weaponId) {
        // Use Altar's exact internal weapon ID, not the display name.
        boolean dispatched = Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                "giveweapon " + receiver.getName() + " " + weaponId);
        if (!dispatched) receiver.sendMessage(color("&cThe original Altar weapon command was unavailable. No substitute item was given."));
    }
    private final class Bounty {
        final UUID target; final String weapon; final int initialDuration; int remaining; final BossBar bar;
        Bounty(UUID target, String weapon, int seconds) { this.target=target; this.weapon=weapon; this.initialDuration=seconds; this.remaining=seconds; this.bar=Bukkit.createBossBar("", BarColor.RED, BarStyle.SOLID); this.bar.setVisible(true); }
    }

    @Override public List<String> onTabComplete(CommandSender s,Command c,String a,String[] args) {
        if(args.length==1)return List.of("ritual","set","bounty","recipes").stream().filter(x->x.startsWith(args[0].toLowerCase())).toList();
        if(args.length==2&&args[0].equalsIgnoreCase("ritual"))return List.of("start","list","cancel","stop").stream().filter(x->x.startsWith(args[1].toLowerCase())).toList();
        if(args.length==3&&args[0].equalsIgnoreCase("ritual")&&(args[1].equalsIgnoreCase("start")||args[1].equalsIgnoreCase("cancel")))return weapons.values().stream().filter(x->x.toLowerCase().startsWith(args[2].toLowerCase())).toList();
        if(args.length==2&&args[0].equalsIgnoreCase("set"))return List.of("recipy");
        if(args.length==2&&args[0].equalsIgnoreCase("bounty"))return List.of("add","remove","list");
        if(args.length==3&&args[0].equalsIgnoreCase("bounty")&&(args[1].equalsIgnoreCase("add")||args[1].equalsIgnoreCase("remove")))return Bukkit.getOnlinePlayers().stream().map(Player::getName).filter(x->x.toLowerCase().startsWith(args[2].toLowerCase())).toList();
        if(args.length>=4&&args[0].equalsIgnoreCase("bounty")&&args[1].equalsIgnoreCase("add"))return weapons.values().stream().filter(x->x.toLowerCase().startsWith(args[args.length-1].toLowerCase())).toList();
        return Collections.emptyList();
    }
}
