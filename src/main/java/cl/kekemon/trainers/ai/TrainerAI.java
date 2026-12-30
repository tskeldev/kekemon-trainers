package cl.kekemon.trainers.ai;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.ai.BattleAI;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.pokemon.stats.Stat;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.battles.ActiveBattlePokemon;
import com.cobblemon.mod.common.battles.BattleSide;
import com.cobblemon.mod.common.battles.InBattleMove;
import com.cobblemon.mod.common.battles.MoveTarget;
import com.cobblemon.mod.common.battles.ai.RandomBattleAI;
import com.cobblemon.mod.common.battles.MoveActionResponse;
import com.cobblemon.mod.common.battles.PassActionResponse;
import com.cobblemon.mod.common.battles.ShowdownActionResponse;
import com.cobblemon.mod.common.battles.ShowdownMoveset;
import com.cobblemon.mod.common.battles.SwitchActionResponse;
import com.cobblemon.mod.common.battles.Targetable;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.net.messages.client.battle.BattleHealthChangePacket;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * IA por puntuación: estima daño, decide cuándo potenciarse y cuándo cambiar.
 * Una instancia por combate.
 */
public final class TrainerAI implements BattleAI {
    private static final Logger LOG = LoggerFactory.getLogger("kekemon_trainers");
    /** Movimientos de potenciación -> estadística principal que suben. */
    private static final Map<String, Stats> SETUP = Map.ofEntries(
            Map.entry("swordsdance", Stats.ATTACK), Map.entry("dragondance", Stats.ATTACK),
            Map.entry("bulkup", Stats.ATTACK), Map.entry("coil", Stats.ATTACK),
            Map.entry("shellsmash", Stats.SPEED), Map.entry("shiftgear", Stats.SPEED),
            Map.entry("victorydance", Stats.ATTACK), Map.entry("nastyplot", Stats.SPECIAL_ATTACK),
            Map.entry("calmmind", Stats.SPECIAL_ATTACK), Map.entry("quiverdance", Stats.SPECIAL_ATTACK),
            Map.entry("tailglow", Stats.SPECIAL_ATTACK), Map.entry("irondefense", Stats.DEFENCE),
            Map.entry("agility", Stats.SPEED), Map.entry("rockpolish", Stats.SPEED),
            Map.entry("curse", Stats.ATTACK));
    private static final Set<String> RECOVERY = Set.of("recover", "roost", "softboiled", "slackoff",
            "moonlight", "morningsun", "synthesis", "milkdrink", "shoreup", "strengthsap");
    private static final Set<String> STATUS = Set.of("thunderwave", "willowisp", "toxic", "spore",
            "sleeppowder", "yawn", "glare", "nuzzle", "hypnosis");
    private static final Set<String> ONCE = Set.of("stealthrock", "spikes", "toxicspikes", "stickyweb",
            "tailwind", "trickroom", "reflect", "lightscreen", "auroraveil", "leechseed", "substitute");
    private static final Set<String> PROTECT = Set.of("protect", "detect", "spikyshield", "kingsshield",
            "banefulbunker", "silktrap", "burningbulwark");

    private final Set<String> used = new HashSet<>();
    private final Map<UUID, String> lastMove = new HashMap<>();
    private final Set<UUID> justSwitched = new HashSet<>();

    private int megaTurn = -1;

    @Override
    public ShowdownActionResponse choose(ActiveBattlePokemon active, PokemonBattle battle, BattleSide side,
                                         ShowdownMoveset moveset, boolean forceSwitch) {
        try {
            return decide(active, battle, side, moveset, forceSwitch);
        } catch (RuntimeException e) {
            // Un fallo de la IA nunca debe congelar el combate
            LOG.error("KEKEMON IA fallo; se usa una elección de respaldo", e);
            return moveset == null && !forceSwitch ? PassActionResponse.INSTANCE
                    : new RandomBattleAI().choose(active, battle, side, moveset, forceSwitch);
        }
    }

