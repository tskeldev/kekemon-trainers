package cl.kekemon.trainers.ai;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.ai.BattleAI;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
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
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.net.messages.client.battle.BattleHealthChangePacket;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Une a Cobblemon con {@link Brain}. Una instancia por combate. */
public final class TrainerAI implements BattleAI {
    private static final Logger LOG = LoggerFactory.getLogger("kekemon_trainers");
    private static final Stats[] STATS = {Stats.ATTACK, Stats.DEFENCE, Stats.SPECIAL_ATTACK,
            Stats.SPECIAL_DEFENCE, Stats.SPEED};

    private final BattleState state = new BattleState();
    private final Brain brain = new Brain(state);
    /** Cambios voluntarios seguidos por puesto. */
    private final Map<String, Integer> switches = new HashMap<>();
    /** Compañeros que deben protegerse porque el otro va a usar un ataque en área. */
    private final Set<UUID> mustProtect = new HashSet<>();
    private final Map<UUID, ShowdownActionResponse> turnChoices = new HashMap<>();
    private int plannedTurn = -1;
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
        state.update(battle.getShowdownMessages());
        String slot = active.getPNX();
        String mySide = slot.substring(0, 2);

        List<Mon> foes = new ArrayList<>();
        Map<Mon, ActiveBattlePokemon> foeSlots = new HashMap<>();
        int foesAlive = 0;
        for (ActiveBattlePokemon other : side.getOppositeSide().getActivePokemon()) {
            BattlePokemon p = other.getBattlePokemon();
            if (p == null || p.getHealth() <= 0) continue;
            Mon mon = read(p, other.getPNX().substring(0, 2));
            foes.add(mon);
            foeSlots.put(mon, other);
        }
        for (var actor : side.getOppositeSide().getActors()) {
            for (BattlePokemon p : actor.getPokemonList()) if (p.getHealth() > 0) foesAlive++;
        }
        List<Mon> bench = new ArrayList<>();
        Map<Mon, BattlePokemon> benchSlots = new HashMap<>();
        for (BattlePokemon p : active.getActor().getPokemonList()) {
            if (p.getHealth() <= 0 || !p.canBeSentOut() || p.getWillBeSwitchedIn()) continue;
            Mon mon = read(p, mySide);
            bench.add(mon);
            benchSlots.put(mon, p);
        }

        if (forceSwitch) {
            switches.put(slot, 0);
            return switchTo(benchSlots.get(brain.bestRelay(bench, foes)));
        }
        BattlePokemon me = active.getBattlePokemon();
        // En dobles, un puesto sin nada que hacer llega sin movimientos
        if (moveset == null || me == null || me.getHealth() <= 0) return PassActionResponse.INSTANCE;
        if (plannedTurn != battle.getTurn()) {
            plannedTurn = battle.getTurn();
            mustProtect.clear();
            turnChoices.clear();
        }

        Mon self = read(me, mySide);
        // El motor de raids le sube 20% la velocidad al boss
        if (active.getActor() instanceof cl.kekemon.trainers.battle.RaidActor) self.stats[Mon.SPE] = self.stats[Mon.SPE] * 6 / 5;
        List<BattlePokemon> allies = new ArrayList<>();
        for (ActiveBattlePokemon other : side.getActivePokemon()) {
            BattlePokemon p = other.getBattlePokemon();
            if (other != active && p != null && p.getHealth() > 0) allies.add(p);
        }

        List<Mon.Mv> usable = new ArrayList<>();
        Map<String, InBattleMove> byId = new HashMap<>();
        for (InBattleMove move : moveset.getMoves()) {
            if (!move.canBeUsed() && !move.mustBeUsed()) continue;
            Mon.Mv mv = move(move.getId());
            usable.add(mv);
            byId.put(mv.id(), move);
        }
        if (usable.isEmpty()) return PassActionResponse.INSTANCE;

        // El compañero contó con este Protect: tiene prioridad sobre todo lo demás
        if (mustProtect.remove(me.getUuid())) {
            for (Mon.Mv mv : usable) {
                if (!Brain.PROTECT.contains(mv.id())) continue;
                var protect = new MoveActionResponse(byId.get(mv.id()).getId(), null, null);
                if (protect.isValid(active, moveset, false)) return remember(me, protect);
            }
        }

        // Ataques en área que dañarían al compañero: solo si está a salvo o se protege
        Set<UUID> needsProtect = new HashSet<>();
        String spreadMove = null;
        for (Mon.Mv mv : List.copyOf(usable)) {
            MoveTemplate t = Moves.getByName(mv.id());
            if (t == null || !mv.damaging() || t.getTarget() != MoveTarget.allAdjacent || allies.isEmpty()) continue;
            for (BattlePokemon ally : allies) {
                Mon other = read(ally, mySide);
                ShowdownActionResponse choice = turnChoices.get(ally.getUuid());
                if (brain.calc().damage(self, other, mv) <= other.maxHp * 0.15 || other.ability.equals("telepathy")) continue;
                if (choice instanceof MoveActionResponse m && Brain.PROTECT.contains(m.getMoveName())) continue;
                if (choice == null && !Brain.PROTECT.contains(other.lastMove)
                        && other.moves.stream().anyMatch(x -> Brain.PROTECT.contains(x.id()))) {
                    needsProtect.add(ally.getUuid());
                    spreadMove = mv.id();
                } else if (usable.size() > 1) {
                    usable.remove(mv);
                }
            }
        }

