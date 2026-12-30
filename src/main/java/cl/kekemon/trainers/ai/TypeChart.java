package cl.kekemon.trainers.ai;

import java.util.Map;
import java.util.Set;

/** Efectividades de tipo (gen 6 en adelante). */
public final class TypeChart {
    private record Row(Set<String> strong, Set<String> weak, Set<String> none) {}

    private static Set<String> s(String list) {
        return list.isEmpty() ? Set.of() : Set.of(list.split(" "));
    }

    private static Row row(String strong, String weak, String none) {
        return new Row(s(strong), s(weak), s(none));
    }

    private static final Map<String, Row> CHART = Map.ofEntries(
            Map.entry("normal", row("", "rock steel", "ghost")),
            Map.entry("fire", row("grass ice bug steel", "fire water rock dragon", "")),
            Map.entry("water", row("fire ground rock", "water grass dragon", "")),
            Map.entry("electric", row("water flying", "electric grass dragon", "ground")),
            Map.entry("grass", row("water ground rock", "fire grass poison flying bug dragon steel", "")),
            Map.entry("ice", row("grass ground flying dragon", "fire water ice steel", "")),
            Map.entry("fighting", row("normal ice rock dark steel", "poison flying psychic bug fairy", "ghost")),
            Map.entry("poison", row("grass fairy", "poison ground rock ghost", "steel")),
            Map.entry("ground", row("fire electric poison rock steel", "grass bug", "flying")),
            Map.entry("flying", row("grass fighting bug", "electric rock steel", "")),
            Map.entry("psychic", row("fighting poison", "psychic steel", "dark")),
            Map.entry("bug", row("grass psychic dark", "fire fighting poison flying ghost steel fairy", "")),
            Map.entry("rock", row("fire ice flying bug", "fighting ground steel", "")),
            Map.entry("ghost", row("psychic ghost", "dark", "normal")),
            Map.entry("dragon", row("dragon", "steel", "fairy")),
            Map.entry("dark", row("psychic ghost", "fighting dark fairy", "")),
            Map.entry("steel", row("ice rock fairy", "fire water electric steel", "")),
            Map.entry("fairy", row("fighting dragon dark", "fire poison steel", "")));

    public static double effect(String attack, Iterable<String> defenders) {
        Row r = CHART.get(attack);
        double total = 1;
        if (r == null) return total;
        for (String d : defenders) {
            if (r.none().contains(d)) return 0;
            if (r.strong().contains(d)) total *= 2;
            if (r.weak().contains(d)) total *= 0.5;
        }
        return total;
    }
}
