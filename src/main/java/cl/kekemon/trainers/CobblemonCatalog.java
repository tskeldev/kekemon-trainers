package cl.kekemon.trainers;

import cl.kekemon.trainers.paste.FormCatalog;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Species;

import java.util.HashSet;

/** Llena el catálogo con las especies y formas cargadas (incluye las de otros mods). */
public final class CobblemonCatalog {
    public static Species species(String name) {
        for (Species s : PokemonSpecies.INSTANCE.getImplemented()) {
            if (s.getName().equals(name)) return s;
        }
        return null;
    }

    public static FormCatalog build() {
        FormCatalog catalog = new FormCatalog();
        for (Species species : PokemonSpecies.INSTANCE.getImplemented()) {
            catalog.add(species.getName(), null, new HashSet<>());
            for (FormData form : species.getForms()) {
                catalog.add(species.getName(), form.getName(), new HashSet<>(form.getAspects()));
            }
        }
        return catalog;
    }
}
