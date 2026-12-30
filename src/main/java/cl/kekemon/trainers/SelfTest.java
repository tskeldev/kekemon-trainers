package cl.kekemon.trainers;

import cl.kekemon.trainers.battle.TeamBuilder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

/** Prueba automática en GitHub: solo corre si existe la variable KEKEMON_SELFTEST. */
final class SelfTest {
    private static int ticks;

    static void register() {
        if (System.getenv("KEKEMON_SELFTEST") == null) return;
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (++ticks != 100) return;
            String[] species = {"Raichu-Alola", "Rotom-Wash", "Rotom-Heat", "Oricorio-Pom-Pom", "Oricorio-Pa'u",
                    "Oricorio-Sensu", "Ninetales-Alola", "Urshifu-Rapid-Strike", "Weezing-Galar", "Zoroark-Hisui",
                    "Tauros-Paldea-Aqua", "Ogerpon-Wellspring", "Indeedee-F", "Landorus-Therian", "Necrozma-Dusk-Mane"};
            for (String name : species) {
                var team = TeamBuilder.build(name + " @ Leftovers\nLevel: 50\nEVs: 252 HP / 252 SpA\nModest Nature\nTera Type: Water\n- Protect");
                String result = team.errors().isEmpty()
                        ? "OK " + team.pokemon().get(0).getForm().getName() + " " + team.pokemon().get(0).getAspects()
                        : "ERROR " + team.errors();
                System.out.println("SELFTEST " + name + ": " + result);
            }
            for (String n : new String[]{"Oricorio", "Urshifu", "Ogerpon", "Landorus", "Necrozma"}) {
                var sp = CobblemonCatalog.species(n);
                if (sp == null) { System.out.println("SELFTEST DUMP " + n + " no existe"); continue; }
                System.out.println("SELFTEST DUMP " + n + " implemented=" + sp.getImplemented() + " features=" + sp.getFeatures() + " forms="
                        + sp.getForms().stream().map(f -> f.getName() + f.getAspects()).toList());
            }
            System.out.println("SELFTEST FIN");
            server.halt(false);
        });
    }
}