        Brain.Action action = brain.decide(self, usable, foes, bench, foesAlive,
                moveset.getTrapped(), switches.getOrDefault(slot, 0));
        if (action.switchTo() != null) {
            var change = switchTo(benchSlots.get(action.switchTo()));
            if (change.isValid(active, moveset, false)) {
                switches.merge(slot, 1, Integer::sum);
                turnChoices.put(me.getUuid(), change);
                return change;
            }
            benchSlots.get(action.switchTo()).setWillBeSwitchedIn(false);
            action = brain.decide(self, usable, foes, bench, foesAlive, true, 2);
        }
        switches.put(slot, 0);

        InBattleMove chosen = byId.get(action.move().id());
        List<Targetable> targets = chosen.getTargets(active);
        List<String> options = new ArrayList<>();
        ActiveBattlePokemon wanted = action.target() == null ? null : foeSlots.get(action.target());
        if (targets == null || targets.isEmpty()) {
            options.add(null);
        } else {
            if (wanted != null) options.add(wanted.getPNX());
            for (ActiveBattlePokemon foe : foeSlots.values()) options.add(foe.getPNX());
            for (Targetable target : targets) options.add(target.getPNX());
            options.add(null);
        }
        for (String target : options) {
            var response = new MoveActionResponse(chosen.getId(), target, null);
            if (!response.isValid(active, moveset, false)) continue;
            if (action.move().id().equals(spreadMove)) mustProtect.addAll(needsProtect);
            // Megaevoluciona en cuanto puede (una sola petición por turno en dobles)
            if (moveset.getCanMegaEvo() && megaTurn != battle.getTurn()) {
                var mega = new MoveActionResponse(chosen.getId(), target,
                        ShowdownMoveset.Gimmick.MEGA_EVOLUTION.getId());
                if (mega.isValid(active, moveset, false)) {
                    megaTurn = battle.getTurn();
                    return remember(me, mega);
                }
            }
            return remember(me, response);
        }
        return new RandomBattleAI().choose(active, battle, side, moveset, false);
    }

    private ShowdownActionResponse remember(BattlePokemon me, ShowdownActionResponse response) {
        turnChoices.put(me.getUuid(), response);
        return response;
    }

    private ShowdownActionResponse switchTo(BattlePokemon next) {
        if (next == null) return PassActionResponse.INSTANCE;
        next.setWillBeSwitchedIn(true);
        return new SwitchActionResponse(next.getUuid());
    }

    private static Mon.Mv move(String id) {
        MoveTemplate t = Moves.getByName(id);
        if (t == null) return new Mon.Mv(id, "normal", "status", 0, 100, 0);
        return new Mon.Mv(id, t.getElementalType().getName().toLowerCase(Locale.ROOT),
                t.getDamageCategory().getName().toLowerCase(Locale.ROOT), t.getPower(), t.getAccuracy(), t.getPriority());
    }

    private Mon read(BattlePokemon p, String side) {
        Pokemon pokemon = p.getEffectedPokemon();
        BattleState.Tracked seen = state.get(p.getUuid().toString());
        Mon mon = new Mon();
        mon.id = p.getUuid().toString();
        mon.side = side;
        mon.level = pokemon.getLevel();
        mon.hp = p.getHealth();
        mon.maxHp = p.getMaxHealth();
        for (int i = 0; i < STATS.length; i++) mon.stats[i] = pokemon.getStat(STATS[i]);
        mon.ability = BattleState.norm(pokemon.getAbility().getName());
        String item = seen.item != null ? seen.item : p.getHeldItemManager().showdownId(p);
        mon.item = item == null ? "" : BattleState.norm(item);
        pokemon.getForm().getTypes().forEach(t -> mon.types.add(t.getName().toLowerCase(Locale.ROOT)));
        if (seen.types != null) mon.types = new ArrayList<>(seen.types);
        if (seen.tera != null) mon.types = new ArrayList<>(List.of(seen.tera));
        mon.status = seen.status != null ? seen.status : "";
        System.arraycopy(seen.boosts, 0, mon.boosts, 0, mon.boosts.length);
        mon.volatiles.addAll(seen.volatiles);
        mon.lastMove = seen.lastMove;
        mon.turnsActive = seen.turnsActive;
        for (var m : p.getMoveSet().getMoves()) {
            if (m.getCurrentPp() > 0) mon.moves.add(move(m.getName()));
        }
        return mon;
    }

    @Override
    public void onHealthChange(BattleHealthChangePacket packet) {}
}