    private ShowdownActionResponse decide(ActiveBattlePokemon active, PokemonBattle battle, BattleSide side,
                                          ShowdownMoveset moveset, boolean forceSwitch) {
        List<BattlePokemon> foes = new ArrayList<>();
        for (ActiveBattlePokemon foe : side.getOppositeSide().getActivePokemon()) {
            if (foe.getBattlePokemon() != null && foe.getBattlePokemon().getHealth() > 0) foes.add(foe.getBattlePokemon());
        }
        BattlePokemon me = active.getBattlePokemon();
        if (forceSwitch) return switchTo(best(active, foes));
        // En dobles, un puesto sin nada que hacer llega sin movimientos
        if (moveset == null || me == null || me.getHealth() <= 0) return PassActionResponse.INSTANCE;
        List<BattlePokemon> allies = new ArrayList<>();
        for (ActiveBattlePokemon other : side.getActivePokemon()) {
            BattlePokemon p = other.getBattlePokemon();
            if (other != active && p != null && p.getHealth() > 0) allies.add(p);
        }

        ShowdownActionResponse chosen = null;
        double bestScore = -1000;
        boolean canKill = false;
        for (InBattleMove move : moveset.getMoves()) {
            if (!move.canBeUsed() && !move.mustBeUsed()) continue;
            MoveTemplate t = Moves.getByName(move.getId());
            List<Targetable> targets = move.getTargets(active);
            List<Targetable> options = targets == null || targets.isEmpty()
                    ? java.util.Collections.singletonList(null) : targets;
            for (Targetable target : options) {
                double score = score(me, move.getId(), t, target, foes, battle);
                // Terremoto, Surf y similares también golpean al compañero
                if (t != null && t.getPower() > 0 && t.getTarget() == MoveTarget.allAdjacent) {
                    for (BattlePokemon ally : allies) {
                        double hurt = damage(me, t, ally);
                        score -= Math.min(hurt, 1) * 90 + (hurt >= 1 ? 60 : 0);
                    }
                }
                if (t != null && t.getPower() > 0 && score >= 100) canKill = true;
                score *= 0.93 + ThreadLocalRandom.current().nextDouble() * 0.14;
                ShowdownActionResponse response = new MoveActionResponse(move.getId(),
                        target == null ? null : target.getPNX(), null);
                if (score > bestScore && response.isValid(active, moveset, false)) {
                    bestScore = score;
                    chosen = response;
                }
            }
        }

        // ¿Conviene cambiar? Solo si está mal parado, no puede rematar y hay alguien claramente mejor
        if (!moveset.getTrapped() && !canKill && !justSwitched.remove(me.getUuid()) && !foes.isEmpty()) {
            double current = matchup(me, foes);
            int boosts = me.getStatChanges().values().stream().mapToInt(Integer::intValue).sum();
            BattlePokemon other = best(active, foes);
            if (other != null && boosts <= 0 && matchup(other, foes) > current + (boosts < -1 ? 0.4 : 1.2)) {
                justSwitched.add(other.getUuid());
                return switchTo(other);
            }
        }
        if (chosen == null) return PassActionResponse.INSTANCE;
        String id = ((MoveActionResponse) chosen).getMoveName();
        lastMove.put(me.getUuid(), id);
        if (ONCE.contains(id)) used.add(id);
        // Megaevoluciona en cuanto puede (una sola petición por turno en dobles)
        if (moveset.getCanMegaEvo() && megaTurn != battle.getTurn()) {
            MoveActionResponse plain = (MoveActionResponse) chosen;
            var mega = new MoveActionResponse(plain.getMoveName(), plain.getTargetPnx(),
                    ShowdownMoveset.Gimmick.MEGA_EVOLUTION.getId());
            if (mega.isValid(active, moveset, false)) {
                megaTurn = battle.getTurn();
                return mega;
            }
        }
        return chosen;
    }

    private ShowdownActionResponse switchTo(BattlePokemon next) {
        if (next == null) return PassActionResponse.INSTANCE;
        next.setWillBeSwitchedIn(true);
        return new SwitchActionResponse(next.getUuid());
    }

    private BattlePokemon best(ActiveBattlePokemon active, List<BattlePokemon> foes) {
        BattlePokemon best = null;
        double bestScore = -1000;
        for (BattlePokemon p : active.getActor().getPokemonList()) {
            if (p.getHealth() <= 0 || !p.canBeSentOut() || p.getWillBeSwitchedIn()) continue;
            double score = matchup(p, foes);
            if (score > bestScore) {
                best = p;
                bestScore = score;
            }
        }
        return best;
    }

    /** Positivo = ventaja. Combina lo que puede pegar, lo que puede recibir y su vida. */
    private double matchup(BattlePokemon p, List<BattlePokemon> foes) {
        double total = 0;
        for (BattlePokemon foe : foes) {
            double attack = 0;
            for (var move : p.getMoveSet().getMoves()) {
                MoveTemplate t = Moves.getByName(move.getName());
                if (t != null && t.getPower() > 0) attack = Math.max(attack, damage(p, t, foe));
            }
            total += Math.min(attack, 1.0) * 1.5 - threat(foe, p);
        }
        return (foes.isEmpty() ? 0 : total / foes.size()) + (double) p.getHealth() / p.getMaxHealth();
    }

    /** Peligro según los tipos propios del rival (no mira sus movimientos ocultos). */
    private double threat(BattlePokemon foe, BattlePokemon me) {
        double worst = 0;
        for (String type : types(foe)) worst = Math.max(worst, TypeChart.effect(type, types(me)));
        boolean physical = stat(foe, Stats.ATTACK) >= stat(foe, Stats.SPECIAL_ATTACK);
        double ratio = physical
                ? stat(foe, Stats.ATTACK) / stat(me, Stats.DEFENCE)
                : stat(foe, Stats.SPECIAL_ATTACK) / stat(me, Stats.SPECIAL_DEFENCE);
        return worst * Math.min(ratio, 2.0);
    }

    private static List<String> types(BattlePokemon p) {
        List<String> list = new ArrayList<>();
        p.getEffectedPokemon().getForm().getTypes().forEach(t -> list.add(t.getName().toLowerCase(java.util.Locale.ROOT)));
        return list;
    }

