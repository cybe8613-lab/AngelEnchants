package ru.angel.enchants;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.TileState;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.Sound;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * AngelEnchants — бывший FusionEnchants. Чары те же (светлячок, грабитель, бур, мудрец, лесоруб, телепатия),
 * добавлена автопереплавка, и чары теперь можно накладывать по несколько на один предмет.
 */
public final class AngelEnchants extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {

    public enum CE {
        LIGHTNER_BOOK("lightner"),
        STEALER_BOOK("stealer"),
        DRILL_BOOK("drill"),
        WISDOM_BOOK("wisdom"),
        WOODCUTTER_BOOK("woodcutter"),
        TELEPATION_BOOK("telepation"),
        AUTOSMELT_BOOK("autosmelt");

        public final String metaId;

        CE(String metaId) {
            this.metaId = metaId;
        }
    }

    /** Предметы и книги, сделанные старым плагином, лежат под этим пространством имён — читаем и его. */
    private static final String LEGACY_NS = "fusionenchants";

    private static final Set<Material> SHULKERS = EnumSet.of(Material.SHULKER_BOX,
            Material.WHITE_SHULKER_BOX, Material.ORANGE_SHULKER_BOX, Material.MAGENTA_SHULKER_BOX,
            Material.LIGHT_BLUE_SHULKER_BOX, Material.YELLOW_SHULKER_BOX, Material.LIME_SHULKER_BOX,
            Material.PINK_SHULKER_BOX, Material.GRAY_SHULKER_BOX, Material.LIGHT_GRAY_SHULKER_BOX,
            Material.CYAN_SHULKER_BOX, Material.PURPLE_SHULKER_BOX, Material.BLUE_SHULKER_BOX,
            Material.BROWN_SHULKER_BOX, Material.GREEN_SHULKER_BOX, Material.RED_SHULKER_BOX,
            Material.BLACK_SHULKER_BOX);
    private static final Set<Material> TALL_FLOWERS = EnumSet.of(
            Material.PEONY, Material.ROSE_BUSH, Material.LILAC, Material.SUNFLOWER);
    private static final BlockFace[] FACES = {
            BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};

    private final Set<UUID> damagedPlayers = new HashSet<>();
    private final Set<UUID> busy = new HashSet<>();
    private final Map<CE, NamespacedKey> appliedKeys = new EnumMap<>(CE.class);
    private final Map<CE, NamespacedKey> bookKeys = new EnumMap<>(CE.class);
    private final Map<CE, NamespacedKey> legacyAppliedKeys = new EnumMap<>(CE.class);
    private final Map<CE, NamespacedKey> legacyBookKeys = new EnumMap<>(CE.class);

    private boolean vault;
    private Map<Material, ItemStack> smeltMap;

    // ------------------------------------------------------------------ enable

