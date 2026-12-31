package cl.kekemon.trainers.ai;

import cl.kekemon.trainers.ai.Mon.Mv;

import java.util.*;

/**
 * Decisiones de la IA (Java puro). Orden: rematar, sobrevivir, dormir/quemar, frenar el seteo rival,
 * setear, curarse o hacer stall, hazards y pegar.
 */
public final class Brain {
    /** move == null significa cambiar a 'switchTo'. target puede ser null. */
    public record Action(Mv move, Mon target, Mon switchTo) {}

    public static final Set<String> PROTECT = Set.of("protect", "detect", "spikyshield", "kingsshield",
            "banefulbunker", "silktrap", "burningbulwark", "obstruct", "maxguard");
    private static final Set<String> RECOVERY = Set.of("recover", "roost", "softboiled", "slackoff",
            "moonlight", "morningsun", "synthesis", "milkdrink", "shoreup", "strengthsap", "rest");
    private static final Set<String> SLEEP = Set.of("spore", "sleeppowder", "hypnosis", "lovelykiss", "sing",
            "darkvoid", "grasswhistle", "yawn");
    private static final Set<String> HAZARDS = Set.of("stealthrock", "spikes", "toxicspikes", "stickyweb");
    private static final Set<String> RESET = Set.of("haze", "roar", "whirlwind", "dragontail", "circlethrow", "clearsmog");
    private static final Map<String, String> WEATHERS = Map.of("raindance", "raindance", "sunnyday", "sunnyday",
            "sandstorm", "sandstorm", "snowscape", "snowscape", "chillyreception", "snowscape");
    private static final Set<String> TERRAINS = Set.of("electricterrain", "grassyterrain", "mistyterrain", "psychicterrain");
    /** Subidas de cada movimiento: ataque, defensa, at. especial, def. especial, velocidad. */
    private static final Map<String, int[]> SETUP = Map.ofEntries(
            e("swordsdance", 2, 0, 0, 0, 0), e("dragondance", 1, 0, 0, 0, 1), e("bulkup", 1, 1, 0, 0, 0),
            e("coil", 1, 1, 0, 0, 0), e("curse", 1, 1, 0, 0, -1), e("shellsmash", 2, -1, 2, -1, 2),
            e("shiftgear", 1, 0, 0, 0, 2), e("victorydance", 1, 1, 0, 0, 1), e("nastyplot", 0, 0, 2, 0, 0),
            e("calmmind", 0, 0, 1, 1, 0), e("quiverdance", 0, 0, 1, 1, 1), e("tailglow", 0, 0, 3, 0, 0),
            e("takeheart", 0, 0, 1, 1, 0), e("irondefense", 0, 2, 0, 0, 0), e("acidarmor", 0, 2, 0, 0, 0),
            e("amnesia", 0, 0, 0, 2, 0), e("agility", 0, 0, 0, 0, 2), e("rockpolish", 0, 0, 0, 0, 2),
            e("honeclaws", 1, 0, 0, 0, 0), e("workup", 1, 0, 1, 0, 0), e("growth", 1, 0, 1, 0, 0),
            e("clangoroussoul", 1, 1, 1, 1, 1), e("filletaway", 2, 0, 2, 0, 2), e("tidyup", 1, 0, 0, 0, 1),
            e("noretreat", 1, 1, 1, 1, 1), e("cottonguard", 0, 3, 0, 0, 0), e("bellydrum", 6, 0, 0, 0, 0));

    private static Map.Entry<String, int[]> e(String id, int a, int d, int c, int s, int v) {
        return Map.entry(id, new int[] {a, d, c, s, v});
    }

    private final Calc calc;
    private final BattleState field;

    public Brain(BattleState field) {
        this.field = field;
        this.calc = new Calc(field);
    }

    public Calc calc() { return calc; }

    /** El golpe medio más fuerte que 'foe' puede hacerle a 'target', en PS. */
    public double threat(Mon foe, Mon target) {
        double worst = 0;
        for (Mv mv : foe.moves) {
            if (mv.id().equals("fakeout") && foe.turnsActive > 1) continue;
            worst = Math.max(worst, calc.damage(foe, target, mv));
        }
        return worst;
    }

    private double threat(List<Mon> foes, Mon target) {
        double worst = 0;
        for (Mon foe : foes) worst = Math.max(worst, threat(foe, target));
        return worst;
    }

    private record Hit(Mv mv, Mon foe, double damage) {
        double fraction() { return Math.min(damage / Math.max(1, foe.hp), 1) * (mv.accuracy() <= 0 ? 1 : mv.accuracy() / 100); }
    }

