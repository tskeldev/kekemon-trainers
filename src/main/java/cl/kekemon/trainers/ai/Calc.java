package cl.kekemon.trainers.ai;

import cl.kekemon.trainers.ai.Mon.Mv;

import java.util.List;
import java.util.Set;

/** Cálculo de daño y velocidad (gen 9, sin críticos). */
public final class Calc {
    private final BattleState field;

    public Calc(BattleState field) { this.field = field; }

    private static final Set<String> SOUND = Set.of("boomburst", "hypervoice", "bugbuzz", "clangingscales",
            "overdrive", "torchsong", "snarl", "disarmingvoice", "psychicnoise", "alluringvoice");
    private static final Set<String> BALL = Set.of("shadowball", "sludgebomb", "energyball", "focusblast",
            "aurasphere", "gyroball", "electroball", "weatherball", "pyroball", "seedbomb", "mudbomb");
    private static final Set<String> PUNCH = Set.of("machpunch", "bulletpunch", "drainpunch", "icepunch",
            "firepunch", "thunderpunch", "poweruppunch", "shadowpunch", "meteormash", "hammerarm", "jetpunch");
    private static final Set<String> BITE = Set.of("crunch", "bite", "firefang", "icefang", "thunderfang",
            "psychicfangs", "poisonfang", "fishiousrend", "jawlock");
    private static final Set<String> SLICE = Set.of("leafblade", "nightslash", "psychocut", "xscissor",
            "sacredsword", "kowtowcleave", "ceaselessedge", "stoneaxe", "airslash", "aquacutter", "ceruleanedge",
            "behemothblade", "razorshell", "solarblade", "populationbomb", "tachyoncutter");

    public static boolean moldBreaker(Mon m) {
        return Set.of("moldbreaker", "teravolt", "turboblaze").contains(m.ability);
    }

    public String weather(Mon a, Mon b) {
        String none = "";
        for (Mon m : List.of(a, b)) if (m.ability.equals("cloudnine") || m.ability.equals("airlock")) return none;
        return field.weather;
    }

    public boolean grounded(Mon m) {
        return !m.types.contains("flying") && !m.ability.equals("levitate") && !m.item.equals("airballoon");
    }

    private static boolean immuneAbility(String ability, String type, String move) {
        boolean byType = switch (type) {
            case "ground" -> ability.equals("levitate") || ability.equals("eartheater");
            case "fire" -> ability.equals("flashfire") || ability.equals("wellbakedbody");
            case "water" -> ability.equals("waterabsorb") || ability.equals("stormdrain") || ability.equals("dryskin");
            case "electric" -> ability.equals("voltabsorb") || ability.equals("lightningrod") || ability.equals("motordrive");
            case "grass" -> ability.equals("sapsipper");
            default -> false;
        };
        return byType || ability.equals("soundproof") && SOUND.contains(move)
                || ability.equals("bulletproof") && BALL.contains(move);
    }

