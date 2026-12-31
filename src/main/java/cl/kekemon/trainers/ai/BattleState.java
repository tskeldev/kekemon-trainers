package cl.kekemon.trainers.ai;

import java.util.*;

/**
 * Reconstruye desde el protocolo de Showdown lo que Cobblemon no expone de forma fiable:
 * subidas de stats, volátiles, clima, terreno, hazards y último movimiento.
 */
public final class BattleState {
    public static final class Tracked {
        public final int[] boosts = new int[5];
        public final Set<String> volatiles = new HashSet<>();
        public List<String> types;
        /** Tipo tera: se conserva aunque salga y vuelva a entrar. */
        public String tera;
        public String status, item, lastMove = "";
        public int turnsActive;

        private void leave() {
            Arrays.fill(boosts, 0);
            volatiles.clear();
            types = null;
            lastMove = "";
            turnsActive = 0;
        }
    }

    private static final List<String> STATS = List.of("atk", "def", "spa", "spd", "spe");

    private final Map<String, Tracked> mons = new HashMap<>();
    private final Map<String, String> active = new HashMap<>();
    private final Map<String, Map<String, Integer>> sides = new HashMap<>();
    public String weather = "", terrain = "";
    /** Lado (p1, p2...) que puso el clima o el terreno. */
    public String weatherSide = "", terrainSide = "";
    public boolean trickRoom;
    private int read;
    /** Lado del último que movió: el clima o terreno puesto por un movimiento no trae [of]. */
    private String lastMover = "";

    public Tracked get(String id) { return mons.computeIfAbsent(id, k -> new Tracked()); }

    public int side(String side, String condition) {
        return sides.getOrDefault(side, Map.of()).getOrDefault(condition, 0);
    }

    /** Procesa solo los mensajes nuevos. */
    public void update(List<String> messages) {
        for (; read < messages.size(); read++) {
            for (String line : messages.get(read).split("\n")) {
                if (line.startsWith("|")) apply(line.split("\\|"));
            }
        }
    }

    public static String norm(String text) {
        String s = text.substring(text.indexOf(':') + 1);
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static String arg(String[] a, int i) { return i < a.length ? a[i] : ""; }

    private static String idOf(String ident) {
        int colon = ident.indexOf(':');
        return colon < 0 ? "" : ident.substring(colon + 1).trim();
    }

    private static String sideOf(String ident) { return ident.length() >= 2 ? ident.substring(0, 2) : ""; }

    private static String source(String[] a) {
        for (String part : a) if (part.startsWith("[of] ")) return sideOf(part.substring(5));
        return "";
    }

    private void apply(String[] a) {
        String kind = arg(a, 1), who = arg(a, 2), what = arg(a, 3);
        String id = idOf(who);
        int stat = STATS.indexOf(what);
        switch (kind) {
            case "switch", "drag" -> {
                String slot = who.substring(0, Math.max(0, who.indexOf(':')));
                String old = active.put(slot, id);
                String[] condition = arg(a, 4).split(" ");
                if (!arg(a, 4).isEmpty()) get(id).status = condition.length > 1 ? condition[1] : "";
                // Showdown repite la línea (privada y pública): solo cuenta la primera
                if (id.equals(old)) return;
                if (old != null) get(old).leave();
                get(id).leave();
            }
            case "turn" -> active.values().forEach(m -> get(m).turnsActive++);
            case "move" -> {
                get(id).lastMove = norm(what);
                lastMover = sideOf(who);
            }
            case "cant" -> get(id).lastMove = "";
            case "-boost", "-unboost" -> {
                if (stat < 0) return;
                int n = Integer.parseInt(arg(a, 4).trim()) * (kind.equals("-boost") ? 1 : -1);
                int[] b = get(id).boosts;
                b[stat] = Math.max(-6, Math.min(6, b[stat] + n));
            }
            case "-setboost" -> { if (stat >= 0) get(id).boosts[stat] = Integer.parseInt(arg(a, 4).trim()); }
            case "-clearboost" -> Arrays.fill(get(id).boosts, 0);
            case "-clearallboost" -> mons.values().forEach(t -> Arrays.fill(t.boosts, 0));
            case "-clearnegativeboost" -> {
                int[] b = get(id).boosts;
                for (int i = 0; i < b.length; i++) b[i] = Math.max(0, b[i]);
            }
            case "-invertboost" -> {
                int[] b = get(id).boosts;
                for (int i = 0; i < b.length; i++) b[i] = -b[i];
            }
            case "-copyboost" -> System.arraycopy(get(idOf(what)).boosts, 0, get(id).boosts, 0, 5);
            case "-status" -> get(id).status = what;
            case "-curestatus" -> get(id).status = "";
            case "-item" -> get(id).item = norm(what);
            case "-enditem" -> get(id).item = "";
            case "-terastallize" -> {
                if (!norm(what).equals("stellar")) get(id).tera = norm(what);
            }
            case "-start" -> {
                String effect = norm(what);
                if (effect.equals("typechange")) {
                    get(id).types = new ArrayList<>(Arrays.stream(arg(a, 4).split("/")).map(BattleState::norm).toList());
                } else {
                    get(id).volatiles.add(effect);
                }
            }
            case "-end" -> get(id).volatiles.remove(norm(what));
            case "-weather" -> {
                String w = norm(who);
                if (w.equals("none")) { weather = ""; weatherSide = ""; return; }
                if (arg(a, 3).equals("[upkeep]")) return;
                weather = w;
                weatherSide = source(a).isEmpty() ? lastMover : source(a);
            }
            case "-fieldstart", "-fieldend" -> {
                String effect = norm(who);
                boolean on = kind.equals("-fieldstart");
                if (effect.equals("trickroom")) trickRoom = on;
                if (effect.endsWith("terrain")) {
                    terrain = on ? effect : "";
                    terrainSide = !on ? "" : source(a).isEmpty() ? lastMover : source(a);
                }
            }
            case "-sidestart" -> sides.computeIfAbsent(sideOf(who), k -> new HashMap<>()).merge(norm(what), 1, Integer::sum);
            case "-sideend" -> sides.computeIfAbsent(sideOf(who), k -> new HashMap<>()).remove(norm(what));
            default -> {}
        }
    }
}
