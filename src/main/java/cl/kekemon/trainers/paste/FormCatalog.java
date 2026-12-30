package cl.kekemon.trainers.paste;

import java.util.*;

/**
 * Índice "id de Showdown" -> especie + forma. No tiene formas escritas a mano:
 * el mod lo llena al arrancar recorriendo las especies cargadas en el juego.
 */
public final class FormCatalog {
    public record Entry(String species, String form, Set<String> aspects) {}

    private final Map<String, Entry> byId = new HashMap<>();

    public static String id(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
                .replace("♀", "f").replace("♂", "m")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** form = null para la forma base. */
    public void add(String species, String form, Set<String> aspects) {
        Entry e = new Entry(species, form, Set.copyOf(aspects));
        String base = id(species);
        if (form == null) {
            byId.put(base, e);
            return;
        }
        String f = id(form);
        byId.put(base + f, e);
        // Showdown abrevia el sexo: Indeedee-F, Basculegion-F
        if (f.equals("female")) byId.put(base + "f", e);
        if (f.equals("male")) byId.put(base + "m", e);
    }

    /** Nunca cae a la forma base en silencio: si no existe, devuelve vacío. */
    public Optional<Entry> find(String showdownName) {
        return Optional.ofNullable(byId.get(id(showdownName)));
    }
}
