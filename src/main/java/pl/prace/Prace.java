package pl.prace;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Ageable;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/** Prace, poziomy, dzienne questy i topka. Dane w prace.yml. */
public final class Prace implements Listener, CommandExecutor {
    private static final class Okno implements InventoryHolder {
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    private static final Material[] IKONY = {Material.DIAMOND_PICKAXE, Material.IRON_AXE,
            Material.WHEAT, Material.FISHING_ROD, Material.IRON_SWORD};

    private final PracePlugin plugin;
    private final Konta konta;
    private final File plik;
    private final YamlConfiguration dane;
    private final NamespacedKey kHolo;
    private boolean zmienione;

    public Prace(PracePlugin plugin, Konta konta) {
        this.plugin = plugin;
        this.konta = konta;
        this.plik = new File(plugin.getDataFolder(), "prace.yml");
        this.dane = YamlConfiguration.loadConfiguration(plik);
        this.kHolo = new NamespacedKey(plugin, "topka");
    }

    public void zapisz() {
        if (!zmienione) return;
        try {
            File tmp = new File(plik.getPath() + ".tmp");
            dane.save(tmp);
            Files.move(tmp.toPath(), plik.toPath(), StandardCopyOption.REPLACE_EXISTING);
            zmienione = false;
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Nie mozna zapisac prace.yml", e);
        }
    }

    // ---------- Postep ----------

    private Zawod praca(UUID id) {
        String s = dane.getString(id + ".praca");
        return s == null ? null : Zawod.znajdz(s);
    }

    private long xp(UUID id, Zawod z) {
        return dane.getLong(id + ".xp." + z.name(), 0);
    }

    private static long ziarno(UUID id) {
        return id.hashCode() * 1_000_003L + LocalDate.now().toEpochDay();
    }

    private String sciezkaQuesta(UUID id, Zawod.Quest q) {
        return id + ".questy." + LocalDate.now().toEpochDay() + "." + q.id();
    }

    private void wybierz(Player p, Zawod z) {
        UUID id = p.getUniqueId();
        dane.set(id + ".praca", z.name());
        dane.set(id + ".nick", p.getName());
        zmienione = true;
        p.sendMessage(PracePlugin.tekst("Pracujesz teraz jako " + z.nazwa + ". " + z.opis + "."));
    }

    private void dodajXp(Player p, Zawod z, long ile) {
        UUID id = p.getUniqueId();
        long przed = xp(id, z);
        dane.set(id + ".xp." + z.name(), przed + ile);
        dane.set(id + ".nick", p.getName());
        zmienione = true;
        int nowy = Zawod.poziom(przed + ile);
        for (int poziom = Zawod.poziom(przed) + 1; poziom <= nowy; poziom++) {
            konta.dodaj(id, poziom * 50L);
            p.sendMessage(PracePlugin.tekst(z.nazwa + ": poziom " + poziom + "! Nagroda: " + (poziom * 50) + "$."));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        }
    }

    /** Wywolywane po kazdej czynnosci w zawodzie. */
    private void akcja(Player p, Zawod z, String cel, int xpBaza, int zaplata) {
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) return;
        UUID id = p.getUniqueId();
        if (praca(id) != z) return;
        int poziom = Zawod.poziom(xp(id, z));
        long wyplata = zaplata == 0 ? 0 : zaplata + poziom / 10;
        konta.dodaj(id, wyplata);
        dodajXp(p, z, xpBaza);

