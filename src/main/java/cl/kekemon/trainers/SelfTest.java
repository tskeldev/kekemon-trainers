package cl.kekemon.trainers;

import cl.kekemon.trainers.ai.TrainerAI;
import cl.kekemon.trainers.battle.TeamBuilder;
import cl.kekemon.trainers.battle.TrainerActor;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.BattleFormat;
import com.cobblemon.mod.common.battles.BattleSide;
import com.cobblemon.mod.common.battles.actor.TrainerBattleActor;
import net.minecraft.server.MinecraftServer;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Prueba automática en GitHub: solo corre si existe la variable KEKEMON_SELFTEST. */
final class SelfTest {
    private static int ticks;

    private static PokemonBattle battle;
    private static TrainerActor first;
    private static BattleActor second;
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

    /** Dos IA combaten entre sí: primero individual y luego dobles. */
    private static void battleStep(MinecraftServer server) {
        if (battle == null) {
            var level = server.overworld();
            var npc = KekemonTrainers.TRAINER.create(level);
            var spawn = level.getSharedSpawnPos();
            npc.moveTo(spawn.getX(), spawn.getY() + 1, spawn.getZ(), 0, 0);
            level.addFreshEntity(npc);
            first = new TrainerActor(npc, team(TEAM_A), new TrainerAI());
            second = new TrainerBattleActor("Rival", UUID.randomUUID(), team(TEAM_B), new TrainerAI());
            var format = stage == 0 ? BattleFormat.Companion.getGEN_9_SINGLES() : BattleFormat.Companion.getGEN_9_DOUBLES();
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
        boolean over = battle.getEnded();
        if (!over && ticks - started < 6000) return;
        System.out.println("SELFTEST COMBATE " + (stage == 0 ? "individual" : "dobles") + " terminado=" + over
                + " turnos=" + battle.getTurn() + " ganadores=" + battle.getWinners().stream().map(a -> a.getName().getString()).toList()
                + " vivosA=" + first.getPokemonList().stream().filter(p -> p.getHealth() > 0).count()
                + " vivosB=" + second.getPokemonList().stream().filter(p -> p.getHealth() > 0).count());
        battle.getShowdownMessages().stream().filter(m -> m.contains("|switch|") || m.contains("|move|") || m.contains("|error"))
                .limit(14).forEach(m -> System.out.println("SELFTEST LOG " + m.replace("\n", " / ")));
        if (stage++ == 0) battle = null;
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
