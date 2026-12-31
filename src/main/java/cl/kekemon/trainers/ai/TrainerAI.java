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
    /** Lo que ya eligió cada Pokémon propio este turno (para coordinar en dobles). */
    private final Map<UUID, ShowdownActionResponse> turnChoices = new HashMap<>();
    /** Compañeros que deben protegerse porque el otro va a usar un ataque en área. */
    private final Set<UUID> mustProtect = new HashSet<>();
    private int plannedTurn = -1;
    /** Un rival con menos vida que esto no justifica herir al compañero. */
    private static final double WORTH_KILLING = 0.2;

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

        if (plannedTurn != battle.getTurn()) {
            plannedTurn = battle.getTurn();
            turnChoices.clear();
            mustProtect.clear();
        }
        // El compañero contó con este Protect: tiene prioridad sobre todo lo demás
        if (mustProtect.remove(me.getUuid())) {
            for (InBattleMove move : moveset.getMoves()) {
                if (!move.canBeUsed() || !PROTECT.contains(move.getId())) continue;
                var protect = new MoveActionResponse(move.getId(), null, null);
                if (protect.isValid(active, moveset, false)) {
                    lastMove.put(me.getUuid(), move.getId());
                    turnChoices.put(me.getUuid(), protect);
                    return protect;
                }
            }
        }

        Set<UUID> protectPlan = new HashSet<>();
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
                Set<UUID> needsProtect = new HashSet<>();
                // Terremoto y similares también golpean al compañero: se evalúan aparte
                double score = t != null && t.getPower() > 0 && t.getTarget() == MoveTarget.allAdjacent && !allies.isEmpty()
                        ? spreadScore(me, t, foes, allies, side, needsProtect)
                        : score(me, move.getId(), t, target, foes, battle);
                score *= 0.93 + ThreadLocalRandom.current().nextDouble() * 0.14;
                ShowdownActionResponse response = new MoveActionResponse(move.getId(),
                        target == null ? null : target.getPNX(), null);
                if (score > bestScore && response.isValid(active, moveset, false)) {
                    bestScore = score;
                    chosen = response;
                    protectPlan = needsProtect;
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
                var change = switchTo(other);
                turnChoices.put(me.getUuid(), change);
                return change;
            }
        }
        if (chosen == null) return PassActionResponse.INSTANCE;
        String id = ((MoveActionResponse) chosen).getMoveName();
        lastMove.put(me.getUuid(), id);
        if (ONCE.contains(id)) used.add(id);
        mustProtect.addAll(protectPlan);
        turnChoices.put(me.getUuid(), chosen);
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

    /**
     * Ataque que golpea a rivales y compañero. Solo se permite si gana el combate, si el compañero
     * está a salvo (inmune, resiste o se protege) o si derrota a un rival que valga la pena.
     */
    private double spreadScore(BattlePokemon me, MoveTemplate move, List<BattlePokemon> foes,
                               List<BattlePokemon> allies, BattleSide side, Set<UUID> needsProtect) {
        String type = move.getElementalType().getName().toLowerCase(java.util.Locale.ROOT);
        double spread = foes.size() + allies.size() > 1 ? 0.75 : 1;
        double value = 0;
        int kills = 0;
        boolean worthKill = false;
        for (BattlePokemon foe : foes) {
            double d = damage(me, move, foe) * spread;
            value += Math.min(d, 1) * 90;
            if (d >= 1) {
                kills++;
                value += 30;
                if ((double) foe.getHealth() / foe.getMaxHealth() >= WORTH_KILLING) worthKill = true;
            }
        }
        long rivalsLeft = 0;
        for (var actor : side.getOppositeSide().getActors()) {
            rivalsLeft += actor.getPokemonList().stream().filter(p -> p.getHealth() > 0).count();
        }
        if (kills > 0 && kills == rivalsLeft) return 1000;

        boolean safe = true;
        for (BattlePokemon ally : allies) {
            ShowdownActionResponse choice = turnChoices.get(ally.getUuid());
            // Si el compañero sale, el golpe lo recibe quien entra
            BattlePokemon target = ally;
            if (choice instanceof SwitchActionResponse change) {
                for (BattlePokemon p : me.getActor().getPokemonList()) {
                    if (p.getUuid().equals(change.getNewPokemonId())) target = p;
                }
            }
            if (choice instanceof MoveActionResponse m && PROTECT.contains(m.getMoveName())) continue;
            double effect = TypeChart.effect(type, types(target));
            double hurt = damage(me, move, target) * spread;
            String ability = target.getEffectedPokemon().getAbility().getName();
            if (effect == 0 || immune(ability, type) || ability.equals("telepathy")) continue;
            if (choice == null && canProtect(target)) {
                needsProtect.add(target.getUuid());
                continue;
            }
            value -= Math.min(hurt, 1) * 90;
            if (hurt >= 1) value -= 40;
            if (effect >= 1 || hurt >= 1) safe = false;
        }
        return safe || worthKill ? value : -500;
    }

    private boolean canProtect(BattlePokemon p) {
        // Dos Protect seguidos suelen fallar
        String previous = lastMove.get(p.getUuid());
        if (previous != null && PROTECT.contains(previous)) return false;
        for (var move : p.getMoveSet().getMoves()) {
            if (PROTECT.contains(move.getName()) && move.getCurrentPp() > 0) return true;
        }
        return false;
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
