package pl.prace;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Definicje zawodow i questow (bez zaleznosci od Minecrafta). */
public enum Zawod {
    GORNIK("Górnik", "Kop kamień i rudy"),
    DRWAL("Drwal", "Ścinaj drzewa"),
    FARMER("Farmer", "Zbieraj dojrzałe plony"),
    RYBAK("Rybak", "Łów na wędkę"),
    LOWCA("Łowca", "Zabijaj potwory");

    public static final int MAX_POZIOM = 50;

    /** cele: fragmenty nazw, np. "COAL_ORE"; pusta lista = dowolna akcja zawodu. */
    public record Quest(String id, String nazwa, int ile, int xp, int zetony, List<String> cele) {
        public boolean pasuje(String cel) {
            return cele.isEmpty() || cele.stream().anyMatch(cel::endsWith);
        }
    }

    public final String nazwa;
    public final String opis;

    Zawod(String nazwa, String opis) {
        this.nazwa = nazwa;
        this.opis = opis;
    }

    private static Quest q(String id, String nazwa, int ile, int xp, int zetony, String... cele) {
        return new Quest(id, nazwa, ile, xp, zetony, List.of(cele));
    }

    public List<Quest> pula() {
        return switch (this) {
            case GORNIK -> List.of(q("g1", "Wykop 200 bloków", 200, 150, 150),
                    q("g2", "Wykop 32 rudy węgla", 32, 120, 120, "COAL_ORE"),
                    q("g3", "Wykop 24 rudy żelaza", 24, 180, 200, "IRON_ORE"),
                    q("g4", "Wykop 5 rud diamentu", 5, 300, 400, "DIAMOND_ORE"));
            case DRWAL -> List.of(q("d1", "Zetnij 100 pni", 100, 150, 150),
                    q("d2", "Zetnij 48 dębów", 48, 120, 120, "OAK_LOG"),
                    q("d3", "Zetnij 48 brzóz", 48, 140, 150, "BIRCH_LOG"),
                    q("d4", "Zetnij 48 świerków", 48, 140, 150, "SPRUCE_LOG"));
            case FARMER -> List.of(q("f1", "Zbierz 150 plonów", 150, 150, 150),
                    q("f2", "Zbierz 64 pszenicy", 64, 120, 120, "WHEAT"),
                    q("f3", "Zbierz 64 marchewek", 64, 130, 130, "CARROTS"),
                    q("f4", "Zbierz 64 ziemniaków", 64, 130, 130, "POTATOES"));
            case RYBAK -> List.of(q("r1", "Złów 20 rzeczy", 20, 150, 180),
                    q("r2", "Złów 12 dorszy", 12, 140, 160, "COD"),
                    q("r3", "Złów 5 łososi", 5, 140, 160, "SALMON"),
                    q("r4", "Złów 40 rzeczy", 40, 300, 350));
            case LOWCA -> List.of(q("l1", "Zabij 40 potworów", 40, 180, 180),
                    q("l2", "Zabij 20 zombie", 20, 120, 130, "ZOMBIE"),
                    q("l3", "Zabij 15 szkieletów", 15, 140, 160, "SKELETON"),
                    q("l4", "Zabij 10 creeperów", 10, 180, 220, "CREEPER"));
        };
    }

    /** 3 questy na dzien, te same dla gracza przez caly dzien. */
    public List<Quest> questyNaDzien(long ziarno) {
        List<Quest> lista = new ArrayList<>(pula());
        Collections.shuffle(lista, new Random(ziarno * 31 + ordinal()));
        return lista.subList(0, 3);
    }

    /** Z poziomu n na n+1 potrzeba 100*n XP. */
    public static int poziom(long xp) {
        int p = 1;
        while (p < MAX_POZIOM && xp >= 100L * p) xp -= 100L * p++;
        return p;
    }

    public static long xpWPoziomie(long xp) {
        for (int p = 1; p < MAX_POZIOM && xp >= 100L * p; p++) xp -= 100L * p;
        return xp;
    }

    public static Zawod znajdz(String s) {
        for (Zawod z : values()) {
            if (z.name().equalsIgnoreCase(s) || z.nazwa.equalsIgnoreCase(s)) return z;
        }
        return null;
    }
}