    /** Daño medio en puntos de vida (tirada alta = resultado * 1.08). No considera precisión. */
    public double damage(Mon a, Mon d, Mv mv) {
        if (!mv.damaging()) return 0;
        String id = mv.id(), type = mv.type(), weather = weather(a, d);
        String defAbility = moldBreaker(a) ? "" : d.ability;
        double power = mv.power();
        boolean physical = mv.physical();

        if (a.ability.equals("pixilate") && type.equals("normal")) { type = "fairy"; power *= 1.2; }
        if (a.ability.equals("aerilate") && type.equals("normal")) { type = "flying"; power *= 1.2; }
        if (a.ability.equals("refrigerate") && type.equals("normal")) { type = "ice"; power *= 1.2; }
        if (id.equals("weatherball") && !weather.isEmpty()) {
            type = weather.startsWith("rain") ? "water" : weather.startsWith("sunny") ? "fire"
                    : weather.startsWith("sand") ? "rock" : "ice";
            power = 100;
        }

        double effect = TypeChart.effect(type, d.types);
        if (id.equals("freezedry") && d.types.contains("water")) effect *= 4;
        if ((a.ability.equals("scrappy") || a.ability.equals("mindseye"))
                && (type.equals("normal") || type.equals("fighting")) && d.types.contains("ghost")) {
            effect = TypeChart.effect(type, d.types.stream().filter(t -> !t.equals("ghost")).toList());
        }
        if (type.equals("ground") && (d.item.equals("airballoon") && !id.equals("thousandarrows"))) effect = 0;
        if (immuneAbility(defAbility, type, id)) effect = 0;
        if (defAbility.equals("wonderguard") && effect <= 1) effect = 0;
        if (effect == 0) return 0;

        if (id.equals("seismictoss") || id.equals("nightshade")) return a.level;
        if (id.equals("superfang") || id.equals("ruination") || id.equals("naturesmadness")) return d.hp / 2.0;
        if (id.equals("finalgambit")) return a.hp;

        if (id.equals("gyroball")) power = Math.min(150, 25 * d.stat(Mon.SPE) / a.stat(Mon.SPE) + 1);
        if (id.equals("electroball")) {
            double r = a.stat(Mon.SPE) / d.stat(Mon.SPE);
            power = r >= 4 ? 150 : r >= 3 ? 120 : r >= 2 ? 80 : r >= 1 ? 60 : 40;
        }
        if (id.equals("storedpower") || id.equals("powertrip")) {
            int ups = 0;
            for (int b : a.boosts) ups += Math.max(0, b);
            power = 20 + 20 * ups;
        }
        if (id.equals("eruption") || id.equals("waterspout") || id.equals("dragonenergy")) power = 150 * a.hpFraction();
        // Peso, felicidad y similares: potencia típica
        if (power <= 1) power = 80;
        if (id.equals("hex") && !d.status.isEmpty()) power *= 2;
        if (id.equals("facade") && !a.status.isEmpty()) power *= 2;
        if (id.equals("acrobatics") && a.item.isEmpty()) power *= 2;
        if (id.equals("knockoff") && !d.item.isEmpty()) power *= 1.5;

        if (a.ability.equals("technician") && power <= 60) power *= 1.5;
        if (a.ability.equals("ironfist") && PUNCH.contains(id)) power *= 1.2;
        if (a.ability.equals("strongjaw") && BITE.contains(id)) power *= 1.5;
        if (a.ability.equals("sharpness") && SLICE.contains(id)) power *= 1.5;
        if (a.ability.equals("sheerforce")) power *= 1.15;

        boolean body = id.equals("bodypress");
        int atkIndex = body ? Mon.DEF : physical ? Mon.ATK : Mon.SPA;
        boolean hitsDef = physical || id.equals("psyshock") || id.equals("psystrike") || id.equals("secretsword");
        int defIndex = hitsDef ? Mon.DEF : Mon.SPD;
        Mon from = id.equals("foulplay") ? d : a;
        int atkStage = defAbility.equals("unaware") ? 0 : from.boosts[atkIndex];
        int defStage = a.ability.equals("unaware") || id.equals("sacredsword") ? 0 : d.boosts[defIndex];
        double atk = from.stat(atkIndex, atkStage);
        double def = d.stat(defIndex, defStage);

        if (physical && (a.ability.equals("hugepower") || a.ability.equals("purepower"))) atk *= 2;
        if (physical && (a.ability.equals("hustle") || a.ability.equals("gorillatactics"))) atk *= 1.5;
        if (physical && a.ability.equals("guts") && !a.status.isEmpty()) atk *= 1.5;
        if (physical && a.item.equals("choiceband") || !physical && a.item.equals("choicespecs")) atk *= 1.5;
        if (!hitsDef && d.item.equals("assaultvest")) def *= 1.5;
        if (d.item.equals("eviolite")) def *= 1.5;
        if (hitsDef && defAbility.equals("furcoat")) def *= 2;
        if (!hitsDef && defAbility.equals("icescales")) def *= 2;
        if (!hitsDef && weather.startsWith("sand") && d.types.contains("rock")) def *= 1.5;
        if (hitsDef && weather.startsWith("snow") && d.types.contains("ice")) def *= 1.5;

        double raw = (2.0 * a.level / 5 + 2) * power * atk / def / 50 + 2;
        if (weather.startsWith("rain") || weather.equals("primordialsea")) {
            if (type.equals("water")) raw *= 1.5;
            if (type.equals("fire")) raw *= 0.5;
        }
        if (weather.startsWith("sunny") || weather.equals("desolateland")) {
            if (type.equals("fire")) raw *= 1.5;
            if (type.equals("water")) raw *= 0.5;
        }
        if (grounded(a) && (field.terrain.equals("electricterrain") && type.equals("electric")
                || field.terrain.equals("grassyterrain") && type.equals("grass")
                || field.terrain.equals("psychicterrain") && type.equals("psychic"))) raw *= 1.3;
        if (field.terrain.equals("mistyterrain") && type.equals("dragon") && grounded(d)) raw *= 0.5;

        if (a.types.contains(type)) raw *= a.ability.equals("adaptability") ? 2 : 1.5;
        else if (a.ability.equals("protean") || a.ability.equals("libero")) raw *= 1.5;
        raw *= effect;

        if (physical && a.status.equals("brn") && !a.ability.equals("guts") && !id.equals("facade")) raw *= 0.5;
        boolean screen = field.side(d.side, "auroraveil") > 0
                || field.side(d.side, physical ? "reflect" : "lightscreen") > 0;
        if (screen && !a.ability.equals("infiltrator")) raw *= 0.5;
        if (a.item.equals("lifeorb")) raw *= 1.3;
        if (a.item.equals("expertbelt") && effect > 1) raw *= 1.2;
        if (a.ability.equals("tintedlens") && effect < 1) raw *= 2;
        if (effect > 1 && Set.of("filter", "solidrock", "prismarmor").contains(defAbility)) raw *= 0.75;
        if (d.hp >= d.maxHp && Set.of("multiscale", "shadowshield").contains(defAbility)) raw *= 0.5;
        if (defAbility.equals("thickfat") && (type.equals("fire") || type.equals("ice"))) raw *= 0.5;
        if (defAbility.equals("heatproof") && type.equals("fire")) raw *= 0.5;
        if (defAbility.equals("purifyingsalt") && type.equals("ghost")) raw *= 0.5;

        raw *= 0.925 * hits(a, id);
        // Sash y Robustez dejan 1 PS si está intacto
        if (d.hp >= d.maxHp && hits(a, id) == 1 && (d.item.equals("focussash") || defAbility.equals("sturdy"))) {
            raw = Math.min(raw, d.hp - 1);
        }
        return raw;
    }