        for (Zawod.Quest q : z.questyNaDzien(ziarno(id))) {
            String sciezka = sciezkaQuesta(id, q);
            int postep = dane.getInt(sciezka, 0);
            if (postep >= q.ile() || !q.pasuje(cel)) continue;
            dane.set(sciezka, postep + 1);
            if (postep + 1 == q.ile()) {
                long nagroda = q.zetony() * (10L + Zawod.poziom(xp(id, z))) / 10;
                konta.dodaj(id, nagroda);
                p.sendMessage(PracePlugin.tekst("Quest ukończony: " + q.nazwa() + " (+" + q.xp() + " XP, +" + nagroda + "$)"));
                dodajXp(p, z, q.xp());
            }
        }
        long teraz = xp(id, z);
        int lvl = Zawod.poziom(teraz);
        p.sendActionBar(PracePlugin.tekst(z.nazwa + " lvl " + lvl
                + (lvl < Zawod.MAX_POZIOM ? " (" + Zawod.xpWPoziomie(teraz) + "/" + (100 * lvl) + " XP)" : " MAX")
                + (wyplata > 0 ? "  +" + wyplata + "$" : "")));
    }

    // ---------- Bloki postawione przez graczy nie daja nagrod ----------

    private NamespacedKey klucz(Block b) {
        return new NamespacedKey(plugin, "p_" + (b.getX() & 15) + "_" + b.getY() + "_" + (b.getZ() & 15));
    }

    private void oznacz(Block b) {
        b.getChunk().getPersistentDataContainer().set(klucz(b), PersistentDataType.BYTE, (byte) 1);
    }

    private boolean postawiony(Block b) {
        return b.getChunk().getPersistentDataContainer().has(klucz(b), PersistentDataType.BYTE);
    }

