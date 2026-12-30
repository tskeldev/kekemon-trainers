package cl.kekemon.trainers;

import cl.kekemon.trainers.ai.TrainerAI;
import cl.kekemon.trainers.battle.TeamBuilder;
import cl.kekemon.trainers.battle.TrainerActor;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.BattleFormat;
import com.cobblemon.mod.common.api.battles.model.ai.BattleAI;
import com.cobblemon.mod.common.battles.ActiveBattlePokemon;
import com.cobblemon.mod.common.battles.BattleSide;
import com.cobblemon.mod.common.battles.MoveActionResponse;
import com.cobblemon.mod.common.battles.ShowdownActionResponse;
import com.cobblemon.mod.common.battles.ShowdownMoveset;
import com.cobblemon.mod.common.battles.ai.StrongBattleAI;
import com.cobblemon.mod.common.net.messages.client.battle.BattleHealthChangePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Prueba automática en GitHub: solo corre si existe la variable KEKEMON_SELFTEST. */
final class SelfTest {
    private static int ticks;

    private static PokemonBattle battle;
    private static TrainerActor first;
    private static TrainerActor second;
    private static int stage, started;

    private static final String TEAM_A = """
            Incineroar @ Sitrus Berry
            Ability: Intimidate
            - Fake Out
            - Flare Blitz
            - Knock Off
            - Parting Shot

            Garchomp @ Life Orb
            Ability: Rough Skin
            - Swords Dance
            - Earthquake
            - Dragon Claw
            - Protect

            Rotom-Wash @ Leftovers
            Ability: Levitate
            - Hydro Pump
            - Thunderbolt
            - Volt Switch
            - Will-O-Wisp
            """;
    private static final String TEAM_B = """
            Raichu-Alola @ Focus Sash
            - Thunderbolt
            - Psychic
            - Nasty Plot
            - Protect

            Ninetales-Alola @ Leftovers
            - Blizzard
            - Moonblast
            - Aurora Veil
            - Protect

            Oricorio-Pom-Pom @ Lum Berry
            - Revelation Dance
            - Hurricane
            - Roost
            - Quiver Dance
            """;

    private static List<BattlePokemon> team(String paste) {
        return TeamBuilder.build(paste).pokemon().stream().map(BattlePokemon.Companion::safeCopyOf).toList();
    }

    private record Pending(int at, Runnable run) {}

    private static final List<Pending> pending = new ArrayList<>();

    private static BattleAI logged(BattleAI ai) {
        return new BattleAI() {
            private int calls;

            @Override
            public ShowdownActionResponse choose(ActiveBattlePokemon active, PokemonBattle b, BattleSide side,
                                                 ShowdownMoveset moves, boolean forceSwitch) {
                var response = ai.choose(active, b, side, moves, forceSwitch);
                if (calls++ < 6) {
                    System.out.println("SELFTEST ELIGE turno=" + b.getTurn() + " "
                            + (response instanceof MoveActionResponse m ? m.getMoveName() + " " + m.getTargetPnx()
                            : response.getClass().getSimpleName()));
                }
                return response;
            }

            @Override
            public void onHealthChange(BattleHealthChangePacket packet) {}
        };
    }

    private static TrainerActor actor(ServerLevel level, int x, int z, String paste) {
        var npc = KekemonTrainers.TRAINER.create(level);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        npc.moveTo(x, y, z, 0, 0);
        level.addFreshEntity(npc);
        BattleAI ai = stage == 0 ? new StrongBattleAI(5) : new TrainerAI();
        if (!paste.equals(TEAM_A)) return new TrainerActor(npc, team(paste), logged(ai));
        // Este lado elige un segundo después, como haría un jugador
        return new TrainerActor(npc, team(paste), logged(ai)) {
            @Override
            public void onChoiceRequested() {
                Runnable base = super::onChoiceRequested;
                Runnable choose = () -> {
                    System.out.println("SELFTEST LOG jugador-simulado pedido=" + (getRequest() != null) + " debeElegir=" + getMustChoose() + " turno=" + getBattle().getTurn());
                    base.run();
                };
                pending.add(new Pending(ticks + 20, choose));
            }
        };
    }