    private Hit bestHit(Mon me, List<Mv> moves, List<Mon> foes) {
        Hit best = null;
        double value = 0;
        for (Mv mv : moves) {
            if (!mv.damaging()) continue;
            for (Mon foe : foes) {
                Hit hit = new Hit(mv, foe, calc.damage(me, foe, mv));
                if (hit.damage() <= 0) continue;
                double v = hit.fraction();
                // Bajarse el ataque a sí mismo cuesta: preferir otro golpe parecido
                if (Set.of("leafstorm", "dracometeor", "overheat", "psychoboost", "makeitrain", "fleurcannon")
                        .contains(mv.id()) && !me.ability.equals("contrary")) v *= 0.9;
                if (v > value) { best = hit; value = v; }
            }
        }
        return best;
    }

    /** Reglas que Showdown no siempre bloquea: no repetir Protect/Wish/Substitute y Fake Out solo al entrar. */
    private boolean allowed(Mon me, Mv mv) {
        String id = mv.id(), last = me.lastMove;
        if (PROTECT.contains(id) && PROTECT.contains(last)) return false;
        if (id.equals("wish") && last.equals("wish")) return false;
        if (id.equals("substitute") && (last.equals("substitute") || me.volatiles.contains("substitute")
                || me.hpFraction() <= 0.25)) return false;
        return !(id.equals("fakeout") || id.equals("firstimpression")) || me.turnsActive <= 1;
    }

    private static int offensiveBoost(Mon me) { return Math.max(me.boosts[Mon.ATK], me.boosts[Mon.SPA]); }

    private boolean blocksStatus(Mon me, Mon foe) {
        return !Calc.moldBreaker(me) && (foe.ability.equals("magicbounce") || foe.ability.equals("goodasgold"))
                || foe.volatiles.contains("substitute");
    }

    private boolean canStatus(Mon me, Mon foe, Mv mv) {
        String id = mv.id(), a = Calc.moldBreaker(me) ? "" : foe.ability;
        if (!foe.status.isEmpty() || blocksStatus(me, foe) || a.equals("comatose") || a.equals("purifyingsalt")) return false;
        if (calc.grounded(foe) && field.terrain.equals("mistyterrain")) return false;
        if (a.equals("leafguard") && field.weather.startsWith("sunny")) return false;
        boolean powder = id.equals("spore") || id.equals("sleeppowder") || id.equals("stunspore");
        if (powder && (foe.types.contains("grass") || a.equals("overcoat") || foe.item.equals("safetygoggles"))) return false;
        if (me.ability.equals("prankster") && foe.types.contains("dark")) return false;
        if (SLEEP.contains(id)) {
            if (Set.of("insomnia", "vitalspirit", "sweetveil").contains(a)) return false;
            if (calc.grounded(foe) && field.terrain.equals("electricterrain")) return false;
            return !foe.volatiles.contains("yawn");
        }
        return switch (id) {
            // Nunca quemar a un atacante especial
            case "willowisp" -> foe.physicalAttacker() && !foe.types.contains("fire")
                    && !Set.of("guts", "flashfire", "waterveil", "waterbubble", "magicguard", "marvelscale").contains(a);
            case "thunderwave", "glare", "stunspore", "nuzzle" -> !calc.faster(me, foe) && !foe.types.contains("electric")
                    && !(mv.type().equals("electric") && Set.of("voltabsorb", "lightningrod", "motordrive").contains(a))
                    && !(id.equals("thunderwave") && foe.types.contains("ground")) && !a.equals("limber");
            case "toxic" -> (me.types.contains("poison") || !foe.types.contains("poison") && !foe.types.contains("steel"))
                    && !Set.of("immunity", "poisonheal", "magicguard", "guts").contains(a);
            default -> false;
        };
    }