    private void odznacz(Block b) {
        b.getChunk().getPersistentDataContainer().remove(klucz(b));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void stawianie(BlockPlaceEvent e) {
        oznacz(e.getBlock());
    }

    private void przesuniete(List<Block> bloki, BlockFace kierunek) {
        List<Block> oznaczone = bloki.stream().filter(this::postawiony).toList();
        for (Block b : oznaczone) {
            // z zapasem w obie strony: lepiej nie zaplacic niz dac sie oszukac
            oznacz(b.getRelative(kierunek));
            oznacz(b.getRelative(kierunek.getOppositeFace()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void tlok(BlockPistonExtendEvent e) { przesuniete(e.getBlocks(), e.getDirection()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void tlokWraca(BlockPistonRetractEvent e) { przesuniete(e.getBlocks(), e.getDirection()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void drzewoRosnie(StructureGrowEvent e) {
        for (BlockState s : e.getBlocks()) odznacz(s.getBlock());
    }

    // ---------- Czynnosci ----------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void kopanie(BlockBreakEvent e) {
        Block b = e.getBlock();
        Material m = b.getType();
        String nazwa = m.name();
        boolean postawiony = postawiony(b);
        if (postawiony) odznacz(b);
        Player p = e.getPlayer();

        boolean plon = switch (nazwa) {
            case "WHEAT", "CARROTS", "POTATOES", "BEETROOTS", "NETHER_WART" -> true;
            default -> false;
        };
        if (plon) {
            if (b.getBlockData() instanceof Ageable a && a.getAge() == a.getMaximumAge()) {
                akcja(p, Zawod.FARMER, nazwa, 3, 1);
            }
            return;
        }
        if (postawiony) return;
        if (Tag.LOGS.isTagged(m)) akcja(p, Zawod.DRWAL, nazwa, 4, 2);
        else if (nazwa.endsWith("DIAMOND_ORE") || nazwa.equals("ANCIENT_DEBRIS")) akcja(p, Zawod.GORNIK, nazwa, 20, 15);
        else if (nazwa.endsWith("_ORE")) akcja(p, Zawod.GORNIK, nazwa, 6, 3);
        else if (nazwa.equals("STONE") || nazwa.equals("DEEPSLATE")) akcja(p, Zawod.GORNIK, nazwa, 1, 0);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void lowienie(PlayerFishEvent e) {
        if (e.getState() == PlayerFishEvent.State.CAUGHT_FISH && e.getCaught() instanceof Item i) {
            akcja(e.getPlayer(), Zawod.RYBAK, i.getItemStack().getType().name(), 12, 8);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void zabicie(EntityDeathEvent e) {
        Player p = e.getEntity().getKiller();
        if (p == null || !(e.getEntity() instanceof Enemy)) return;
        if (e.getEntity().getEntitySpawnReason() == CreatureSpawnEvent.SpawnReason.SPAWNER) return;
        akcja(p, Zawod.LOWCA, e.getEntity().getType().name(), 8, 4);
    }

    // ---------- Topka ----------

    /** z == null: suma XP ze wszystkich prac. */
    private List<String> topka(Zawod z) {
        record Wpis(String nick, long xp, int poziomy) {}
        List<Wpis> wpisy = new ArrayList<>();
        for (String id : dane.getKeys(false)) {
            ConfigurationSection s = dane.getConfigurationSection(id);
            if (s == null) continue;
            long suma = 0;
            int poziomy = 0;
            for (Zawod k : z == null ? Zawod.values() : new Zawod[]{z}) {
                long x = s.getLong("xp." + k.name(), 0);
                suma += x;
                if (x > 0) poziomy += Zawod.poziom(x);
            }
            if (suma > 0) wpisy.add(new Wpis(s.getString("nick", "?"), suma, poziomy));
        }
        wpisy.sort(Comparator.comparingLong(Wpis::xp).reversed());
        List<String> wynik = new ArrayList<>();
        for (int i = 0; i < Math.min(10, wpisy.size()); i++) {
            Wpis w = wpisy.get(i);
            wynik.add((i + 1) + ". " + w.nick() + " - lvl " + w.poziomy() + " (" + w.xp() + " XP)");
        }
        if (wynik.isEmpty()) wynik.add("Nikt jeszcze nie pracował.");
        return wynik;
    }

    private String napisTopki() {
        return "TOPKA PRAC\n" + String.join("\n", topka(null));
    }

    void odswiezHologramy() {
        String napis = napisTopki();
        for (World w : Bukkit.getWorlds()) {
            for (TextDisplay t : w.getEntitiesByClass(TextDisplay.class)) {
                if (t.getPersistentDataContainer().has(kHolo, PersistentDataType.BYTE)) t.text(PracePlugin.tekst(napis));
            }
        }
    }

    private void hologram(Player p, boolean usun) {
        if (usun) {
            int ile = 0;
            for (TextDisplay t : p.getWorld().getEntitiesByClass(TextDisplay.class)) {
                if (t.getPersistentDataContainer().has(kHolo, PersistentDataType.BYTE)
                        && t.getLocation().distanceSquared(p.getLocation()) < 25) {
                    t.remove();
                    ile++;
                }
            }
            p.sendMessage(PracePlugin.tekst("Usunięto hologramów: " + ile));
            return;
        }
        p.getWorld().spawn(p.getLocation().add(0, 1, 0), TextDisplay.class, t -> {
            t.setBillboard(Display.Billboard.CENTER);
            t.getPersistentDataContainer().set(kHolo, PersistentDataType.BYTE, (byte) 1);
            t.text(PracePlugin.tekst(napisTopki()));
        });
    }

    // ---------- GUI i komenda ----------

    private static ItemStack item(Material m, String nazwa, List<String> opis) {
        ItemStack stos = new ItemStack(m);
        ItemMeta meta = stos.getItemMeta();
        meta.displayName(PracePlugin.tekst(nazwa));
        meta.lore(opis.stream().map(PracePlugin::tekst).toList());
        stos.setItemMeta(meta);
        return stos;
    }

    private List<String> opisQuestow(UUID id, Zawod z) {
        List<String> linie = new ArrayList<>();
        for (Zawod.Quest q : z.questyNaDzien(ziarno(id))) {
            int postep = dane.getInt(sciezkaQuesta(id, q), 0);
            linie.add(q.nazwa() + ": " + (postep >= q.ile() ? "GOTOWE" : postep + "/" + q.ile()));
        }
        return linie;
    }

    private void otworz(Player p) {
        Okno o = new Okno();
        o.inv = Bukkit.createInventory(o, 27, PracePlugin.tekst("Prace"));
        rysuj(p, o.inv);
        p.openInventory(o.inv);
    }

    private void rysuj(Player p, Inventory inv) {
        inv.clear();
        UUID id = p.getUniqueId();
        Zawod aktualna = praca(id);
        for (Zawod z : Zawod.values()) {
            long x = xp(id, z);
            int lvl = Zawod.poziom(x);
            inv.setItem(11 + z.ordinal(), item(IKONY[z.ordinal()],
                    z.nazwa + (z == aktualna ? " (twoja praca)" : ""),
                    List.of(z.opis, "Poziom: " + lvl,
                            lvl < Zawod.MAX_POZIOM ? "XP: " + Zawod.xpWPoziomie(x) + "/" + (100 * lvl) : "Poziom MAX",
                            z == aktualna ? "" : "Kliknij, aby zacząć")));
        }
        inv.setItem(3, item(Material.WRITABLE_BOOK, "Dzisiejsze questy",
                aktualna == null ? List.of("Najpierw wybierz pracę") : opisQuestow(id, aktualna)));
        inv.setItem(5, item(Material.GOLD_BLOCK, "Topka prac", topka(null)));
        inv.setItem(22, item(Material.BARRIER, "Rzuć pracę", List.of("Poziomy zostają")));
    }

    @EventHandler
    public void klik(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Okno o)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot();
        if (slot >= 11 && slot < 11 + Zawod.values().length) {
            Zawod z = Zawod.values()[slot - 11];
            if (praca(p.getUniqueId()) != z) wybierz(p, z);
        } else if (slot == 22 && praca(p.getUniqueId()) != null) {
            rzuc(p);
        } else {
            return;
        }
        rysuj(p, o.inv);
    }

    @EventHandler
    public void przeciaganie(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Okno) e.setCancelled(true);
    }

    private void rzuc(Player p) {
        dane.set(p.getUniqueId() + ".praca", null);
        zmienione = true;
        p.sendMessage(PracePlugin.tekst("Rzuciłeś pracę."));
    }

    @Override
    public boolean onCommand(CommandSender nadawca, Command komenda, String label, String[] args) {
        if (!(nadawca instanceof Player p)) {
            nadawca.sendMessage("Ta komenda jest tylko dla graczy.");
            return true;
        }
        String co = args.length == 0 ? "" : args[0].toLowerCase();
        switch (co) {
            case "" -> otworz(p);
            case "wybierz" -> {
                Zawod z = args.length == 2 ? Zawod.znajdz(args[1]) : null;
                if (z == null) p.sendMessage(PracePlugin.tekst("Prace: " + Arrays.toString(Zawod.values())));
                else wybierz(p, z);
            }
            case "rzuc" -> rzuc(p);
            case "questy" -> {
                Zawod z = praca(p.getUniqueId());
                if (z == null) p.sendMessage(PracePlugin.tekst("Najpierw wybierz pracę: /praca"));
                else opisQuestow(p.getUniqueId(), z).forEach(l -> p.sendMessage(PracePlugin.tekst(l)));
            }
            case "topka" -> {
                Zawod z = args.length == 2 ? Zawod.znajdz(args[1]) : null;
                p.sendMessage(PracePlugin.tekst("TOPKA: " + (z == null ? "wszystkie prace" : z.nazwa)));
                topka(z).forEach(l -> p.sendMessage(PracePlugin.tekst(l)));
            }
            case "holo" -> {
                if (!p.hasPermission("prace.admin")) p.sendMessage(PracePlugin.tekst("Brak uprawnień."));
                else hologram(p, args.length == 2 && args[1].equalsIgnoreCase("usun"));
            }
            default -> { return false; }
        }
        return true;
    }
}
