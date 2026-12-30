package cl.kekemon.trainers;

import cl.kekemon.trainers.battle.TeamBuilder;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

import java.util.LinkedHashSet;
import java.util.Set;

/** Prueba automática en GitHub: solo corre si existe la variable KEKEMON_SELFTEST. */
final class SelfTest {
    private static int ticks;

    static void register() {
        if (System.getenv("KEKEMON_SELFTEST") == null) return;
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (++ticks != 100) return;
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
            System.out.println("SELFTEST FIN");
            server.halt(false);
        });
    }
}