    @Override
    public void onEnable() {
        saveDefaultConfig();
        for (CE ce : CE.values()) {
            bookKeys.put(ce, new NamespacedKey(this, ce.metaId));
            appliedKeys.put(ce, new NamespacedKey(this, ce.metaId + "_applied"));
            legacyBookKeys.put(ce, NamespacedKey.fromString(LEGACY_NS + ":" + ce.metaId));
            legacyAppliedKeys.put(ce, NamespacedKey.fromString(LEGACY_NS + ":" + ce.metaId + "_applied"));
        }
        vault = getServer().getPluginManager().getPlugin("Vault") != null;
        if (!vault) getLogger().warning("Vault не установлен — чар «Грабитель» не будет работать.");

        getServer().getPluginManager().registerEvents(this, this);
        PluginCommand cmd = getCommand("angelenchants");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
    }

    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s != null ? s : "");
    }

    private boolean isSpawnWorld(World w) {
        return w.getName().equalsIgnoreCase(getConfig().getString("spawnWorld", "spawn"));
    }

    // ------------------------------------------------------------------ данные предмета

    private boolean hasCustomEnchant(ItemStack item, CE ce) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) return false;
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        NamespacedKey k = appliedKeys.get(ce);
        NamespacedKey legacy = legacyAppliedKeys.get(ce);
        return (k != null && pdc.has(k, PersistentDataType.BYTE))
                || (legacy != null && pdc.has(legacy, PersistentDataType.BYTE));
    }

    private CE getEnchantFromBook(ItemStack book) {
        if (book == null || book.getType() != Material.ENCHANTED_BOOK || !book.hasItemMeta()) return null;
        PersistentDataContainer pdc = book.getItemMeta().getPersistentDataContainer();
        for (CE ce : CE.values()) {
            String v = pdc.get(bookKeys.get(ce), PersistentDataType.STRING);
            if (v == null && legacyBookKeys.get(ce) != null) {
                v = pdc.get(legacyBookKeys.get(ce), PersistentDataType.STRING);
            }
            if (ce.name().equals(v)) return ce;
        }
        return null;
    }

    /** Теперь НЕ запрещает совмещать чары — только проверяет предмет и что такого чара ещё нет. */
    private boolean isEligible(ItemStack item, CE ce) {
        if (item == null || item.getType() == Material.AIR) return false;
        List<String> allowed = getConfig().getStringList(ce.metaId + ".items");
        if (!allowed.contains(item.getType().name())) return false;
        return !hasCustomEnchant(item, ce);
    }

    private ItemStack applyEnchant(ItemStack item, CE ce) {
        ItemStack result = item.clone();
        ItemMeta meta = result.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(appliedKeys.get(ce), PersistentDataType.BYTE, (byte) 1);
            List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
            List<String> add = getConfig().getStringList(ce.metaId + ".lore");
            if (!add.isEmpty()) {
                lore.add(color(add.toString().replace("[", "").replace("]", "")));
            }
            meta.setLore(lore);
            meta.setEnchantmentGlintOverride(true);
            result.setItemMeta(meta);
        }
        return result;
    }

    private ItemStack createBook(CE ce) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(bookKeys.get(ce), PersistentDataType.STRING, ce.name());
            meta.setDisplayName(color(getConfig().getString(ce.metaId + ".name", "&cName not found")));
            List<String> lore = getConfig().getStringList(ce.metaId + ".lore");
            meta.setLore(lore.stream().map(this::color).collect(Collectors.toList()));
            book.setItemMeta(meta);
        }
        return book;
    }

    // ------------------------------------------------------------------ команда

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        boolean perm = sender.hasPermission("angelenchants.admin") || sender.hasPermission("topkaEnchants.admin");
        if (!perm || args.length < 2) {
            sender.sendMessage(color(getConfig().getString("usage")));
            return true;
        }
        CE ce = parseEnchant(args[0]);
        if (ce == null) {
            sender.sendMessage(color(getConfig().getString("notFoundItem")));
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target != null) {
            for (ItemStack left : target.getInventory().addItem(createBook(ce)).values()) {
                target.getWorld().dropItemNaturally(target.getLocation(), left);
            }
        }
        return true;
    }

    private CE parseEnchant(String raw) {
        String up = raw.toUpperCase(Locale.ROOT);
        if (up.equals("TELEPATHY") || up.equals("TELEPATHY_BOOK")) up = "TELEPATION";
        try {
            return CE.valueOf(up);
        } catch (IllegalArgumentException ignored) {
        }
        try {
            return CE.valueOf(up + "_BOOK");
        } catch (IllegalArgumentException ignored) {
        }
        return null;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return Arrays.stream(CE.values()).map(CE::name).collect(Collectors.toList());
        }
        return null;
    }

    // ------------------------------------------------------------------ ломание блоков

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (busy.contains(p.getUniqueId())) return;
        ItemStack tool = p.getInventory().getItemInMainHand();
        if (!tool.hasItemMeta()) return;
        Block origin = e.getBlock();
        if (isSpawnWorld(origin.getWorld())) return;

        boolean drill = hasCustomEnchant(tool, CE.DRILL_BOOK);
        boolean tele = hasCustomEnchant(tool, CE.TELEPATION_BOOK);
        boolean wood = hasCustomEnchant(tool, CE.WOODCUTTER_BOOK);
        boolean smelt = hasCustomEnchant(tool, CE.AUTOSMELT_BOOK);
        if (!drill && !tele && !wood && !smelt) return;

        Material type = origin.getType();
        if (tele) {
            if (SHULKERS.contains(type)) {
                p.sendMessage(color(getConfig().getString("cantBreakShulker")));
                e.setCancelled(true);
                return;
            }
            if (TALL_FLOWERS.contains(type)) {
                e.setCancelled(true);
                return;
            }
        }

        // Основной блок: телепатия / автопереплавка забирают его дроп
        if ((tele || smelt) && e.isDropItems() && !isTile(origin)) {
            Collection<ItemStack> drops = origin.getDrops(tool, p);
            e.setDropItems(false);
            if (tele && e.getExpToDrop() > 0) {
                p.giveExp(e.getExpToDrop());
                e.setExpToDrop(0);
            }
            deliver(p, origin.getLocation().add(0.5, 0.5, 0.5), drops, tele, smelt);
        }

        // Дополнительные блоки: бур 3x3x3 и лесоруб
        Set<Block> extras = new LinkedHashSet<>();
        if (drill) collectCube(origin, extras);
        if (wood && type.name().endsWith("_LOG")) {
            Set<Block> tree = new HashSet<>();
            collectTree(origin, tree);
            extras.addAll(tree);
        }
        extras.remove(origin);
        if (extras.isEmpty()) return;

        busy.add(p.getUniqueId());
        try {
            for (Block b : extras) {
                Material m = b.getType();
                if (m == Material.AIR || m == Material.BEDROCK) continue;
                breakExtra(p, b, tool, tele, smelt);
            }
        } finally {
            busy.remove(p.getUniqueId());
        }
    }

    private boolean isTile(Block b) {
        return b.getState(false) instanceof TileState;
    }

    private void collectCube(Block origin, Set<Block> out) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Block b = origin.getRelative(dx, dy, dz);
                    Material m = b.getType();
                    if (m == Material.BEDROCK || m == Material.AIR || b.isLiquid()) continue;
                    out.add(b);
                }
            }
        }
    }

    /** Все соединённые брёвна (по граням), как и раньше — не больше ~300 блоков. */
    private void collectTree(Block start, Set<Block> tree) {
        Deque<Block> queue = new ArrayDeque<>();
        tree.add(start);
        queue.add(start);
        while (!queue.isEmpty() && tree.size() <= 300) {
            Block c = queue.poll();
            for (BlockFace f : FACES) {
                Block n = c.getRelative(f);
                if (tree.contains(n) || !n.getType().name().endsWith("_LOG")) continue;
                tree.add(n);
                queue.add(n);
                if (tree.size() > 300) return;
            }
        }
    }

    /** Ломает дополнительный блок. Шлёт BlockBreakEvent, чтобы WorldGuard и другие приваты работали. */
    private void breakExtra(Player p, Block b, ItemStack tool, boolean tele, boolean smelt) {
        BlockBreakEvent ev = new BlockBreakEvent(b, p);
        Bukkit.getPluginManager().callEvent(ev);
        if (ev.isCancelled()) return;

        Material m = b.getType();
        boolean manual = (tele || smelt) && !isTile(b) && !SHULKERS.contains(m) && !TALL_FLOWERS.contains(m);
        if (!manual) {
            b.breakNaturally(tool);
            return;
        }
        Collection<ItemStack> drops = ev.isDropItems() ? b.getDrops(tool, p) : List.of();
        Location center = b.getLocation().add(0.5, 0.5, 0.5);
        int exp = tool.containsEnchantment(Enchantment.SILK_TOUCH) ? 0 : oreExp(m);
        b.setType(Material.AIR);
        deliver(p, center, drops, tele, smelt);
        if (exp > 0) {
            if (tele) {
                p.giveExp(exp);
            } else {
                final int amount = exp;
                center.getWorld().spawn(center, ExperienceOrb.class, orb -> orb.setExperience(amount));
            }
        }
    }

    private int oreExp(Material m) {
        String n = m.name();
        Random r = ThreadLocalRandom.current();
        if (n.endsWith("COAL_ORE")) return r.nextInt(3);
        if (n.endsWith("DIAMOND_ORE") || n.endsWith("EMERALD_ORE")) return 3 + r.nextInt(5);
        if (n.endsWith("LAPIS_ORE")) return 2 + r.nextInt(4);
        if (n.endsWith("REDSTONE_ORE")) return 1 + r.nextInt(5);
        if (n.equals("NETHER_QUARTZ_ORE")) return 2 + r.nextInt(4);
        if (n.equals("NETHER_GOLD_ORE")) return r.nextInt(2);
        return 0;
    }

    private void deliver(Player p, Location at, Collection<ItemStack> drops, boolean tele, boolean smelt) {
        for (ItemStack st : drops) {
            if (st == null || st.getType() == Material.AIR) continue;
            if (smelt) st = smelt(st);
            if (tele) {
                for (ItemStack left : p.getInventory().addItem(st).values()) {
                    p.getWorld().dropItemNaturally(p.getLocation(), left);
                }
            } else {
                at.getWorld().dropItemNaturally(at, st);
            }
        }
    }

    // ------------------------------------------------------------------ автопереплавка

    private ItemStack smelt(ItemStack st) {
        List<String> only = getConfig().getStringList("autosmelt.materials");
        if (!only.isEmpty() && !only.contains(st.getType().name())) return st;
        ItemStack res = recipes().get(st.getType());
        if (res == null) return st;
        ItemStack out = res.clone();
        out.setAmount(Math.min(out.getMaxStackSize(), st.getAmount() * res.getAmount()));
        return out;
    }

    private Map<Material, ItemStack> recipes() {
        if (smeltMap != null) return smeltMap;
        Map<Material, ItemStack> map = new EnumMap<>(Material.class);
        Iterator<Recipe> it = Bukkit.recipeIterator();
        while (it.hasNext()) {
            Recipe r = it.next();
            if (r instanceof FurnaceRecipe fr && fr.getInputChoice() instanceof RecipeChoice.MaterialChoice mc) {
                for (Material m : mc.getChoices()) map.putIfAbsent(m, fr.getResult());
            }
        }
        smeltMap = map;
        return map;
    }

    // ------------------------------------------------------------------ бой

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player attacker) || !(e.getEntity() instanceof Player victim)) return;
        ItemStack hand = attacker.getInventory().getItemInMainHand();
        if (hasCustomEnchant(hand, CE.LIGHTNER_BOOK)) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 200, 1));
        }
        if (hasCustomEnchant(hand, CE.STEALER_BOOK)) {
            damagedPlayers.add(victim.getUniqueId());
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        if (!(e.getEntity() instanceof Player victim)) {
            Player killer = e.getEntity().getKiller();
            if (killer != null && hasCustomEnchant(killer.getInventory().getItemInMainHand(), CE.WISDOM_BOOK)) {
                e.setDroppedExp(e.getDroppedExp() * 2);
            }
            return;
        }
        Player killer = victim.getKiller();
        boolean marked = damagedPlayers.remove(victim.getUniqueId());
        if (killer == null || !marked) return;
        if (!hasCustomEnchant(killer.getInventory().getItemInMainHand(), CE.STEALER_BOOK)) return;
        if (!vault || !StealerEconomy.available()) return;

        double fraction = getConfig().getDouble("stealerPercent", 50.0) / 100.0;
        double amount = Math.min(StealerEconomy.balance(victim) * fraction, 100000.0);
        if (amount <= 0) return;
        StealerEconomy.take(victim, amount);
        StealerEconomy.give(killer, amount);
        String money = String.valueOf((int) amount);
        killer.sendMessage(color(getConfig().getString("stealerKillMessage")).replace("%money%", money));
        victim.sendMessage(color(getConfig().getString("stealerVictimMessage")).replace("%money%", money));
    }

    // ------------------------------------------------------------------ наковальня

    @EventHandler
    public void onPrepareAnvil(PrepareAnvilEvent e) {
        if (e.getView().getType() != InventoryType.ANVIL) return;
        AnvilInventory inv = e.getInventory();
        ItemStack item = inv.getItem(0);
        CE ce = getEnchantFromBook(inv.getItem(1));
        if (ce != null && isEligible(item, ce)) {
            e.setResult(applyEnchant(item, ce));
        }
    }

    @EventHandler
    public void onAnvilClick(InventoryClickEvent e) {
        if (e.getView().getType() != InventoryType.ANVIL || e.getRawSlot() != 2) return;
        if (!(e.getWhoClicked() instanceof Player p)) return;
        AnvilInventory inv = (AnvilInventory) e.getInventory();
        ItemStack item = inv.getItem(0);
        CE ce = getEnchantFromBook(inv.getItem(1));
        if (ce == null || !isEligible(item, ce)) return;

        e.setCancelled(true);
        ItemStack result = applyEnchant(item, ce);
        inv.setItem(0, null);
        inv.setItem(1, null);
        for (ItemStack left : p.getInventory().addItem(result).values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), left);
      