    /**
     * Elige la jugada. 'usable' son los movimientos que Showdown permite ahora; 'bench' los relevos vivos.
     * 'switches' cuenta los cambios voluntarios seguidos.
     */
    public Action decide(Mon me, List<Mv> usable, List<Mon> foes, List<Mon> bench, int foesAlive,
                         boolean trapped, int switches) {
        List<Mv> moves = usable.stream().filter(m -> allowed(me, m)).toList();
        if (moves.isEmpty()) moves = usable;
        if (foes.isEmpty()) return new Action(moves.get(0), null, null);

        double incoming = threat(foes, me);
        boolean dies = incoming >= me.hp;
        Hit best = bestHit(me, moves, foes);
        Mon foe = best != null ? best.foe() : foes.get(0);
        // El rival más peligroso es el que interesa dormir, quemar o frenar
        for (Mon f : foes) if (threat(f, me) > threat(foe, me)) foe = f;
        boolean outsped = !calc.faster(me, foe);
        Mon relay = bestRelay(bench, foes);
        boolean canSwitch = !trapped && relay != null && switches < 2;
        boolean safeRelay = canSwitch && threat(foes, relay) + hazardDamage(relay) < relay.hp * 0.7;

        // 1. Rematar, siempre que el golpe llegue a salir
        Action kill = null;
        double killValue = 0;
        for (Mv mv : moves) {
            if (!mv.damaging()) continue;
            for (Mon f : foes) {
                if (calc.damage(me, f, mv) * 0.97 < f.hp) continue;
                boolean first = calc.priority(me, mv) > 0 || calc.faster(me, f);
                if (!first && threat(f, me) >= me.hp) continue;
                double value = (mv.accuracy() <= 0 ? 100 : mv.accuracy()) + (first ? 50 : 0) + calc.priority(me, mv) * 5;
                if (value > killValue) { killValue = value; kill = new Action(mv, f, null); }
            }
        }
        if (kill != null) return kill;

        // 2. Encore: quedarse solo si es un seteo y aguanta los dos turnos
        if (me.volatiles.contains("encore") && canSwitch) {
            boolean goodLock = moves.size() == 1 && SETUP.containsKey(moves.get(0).id()) && me.hp > incoming * 2.1;
            if (!goodLock) return new Action(null, null, relay);
        }
        // 3. Yawn: se duerme al final del turno. Quedarse solo si el golpe de ahora vale mucho
        if (me.volatiles.contains("yawn") && canSwitch && !Set.of("lumberry", "chestoberry").contains(me.item)) {
            boolean bigHit = best != null && best.fraction() >= 0.6 && (!dies || !outsped);
            if (!bigHit && !(offensiveBoost(me) >= 2 && me.hp > incoming * 2.1)) return new Action(null, null, relay);
        }

        // 4. Muerte casi segura: proteger si el stall avanza, si no salir
        boolean diesFirst = dies && outsped;
        if (dies) {
            Mv protect = find(moves, PROTECT);
            boolean stalling = foe.status.equals("tox") || foe.status.equals("brn")
                    || foe.volatiles.contains("leechseed") || me.lastMove.equals("wish");
            if (protect != null && stalling) return new Action(protect, null, null);
            if (safeRelay) return new Action(null, null, relay);
            Mv first = null;
            for (Mv mv : moves) {
                if (mv.damaging() && calc.priority(me, mv) > 0 && calc.damage(me, foe, mv) > 0) first = mv;
            }
            if (diesFirst && first != null) return new Action(first, foe, null);
        }

        Mv fake = find(moves, Set.of("fakeout"));
        if (fake != null && calc.damage(me, foe, fake) > 0 && !foe.ability.equals("innerfocus")
                && !field.terrain.equals("psychicterrain")) {
            return new Action(fake, foe, null);
        }

        // 5. Dormir o quemar (y paralizar o envenenar), solo sin morir en el intento
        if (!diesFirst) {
            Mv status = null;
            int rank = 0;
            for (Mv mv : moves) {
                if (mv.damaging() && (!mv.id().equals("nuzzle") || calc.damage(me, foe, mv) <= 0) || !canStatus(me, foe, mv)) continue;
                int r = SLEEP.contains(mv.id()) ? (mv.id().equals("yawn") ? 3 : 4)
                        : mv.id().equals("willowisp") ? 3 : mv.id().equals("toxic") ? 1 : 2;
                // Envenenar solo merece la pena si no se le puede bajar rápido
                if (mv.id().equals("toxic") && best != null && best.fraction() >= 0.5) continue;
                if (r > rank) { rank = r; status = mv; }
            }
            if (status != null) return new Action(status, foe, null);
        }

        // 6. Frenar el seteo, el clima o el terreno del rival
        if (!diesFirst) {
            int foeUps = 0;
            for (int b : foe.boosts) foeUps += Math.max(0, b);
            for (Mv mv : moves) {
                String id = mv.id();
                if (foeUps >= 1 && RESET.contains(id)) return new Action(mv, foe, null);
                if (id.equals("encore") && !outsped && !blocksStatus(me, foe) && SETUP.containsKey(foe.lastMove)
                        && !foe.volatiles.contains("encore")) return new Action(mv, foe, null);
                if (id.equals("taunt") && !blocksStatus(me, foe) && !foe.volatiles.contains("taunt")
                        && foe.moves.stream().anyMatch(m -> SETUP.containsKey(m.id()) || HAZARDS.contains(m.id()))) {
                    return new Action(mv, foe, null);
                }
                if (!dies && WEATHERS.containsKey(id) && field.weatherSide.equals(foe.side)
                        && !field.weather.equals(WEATHERS.get(id))) return new Action(mv, null, null);
                if (!dies && field.terrainSide.equals(foe.side) && (TERRAINS.contains(id) && !field.terrain.equals(id)
                        || (id.equals("icespinner") || id.equals("steelroller")) && calc.damage(me, foe, mv) > 0)) {
                    return new Action(mv, foe, null);
                }
            }
        }

        // 7. Combos que cambian el tipo del rival (Soak + Parabolic Charge)
        Mv soak = find(moves, Set.of("soak", "magicpowder"));
        if (soak != null && !blocksStatus(me, foe) && me.hp > incoming * 2) {
            List<String> old = foe.types;
            foe.types = List.of(soak.id().equals("soak") ? "water" : "psychic");
            Hit after = bestHit(me, moves, List.of(foe));
            foe.types = old;
            Hit now = bestHit(me, moves, List.of(foe));
            if (!old.equals(List.of(soak.id().equals("soak") ? "water" : "psychic")) && after != null
                    && after.fraction() >= 0.3 && after.fraction() > (now == null ? 0 : now.fraction() * 1.6)) {
                return new Action(soak, foe, null);
            }
        }

        // 8. Setear
        Mv setup = setup(me, moves, foe, incoming, best);
        if (setup != null) return new Action(setup, null, null);

        // 9. Curación y stall
        Mv protect = find(moves, PROTECT), wish = find(moves, Set.of("wish")), heal = find(moves, RECOVERY);
        boolean bleeding = foe.status.equals("tox") || foe.volatiles.contains("leechseed")
                || foe.status.equals("brn") && best != null && best.fraction() < 0.4;
        if (protect != null && me.lastMove.equals("wish")) return new Action(protect, null, null);
        if (!dies && wish != null && (me.hpFraction() < 0.65 || bleeding && me.hpFraction() < 0.9)) {
            return new Action(wish, null, null);
        }
        if (heal != null && me.hpFraction() < 0.55 && incoming < me.maxHp * 0.5) return new Action(heal, null, null);
        Mv seed = find(moves, Set.of("leechseed"));
        if (!dies && seed != null && !foe.types.contains("grass") && !foe.volatiles.contains("leechseed")
                && !blocksStatus(me, foe)) return new Action(seed, foe, null);
        if (protect != null && bleeding) return new Action(protect, null, null);
        Mv sub = find(moves, Set.of("substitute"));
        if (sub != null && incoming < me.maxHp * 0.25 && me.hpFraction() > 0.6) return new Action(sub, null, null);

        // 10. Hazards y pantallas: solo si sobrevive seguro
        if (me.hp > incoming * 1.2) {
            for (Mv mv : moves) {
                String id = mv.id();
                if (HAZARDS.contains(id) && foesAlive > foes.size() && !foe.ability.equals("magicbounce")) {
                    int max = id.equals("spikes") ? 3 : id.equals("toxicspikes") ? 2 : 1;
                    if (field.side(foe.side, id) < max) return new Action(mv, foe, null);
                }
                if (Set.of("reflect", "lightscreen", "tailwind", "auroraveil").contains(id)
                        && field.side(me.side, id) == 0
                        && (!id.equals("auroraveil") || field.weather.startsWith("snow"))) return new Action(mv, null, null);
                if (id.equals("trickroom") && !field.trickRoom && outsped) return new Action(mv, null, null);
            }
        }

        // 11. Cambiar si no hace daño decente o está muy debilitado. Con +2 se queda a pegar
        if (canSwitch && offensiveBoost(me) < 2) {
            boolean weak = best == null || best.fraction() < 0.33;
            boolean dropped = best != null && me.boosts[best.mv().physical() ? Mon.ATK : Mon.SPA] <= -2
                    && best.fraction() < 0.5;
            boolean seeded = me.volatiles.contains("leechseed") && weak;
            boolean outmatched = incoming * 2 >= me.hp && outsped && (best == null || best.fraction() < 0.5);
            if ((weak || dropped || seeded || outmatched) && safeRelay
                    && matchup(relay, foes) > matchup(me, foes) + 0.25) return new Action(null, null, relay);
        }

        // 12. Pegar
        if (best != null) {
            // Pivotar mantiene la ventaja si el golpe normal no aporta mucho más
            for (Mv mv : moves) {
                if (Set.of("uturn", "voltswitch", "flipturn").contains(mv.id()) && relay != null && best.fraction() < 0.4
                        && calc.damage(me, foe, mv) > 0) return new Action(mv, foe, null);
            }
            return new Action(best.mv(), best.foe(), null);
        }
        if (canSwitch) return new Action(null, null, relay);
        // Sin ningún golpe con efecto: un movimiento de apoyo, o cambiar aunque ya van dos seguidos
        for (Mv mv : moves) {
            if (!mv.damaging() && !PROTECT.contains(mv.id()) && !SLEEP.contains(mv.id())
                    && !Set.of("thunderwave", "willowisp", "toxic", "glare", "stunspore").contains(mv.id())) {
                return new Action(mv, foe, null);
            }
        }
        if (!trapped && relay != null && bestHit(relay, relay.moves, foes) != null) return new Action(null, null, relay);
        for (Mv mv : moves) if (PROTECT.contains(mv.id())) return new Action(mv, foe, null);
        return new Action(moves.get(0), foe, null);
    }