    private static double hits(Mon a, String id) {
        return switch (id) {
            case "bulletseed", "rockblast", "iciclespear", "pinmissile", "tailslap", "scaleshot", "bonerush",
                    "watershuriken", "armthrust" -> a.ability.equals("skilllink") ? 5 : a.item.equals("loadeddice") ? 4.5 : 3.1;
            case "dualwingbeat", "doublekick", "bonemerang", "dragondarts", "dualchop", "doubleironbash" -> 2;
            case "surgingstrikes", "tripleaxel" -> 3;
            case "populationbomb" -> a.item.equals("widelens") ? 8 : 6;
            default -> 1;
        };
    }

    public double speed(Mon m, Mon other) {
        double s = m.stat(Mon.SPE);
        String w = weather(m, other);
        if (m.item.equals("choicescarf")) s *= 1.5;
        if (m.status.equals("par") && !m.ability.equals("quickfeet")) s *= 0.5;
        if (field.side(m.side, "tailwind") > 0) s *= 2;
        if (m.ability.equals("swiftswim") && w.startsWith("rain") || m.ability.equals("chlorophyll") && w.startsWith("sunny")
                || m.ability.equals("sandrush") && w.startsWith("sand") || m.ability.equals("slushrush") && w.startsWith("snow")
                || m.ability.equals("surgesurfer") && field.terrain.equals("electricterrain")) s *= 2;
        return s;
    }

    public int priority(Mon m, Mv mv) {
        int p = mv.priority();
        if (m.ability.equals("prankster") && !mv.damaging()) p++;
        if (m.ability.equals("galewings") && mv.type().equals("flying") && m.hp >= m.maxHp) p++;
        if (mv.id().equals("grassyglide") && field.terrain.equals("grassyterrain")) p++;
        return p;
    }

    public boolean faster(Mon a, Mon b) {
        double sa = speed(a, b), sb = speed(b, a);
        return field.trickRoom ? sa < sb : sa > sb;
    }
}