    private static double stat(BattlePokemon p, Stat stat) {
        int stage = 0;
        for (var e : p.getStatChanges().entrySet()) {
            if (e.getKey() == stat) stage = e.getValue();
        }
        double factor = stage >= 0 ? (2.0 + stage) / 2 : 2.0 / (2 - stage);
        return Math.max(1, p.getEffectedPokemon().getStat(stat) * factor);
    }

    /** Daño estimado como fracción de la vida que le queda al objetivo. */
    private double damage(BattlePokemon me, MoveTemplate move, BattlePokemon target) {
        String type = move.getElementalType().getName().toLowerCase(java.util.Locale.ROOT);
        double effect = TypeChart.effect(type, types(target));
        String ability = target.getEffectedPokemon().getAbility().getName();
        if (immune(ability, type)) effect = 0;
        boolean physical = move.getDamageCategory().getName().equalsIgnoreCase("physical");
        double a = stat(me, physical ? Stats.ATTACK : Stats.SPECIAL_ATTACK);
        double d = stat(target, physical ? Stats.DEFENCE : Stats.SPECIAL_DEFENCE);
        double level = me.getEffectedPokemon().getLevel();
        double raw = ((2 * level / 5 + 2) * move.getPower() * a / d / 50 + 2)
                * (types(me).contains(type) ? 1.5 : 1) * effect * 0.92;
        double accuracy = move.getAccuracy() <= 0 ? 1 : move.getAccuracy() / 100.0;
        return raw / Math.max(1, target.getHealth()) * accuracy;
    }

    private static boolean immune(String ability, String type) {
        return switch (type) {
            case "ground" -> ability.equals("levitate") || ability.equals("eartheater");
            case "fire" -> ability.equals("flashfire") || ability.equals("wellbakedbody");
            case "water" -> ability.equals("waterabsorb") || ability.equals("stormdrain") || ability.equals("dryskin");
            case "electric" -> ability.equals("voltabsorb") || ability.equals("lightningrod") || ability.equals("motordrive");
            case "grass" -> ability.equals("sapsipper");
            default -> false;
        };
    }

    private double score(BattlePokemon me, String id, MoveTemplate move, Targetable target,
                         List<BattlePokemon> foes, PokemonBattle battle) {
        if (move == null) return 10;
        BattlePokemon hit = target instanceof ActiveBattlePokemon a ? a.getBattlePokemon() : null;
        boolean ally = hit != null && hit.getActor() == me.getActor();
        double hp = (double) me.getHealth() / me.getMaxHealth();
        double danger = 0;
        for (BattlePokemon foe : foes) danger = Math.max(danger, threat(foe, me));
        String previous = lastMove.get(me.getUuid());

        if (move.getPower() > 0) {
            if (ally) return 0;
            if (id.equals("fakeout") && previous != null) return 0;
            double best = 0;
            double sum = 0;
            for (BattlePokemon foe : hit != null ? List.of(hit) : foes) {
                double d = damage(me, move, foe);
                best = Math.max(best, d);
                sum += Math.min(d, 1);
            }
            double value = (hit != null ? Math.min(best, 1) : sum * 0.75) * 90;
            if (best >= 1) value += 30 + move.getPriority() * 15;
            if (id.equals("fakeout")) value += 45;
            return value;
        }

        if (SETUP.containsKey(id)) {
            Stats boosted = SETUP.get(id);
            int stage = 0;
            for (var e : me.getStatChanges().entrySet()) {
                if (e.getKey() == boosted) stage = e.getValue();
            }
            if (stage >= 2 || hp < 0.55 || danger > 2.2) return 3;
            return (danger <= 1.0 ? 85 : 55) * hp;
        }
        if (RECOVERY.contains(id)) return hp < 0.35 ? 90 : hp < 0.6 ? 60 : 2;
        if (STATUS.contains(id)) {
            if (hit == null || ally || hit.getEffectedPokemon().getStatus() != null) return 3;
            if (id.equals("thunderwave") && types(hit).contains("ground")) return 0;
            if (id.equals("willowisp") && types(hit).contains("fire")) return 0;
            if (id.equals("toxic") && (types(hit).contains("steel") || types(hit).contains("poison"))) return 0;
            if ((id.equals("spore") || id.equals("sleeppowder")) && types(hit).contains("grass")) return 0;
            return 60;
        }
        if (PROTECT.contains(id)) return id.equals(previous) ? 1 : (battle.getFormat().getBattleType().getSlotsPerActor() > 1 ? 45 : 20);
        if (ONCE.contains(id)) return used.contains(id) ? 2 : 65;
        if ((id.equals("followme") || id.equals("ragepowder")) && battle.getFormat().getBattleType().getSlotsPerActor() > 1) {
            return id.equals(previous) ? 5 : 40;
        }
        return id.equals(previous) ? 8 : 25;
    }

    @Override
    public void onHealthChange(BattleHealthChangePacket packet) {}
}