    /** Solo se potencia con margen: aguantar al menos dos golpes y que la subida aporte algo. */
    private Mv setup(Mon me, List<Mv> moves, Mon foe, double incoming, Hit best) {
        if (foe.ability.equals("unaware") || me.hp <= incoming * 2.1) return null;
        for (Mv mv : moves) {
            int[] up = SETUP.get(mv.id());
            if (up == null || mv.id().equals("curse") && me.types.contains("ghost")) continue;
            if (mv.id().equals("bellydrum") && me.hpFraction() <= 0.6) continue;
            int stage = 0;
            boolean room = false;
            for (int i = 0; i < 5; i++) {
                if (up[i] > 0) {
                    stage = Math.max(stage, me.boosts[i]);
                    if (me.boosts[i] < 6) room = true;
                }
            }
            if (!room) continue;
            double now = best == null ? 0 : best.fraction();
            // Ya hace 2HKO con ventaja: a pegar
            if (stage >= 1 && now >= 0.5) continue;
            // Con +2 solo sigue si está muy a salvo y aún no basta
            if (stage >= 2 && (stage >= 4 || me.hp <= incoming * 3 || now >= 0.45)) continue;
            return mv;
        }
        return null;
    }

    private static Mv find(List<Mv> moves, Set<String> ids) {
        for (Mv mv : moves) if (ids.contains(mv.id())) return mv;
        return null;
    }