    /** Dos IA combaten entre sí: primero individual y luego dobles. */
    private static void battleStep(MinecraftServer server) {
        if (battle == null) {
            var level = server.overworld();
            var spawn = level.getSharedSpawnPos();
            level.setChunkForced(spawn.getX() >> 4, spawn.getZ() >> 4, true);
            first = actor(level, spawn.getX() - 4, spawn.getZ(), TEAM_A);
            second = actor(level, spawn.getX() + 4, spawn.getZ(), TEAM_B);
            var format = stage < 2 ? BattleFormat.Companion.getGEN_9_SINGLES() : BattleFormat.Companion.getGEN_9_DOUBLES();
            var result = BattleRegistry.startBattle(format, new BattleSide(first), new BattleSide(second), false);
            result.ifSuccessful(b -> {
                battle = b;
                started = ticks;
                return kotlin.Unit.INSTANCE;
            });
            if (battle == null) {
                System.out.println("SELFTEST COMBATE " + stage + " no inició: " + result);
                finish(server);
            }
            return;
        }
        for (Pending p : List.copyOf(pending)) {
            if (p.at() <= ticks) {
                pending.remove(p);
                p.run().run();
            }
        }
        boolean over = battle.getEnded();
        if ((ticks - started) % 600 == 599) {
            System.out.println("SELFTEST ESTADO turno=" + battle.getTurn() + " entidadesA="
                    + first.getPokemonList().stream().filter(p -> p.getEntity() != null).count() + " entidadesB="
                    + second.getPokemonList().stream().filter(p -> p.getEntity() != null).count()
                    + " pendientes=" + battle.getDispatches().size() + " elegirA=" + first.getMustChoose()
                    + " pedidoA=" + (first.getRequest() != null) + " respuestasA=" + first.getResponses()
                    + " activosA=" + first.getActivePokemon().size() + " enviando=" + first.getStillSendingOutCount());
        }
        if (!over && ticks - started < 2000) return;
        System.out.println("SELFTEST COMBATE " + new String[]{"control-cobblemon", "individual", "dobles"}[stage] + " terminado=" + over
                + " turnos=" + battle.getTurn() + " ganadores=" + battle.getWinners().stream().map(a -> a.getName().getString()).toList()
                + " vivosA=" + first.getPokemonList().stream().filter(p -> p.getHealth() > 0).count()
                + " vivosB=" + second.getPokemonList().stream().filter(p -> p.getHealth() > 0).count());
        var messages = battle.getShowdownMessages();
        messages.subList(Math.max(0, messages.size() - (over ? 4 : 8)), messages.size())
                .forEach(m -> System.out.println("SELFTEST LOG " + m.replace("\n", " / ")));
        pending.clear();
        if (stage++ < 2) battle = null;
        else finish(server);
    }

    private static void finish(MinecraftServer server) {
        System.out.println("SELFTEST FIN");
        server.halt(false);
        ticks = Integer.MIN_VALUE;
    }

    static void register() {
        if (System.getenv("KEKEMON_SELFTEST") == null) return;
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ticks++;
            if (ticks > 100) {
                battleStep(server);
                return;
            }
            if (ticks != 100) return;
            String[][] forms = {{"Raichu", "Normal"}, {"Raichu-Alola", "Alola"}, {"Rotom", "Normal"}, {"Rotom-Wash", "Wash"},
                    {"Rotom-Heat", "Heat"}, {"Oricorio", "Normal"}, {"Oricorio-Pom-Pom", "Pom-Pom"}, {"Oricorio-Pa'u", "Pa'u"},
                    {"Oricorio-Sensu", "Sensu"}, {"Ninetales-Alola", "Alola"}, {"Urshifu", "Normal"},
                    {"Urshifu-Rapid-Strike", "Rapid-Strike"}, {"Zoroark-Hisui", "Hisui"}, {"Tauros-Paldea-Aqua", "Paldea-Aqua"},
                    {"Ogerpon", "Normal"}, {"Ogerpon-Wellspring", "Wellspring"}, {"Indeedee", "Normal"}, {"Indeedee-F", "F"},
                    {"Landorus", "Normal"}, {"Landorus-Therian", "Therian"}, {"Necrozma-Dusk-Mane", "Dusk-Mane"}};
            for (String[] test : forms) {
                Set<String> results = new LinkedHashSet<>();
                for (int i = 0; i < 8; i++) {
                    var team = TeamBuilder.build(test[0] + "\n- Protect");
                    results.add(team.errors().isEmpty() ? team.pokemon().get(0).getForm().getName() : team.errors().toString());
                }
                System.out.println("SELFTEST " + (results.equals(Set.of(test[1])) ? "OK " : "FALLA ") + test[0] + " " + results);
            }
            var full = TeamBuilder.build("""
                    Incineroar @ Sitrus Berry
                    Ability: Intimidate
                    Level: 50
                    Tera Type: Ghost
                    EVs: 252 HP / 4 Atk / 252 SpD
                    Careful Nature
                    - Fake Out
                    - Flare Blitz
                    - Knock Off
                    - Parting Shot

                    Garchomp @ Life Orb
                    Ability: Rough Skin
                    EVs: 252 Atk / 4 SpD / 252 Spe
                    Jolly Nature
                    IVs: 0 SpA
                    - Swords Dance
                    - Earthquake
                    - Dragon Claw
                    - Protect

                    Rotom-Wash @ Choice Scarf
                    Ability: Levitate
                    - Hydro Pump
                    - Thunderbolt
                    - Volt Switch
                    - Trick
                    """);
            System.out.println("SELFTEST EQUIPO errores=" + full.errors());
            System.out.println("SELFTEST PACK " + BattleRegistry.INSTANCE.packTeam(
                    full.pokemon().stream().map(BattlePokemon.Companion::safeCopyOf).toList()));

        });
    }
}
