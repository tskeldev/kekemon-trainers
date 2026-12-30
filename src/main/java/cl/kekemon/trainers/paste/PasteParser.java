package cl.kekemon.trainers.paste;

import java.util.*;
import java.util.regex.*;

/** Lee el formato de exportación de Pokémon Showdown / Pokepaste. */
public final class PasteParser {
    public record Result(List<PasteSet> team, List<String> errors) {
        public boolean ok() { return errors.isEmpty() && !team.isEmpty(); }
    }

    private static final Pattern GENDER = Pattern.compile("\\s*\\((M|F)\\)$");
    private static final Pattern NICK = Pattern.compile("^(.*)\\(([^()]+)\\)$");

    private final FormCatalog catalog;

    public PasteParser(FormCatalog catalog) { this.catalog = catalog; }

    public Result parse(String text) {
        List<PasteSet> team = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        String clean = text.replace("\uFEFF", "").replace("\r", "").replace('\u00A0', ' ');
        for (String block : clean.split("\n\\s*\n")) {
            List<String> lines = block.lines().map(String::trim)
                    .filter(l -> !l.isEmpty() && !l.startsWith("===")).toList();
            if (lines.isEmpty()) continue;
            PasteSet set = header(lines.get(0), errors);
            for (String line : lines.subList(1, lines.size())) field(set, line, errors);
            if (set.moves.isEmpty()) errors.add(set.species + ": no tiene movimientos");
            if (set.moves.size() > 4) errors.add(set.species + ": tiene más de 4 movimientos");
            team.add(set);
        }
        if (team.size() > 6) errors.add("El equipo tiene " + team.size() + " Pokémon (máximo 6)");
        if (team.isEmpty()) errors.add("No se encontró ningún Pokémon en el texto");
        return new Result(team, errors);
    }

    private PasteSet header(String line, List<String> errors) {
        PasteSet set = new PasteSet();
        int at = line.lastIndexOf(" @ ");
        if (at >= 0) {
            set.item = line.substring(at + 3).trim();
            line = line.substring(0, at).trim();
        }
        Matcher g = GENDER.matcher(line);
        if (g.find()) {
            set.gender = g.group(1);
            line = line.substring(0, g.start()).trim();
        }
        Matcher n = NICK.matcher(line);
        if (n.matches()) {
            set.nickname = n.group(1).trim();
            line = n.group(2).trim();
        }
        set.species = line;
        set.form = catalog.find(line).orElse(null);
        if (set.form == null) errors.add("Especie o forma desconocida: " + line);
        return set;
    }

    private void field(PasteSet set, String line, List<String> errors) {
        if (line.startsWith("-")) {
            // "Protect / Detect": se usa la primera opción
            String move = line.substring(1).split("/")[0].trim();
            if (!move.isEmpty()) set.moves.add(move);
            return;
        }
        if (line.endsWith(" Nature")) {
            set.nature = line.substring(0, line.length() - 7).trim();
            return;
        }
        int colon = line.indexOf(':');
        if (colon < 0) { errors.add(set.species + ": línea no reconocida: " + line); return; }
        String key = line.substring(0, colon).trim();
        String value = line.substring(colon + 1).trim();
        try {
            switch (key) {
                case "Ability" -> set.ability = value;
                case "Level" -> set.level = range(value, 1, 100);
                case "Shiny" -> set.shiny = value.equalsIgnoreCase("Yes");
                case "Happiness" -> set.happiness = range(value, 0, 255);
                case "Tera Type" -> set.teraType = value;
                case "Gigantamax" -> set.gigantamax = value.equalsIgnoreCase("Yes");
                case "EVs" -> stats(value, set.evs, 252);
                case "IVs" -> stats(value, set.ivs, 31);
                case "Dynamax Level", "Pokeball", "Hidden Power" -> { }
                default -> errors.add(set.species + ": campo no reconocido: " + key);
            }
        } catch (IllegalArgumentException e) {
            errors.add(set.species + ": valor inválido en " + key + ": " + value);
        }
    }

    private static int range(String v, int min, int max) {
        int n = Integer.parseInt(v.trim());
        if (n < min || n > max) throw new IllegalArgumentException(v);
        return n;
    }

    private static void stats(String value, int[] into, int max) {
        for (String part : value.split("/")) {
            String[] kv = part.trim().split("\\s+");
            if (kv.length != 2) throw new IllegalArgumentException(part);
            int i = Arrays.asList(PasteSet.STATS).indexOf(kv[1]);
            if (i < 0) throw new IllegalArgumentException(part);
            into[i] = range(kv[0], 0, max);
        }
    }
}
