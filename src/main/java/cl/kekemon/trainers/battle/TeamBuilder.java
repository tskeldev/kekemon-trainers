package cl.kekemon.trainers.battle;

import cl.kekemon.trainers.CobblemonCatalog;
import cl.kekemon.trainers.paste.FormCatalog;
import cl.kekemon.trainers.paste.PasteParser;
import cl.kekemon.trainers.paste.PasteSet;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.abilities.Abilities;
import com.cobblemon.mod.common.api.moves.Moves;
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
        if (set.form.form() != null && !p.getForm().getName().equals(set.form.form())) {
            errors.add(set.species + ": Cobblemon no aplicó la forma (quedó " + p.getForm().getName() + ")");
        }
        p.setLevel(set.level);
        if (set.nickname != null) p.setNickname(Component.literal(set.nickname));
        if ("M".equals(set.gender)) p.setGender(Gender.MALE);
        if ("F".equals(set.gender)) p.setGender(Gender.FEMALE);
        p.setShiny(set.shiny);
        p.setFriendship(set.happiness, true);
        p.setGmaxFactor(set.gigantamax);

        if (set.nature != null) {
            var nature = Natures.getNature(set.nature.toLowerCase(Locale.ROOT));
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

    /** Busca el objeto ignorando guiones bajos; prioriza Cobblemon, luego otros mods. */
    static ItemStack item(String name) {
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