    private double hazardDamage(Mon m) {
        if (m.item.equals("heavydutyboots") || m.ability.equals("magicguard")) return 0;
        double total = 0;
        if (field.side(m.side, "stealthrock") > 0) total += m.maxHp * TypeChart.effect("rock", m.types) / 8;
        int spikes = field.side(m.side, "spikes");
        if (spikes > 0 && calc.grounded(m)) total += m.maxHp / (spikes == 1 ? 8.0 : spikes == 2 ? 6.0 : 4.0);
        return total;
    }

    /** Positivo = ventaja: lo que pega menos lo que recibe, con su vida y velocidad. */
    public double matchup(Mon m, List<Mon> foes) {
        double total = 0;
        for (Mon foe : foes) {
            Hit hit = bestHit(m, m.moves, List.of(foe));
            double give = hit == null ? 0 : hit.fraction();
            double take = Math.min(threat(foe, m) / Math.max(1, m.hp), 1.2);
            total += give * 1.2 - take * 1.3 + (calc.faster(m, foe) ? 0.2 : 0);
        }
        return (foes.isEmpty() ? 0 : total / foes.size()) + m.hpFraction() * 0.4 - hazardDamage(m) / m.maxHp;
    }

    public Mon bestRelay(List<Mon> bench, List<Mon> foes) {
        Mon best = null;
        double score = -1e9;
        for (Mon m : bench) {
            double s = matchup(m, foes);
            // Entrar y morir pesa mucho
            if (threat(foes, m) + hazardDamage(m) >= m.hp) s -= 2;
            if (m.ability.equals("regenerator")) s += 0.1;
            if (s > score) { score = s; best = m; }
        }
        return best;
    }
}
