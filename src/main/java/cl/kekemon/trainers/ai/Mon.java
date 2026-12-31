package cl.kekemon.trainers.ai;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Foto de un Pokémon tal como la IA lo ve este turno (Java puro). */
public final class Mon {
    public static final int ATK = 0, DEF = 1, SPA = 2, SPD = 3, SPE = 4;

    public record Mv(String id, String type, String category, double power, double accuracy, int priority) {
        public boolean damaging() { return !category.equals("status"); }
        public boolean physical() { return category.equals("physical"); }
    }

    public String id = "", side = "", ability = "", item = "", status = "", lastMove = "";
    public List<String> types = new ArrayList<>();
    public final int[] stats = {1, 1, 1, 1, 1};
    public final int[] boosts = new int[5];
    public final List<Mv> moves = new ArrayList<>();
    public final Set<String> volatiles = new HashSet<>();
    public int level = 50, hp = 1, maxHp = 1, turnsActive;

    public double hpFraction() { return (double) hp / Math.max(1, maxHp); }

    public double stat(int index, int stage) {
        double factor = stage >= 0 ? (2.0 + stage) / 2 : 2.0 / (2 - stage);
        return Math.max(1, stats[index] * factor);
    }

    public double stat(int index) { return stat(index, boosts[index]); }

    public boolean physicalAttacker() { return stats[ATK] >= stats[SPA]; }
}
