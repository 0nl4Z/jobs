package pl.prace;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.plugin.java.JavaPlugin;

public final class PracePlugin extends JavaPlugin {
    private Prace prace;

    @Override
    public void onEnable() {
        getDataFolder().mkdirs();
        Konta konta = new Konta(this);
        prace = new Prace(this, konta);
        getServer().getPluginManager().registerEvents(prace, this);
        getCommand("praca").setExecutor(prace);
        getServer().getScheduler().runTask(this, () -> {
            if (!konta.dziala()) getLogger().severe("Brak Vault lub pluginu ekonomii! Wyplaty nie dzialaja.");
        });
        // zapis i odswiezanie topki co 30 sekund
        getServer().getScheduler().runTaskTimer(this, () -> {
            prace.zapisz();
            prace.odswiezHologramy();
        }, 600L, 600L);
    }

    @Override
    public void onDisable() {
        if (prace != null) prace.zapisz();
    }

    static Component tekst(String s) {
        return Component.text(s, NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false);
    }
}
