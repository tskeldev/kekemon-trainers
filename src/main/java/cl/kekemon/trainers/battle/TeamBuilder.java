package cl.kekemon.trainers.battle;

import cl.kekemon.trainers.CobblemonCatalog;
import cl.kekemon.trainers.paste.FormCatalog;
import cl.kekemon.trainers.paste.PasteParser;
import cl.kekemon.trainers.paste.PasteSet;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.abilities.Abilities;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.pokemon.feature.StringSpeciesFeature;
import com.cobblemon.mod.common.api.pokemon.Natures;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.api.types.tera.TeraTypes;
import com.cobblemon.mod.common.pokemon.Gender;
import com.cobblemon.mod.common.pokemon.Pokemon;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Convierte el texto de Showdown en Pokémon reales. Cualquier dato no reconocido es un error. */
public final class TeamBuilder {
    public record Team(List<Pokemon> pokemon, List<String> errors) {}

    private static final Stats[] STATS = {Stats.HP, Stats.ATTACK, Stats.DEFENCE,
            Stats.SPECIAL_ATTACK, Stats.SPECIAL_DEFENCE, Stats.SPEED};

    public static Team build(String paste) {
        var parsed = new PasteParser(CobblemonCatalog.build()).parse(paste);
        List<String> errors = new ArrayList<>(parsed.errors());
        List<Pokemon> team = new ArrayList<>();
        if (errors.isEmpty()) {
            for (PasteSet set : parsed.team()) {
                try {
                    team.add(create(set, errors));
                } catch (RuntimeException e) {
                    errors.add(set.species + ": " + e);
                }
            }
        }
        return new Team(team, errors);
    }

    private static Pokemon create(PasteSet set, List<String> errors) {
        Pokemon p = new Pokemon();
        p.setSpecies(CobblemonCatalog.species(set.form.species()));
        p.setForcedAspects(new HashSet<>(set.form.aspects()));
        p.updateAspects();
        p.initialize();
        fixStyles(p, set);
        p.setLevel(set.level);
        if (set.nickname != null) p.setNickname(Component.literal(set.nickname));
        if ("M".equals(set.gender)) p.setGender(Gender.MALE);
        if ("F".equals(set.gender)) p.setGender(Gender.FEMALE);
        // En Showdown "Indeedee" es macho e "Indeedee-F" hembra
        if ("F".equals(set.form.form()) || "Female".equals(set.form.form())) p.setGender(Gender.FEMALE);
        else if (set.gender == null && p.getSpecies().getForms().stream()
                .anyMatch(f -> f.getName().equals("F") || f.getName().equals("Female"))) p.setGender(Gender.MALE);
        p.updateAspects();
        String expected = set.form.form() == null ? "Normal" : set.form.form();
        if (!p.getForm().getName().equals(expected)) {
            errors.add(set.species + ": Cobblemon no aplicó la forma (quedó " + p.getForm().getName() + ")");
        }
        p.setShiny(set.shiny);
        p.setFriendship(set.happiness, true);
        p.setGmaxFactor(set.gigantamax);

        {
            // Sin naturaleza en el texto, Showdown usa una neutra
            String natureName = set.nature == null ? "serious" : set.nature;
            var nature = Natures.getNature(natureName.toLowerCase(Locale.ROOT));
            if (nature == null) errors.add(set.species + ": naturaleza desconocida " + set.nature);
            else p.setNature(nature);
        }
        if (set.ability != null) {
            var ability = Abilities.get(FormCatalog.id(set.ability));
            if (ability == null) errors.add(set.species + ": habilidad desconocida " + set.ability);
            else p.setAbility$common(ability.create(true, Priority.LOWEST));
        }
        if (set.teraType != null) {
            var tera = TeraTypes.getByName(FormCatalog.id(set.teraType));
            if (tera == null) errors.add(set.species + ": teratipo desconocido " + set.teraType);
            else p.setTeraType(tera);
        }
        for (int i = 0; i < 6; i++) {
            p.setIV(STATS[i], set.ivs[i]);
            p.setEV(STATS[i], 0);
        }
        for (int i = 0; i < 6; i++) p.setEV(STATS[i], set.evs[i]);

        p.getMoveSet().clear();
        int slot = 0;
        for (String name : set.moves) {
            if (slot >= 4) break;
            // "Hidden Power [Ice]" -> hiddenpower
            var move = Moves.getByName(FormCatalog.id(name.replaceAll("\\[.*?\\]", "")));
            if (move == null) errors.add(set.species + ": movimiento desconocido " + name);
            else p.getMoveSet().setMove(slot++, move.create());
        }
        if (set.item != null) {
            ItemStack item = item(set.item);
            if (item.isEmpty()) errors.add(set.species + ": objeto desconocido " + set.item);
            else p.setHeldItem$common(item);
        }
        p.heal();
        return p;
    }

    /** Estilo que corresponde a la forma base cuando el juego lo sortea. */
    private static final Map<String, String> BASE_STYLE = Map.of(
            "Oricorio", "baile", "Urshifu", "single_strike", "Ogerpon", "teal",
            "Landorus", "incarnate", "Thundurus", "incarnate", "Tornadus", "incarnate", "Enamorus", "incarnate");

    /**
     * Cobblemon sortea algunas características (estilo de Oricorio, etc.) al crear el Pokémon.
     * Aquí se reemplaza el valor sorteado por el que pide el equipo.
     */
    private static void fixStyles(Pokemon p, PasteSet set) {
        for (var feature : p.getFeatures()) {
            if (!(feature instanceof StringSpeciesFeature choice)) continue;
            String current = choice.getValue();
            String suffix = p.getAspects().stream()
                    .filter(a -> a.startsWith(current + "-") && !set.form.aspects().contains(a))
                    .map(a -> a.substring(current.length())).findFirst().orElse(null);
            if (suffix == null) continue;
            String wanted = set.form.aspects().stream().filter(a -> a.endsWith(suffix))
                    .map(a -> a.substring(0, a.length() - suffix.length())).findFirst()
                    .orElse(set.form.form() == null ? BASE_STYLE.get(p.getSpecies().getName()) : null);
            if (wanted == null) continue;
            choice.setValue(wanted);
            p.markFeatureDirty(choice);
        }
        p.updateAspects();
    }

    /** Especies que Cobblemon aún no trae con modelo propio. */
    public static List<String> missingModels(List<Pokemon> team) {
        return team.stream().filter(p -> !p.getSpecies().getImplemented())
                .map(p -> p.getSpecies().getName()).distinct().toList();
    }

    /** Busca el objeto ignorando guiones bajos; prioriza Cobblemon, luego otros mods. */
    static ItemStack item(String name) {
        // Acepta también el id completo, como en /give: mega_showdown:froslassite
        if (name.contains(":")) {
            ResourceLocation exact = ResourceLocation.tryParse(name.trim().toLowerCase(Locale.ROOT));
            return exact != null && BuiltInRegistries.ITEM.containsKey(exact)
                    ? new ItemStack(BuiltInRegistries.ITEM.get(exact)) : ItemStack.EMPTY;
        }
        String wanted = FormCatalog.id(name);
        ResourceLocation best = null;
        int bestRank = 99;
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
            if (!FormCatalog.id(id.getPath()).equals(wanted)) continue;
            int rank = switch (id.getNamespace()) {
                case "cobblemon" -> 0;
                case "mega_showdown" -> 1;
                case "minecraft" -> 3;
                default -> 2;
            };
            if (rank < bestRank) {
                best = id;
                bestRank = rank;
            }
        }
        return best == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(best));
    }
}
