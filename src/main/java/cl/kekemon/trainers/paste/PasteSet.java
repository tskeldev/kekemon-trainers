package cl.kekemon.trainers.paste;

import java.util.*;

/** Un Pokémon del equipo. Todo es mutable para poder editarlo desde el menú. */
public final class PasteSet {
    public static final String[] STATS = {"HP", "Atk", "Def", "SpA", "SpD", "Spe"};

    public String species, nickname, gender, item, ability, nature, teraType;
    public int level = 100, happiness = 255;
    public boolean shiny, gigantamax;
    public final int[] evs = new int[6];
    public final int[] ivs = {31, 31, 31, 31, 31, 31};
    public final List<String> moves = new ArrayList<>();
    public FormCatalog.Entry form;
}
