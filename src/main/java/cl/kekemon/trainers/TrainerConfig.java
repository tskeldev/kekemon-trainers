package cl.kekemon.trainers;

import net.minecraft.nbt.CompoundTag;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Todo lo configurable de un NPC. Se guarda dentro de la propia entidad. */
public final class TrainerConfig {
    public static final String[] DIALOGS = {"saludo", "gana", "pierde", "ultimo"};

    public String team = "";
    public final String[] dialog = {"", "", "", ""};
    public final boolean[] dialogPublic = new boolean[4];
    public boolean level50, randomOrder, doubles, slim;
    public int maxWins;
    public String rewards = "";
    public String music = "";
    public byte[] skin = new byte[0];
    public final Map<UUID, Integer> wins = new HashMap<>();

    /** Parte editable desde el menú (sin skin ni contadores). */
    public CompoundTag writeSettings() {
        CompoundTag tag = new CompoundTag();
        tag.putString("team", team);
        for (int i = 0; i < 4; i++) {
            tag.putString("d_" + DIALOGS[i], dialog[i]);
            tag.putBoolean("p_" + DIALOGS[i], dialogPublic[i]);
        }
        tag.putBoolean("level50", level50);
        tag.putBoolean("random", randomOrder);
        tag.putBoolean("doubles", doubles);
        tag.putBoolean("slim", slim);
        tag.putInt("maxWins", maxWins);
        tag.putString("rewards", rewards);
        tag.putString("music", music);
        return tag;
    }

    public void readSettings(CompoundTag tag) {
        team = tag.getString("team");
        for (int i = 0; i < 4; i++) {
            dialog[i] = tag.getString("d_" + DIALOGS[i]);
            dialogPublic[i] = tag.getBoolean("p_" + DIALOGS[i]);
        }
        level50 = tag.getBoolean("level50");
        randomOrder = tag.getBoolean("random");
        doubles = tag.getBoolean("doubles");
        slim = tag.getBoolean("slim");
        maxWins = Math.max(0, tag.getInt("maxWins"));
        rewards = tag.getString("rewards");
        music = tag.getString("music");
    }

    public CompoundTag save() {
        CompoundTag tag = writeSettings();
        tag.putByteArray("skin", skin);
        CompoundTag w = new CompoundTag();
        wins.forEach((id, n) -> w.putInt(id.toString(), n));
        tag.put("wins", w);
        return tag;
    }

    public void load(CompoundTag tag) {
        readSettings(tag);
        skin = tag.getByteArray("skin");
        wins.clear();
        CompoundTag w = tag.getCompound("wins");
        for (String key : w.getAllKeys()) wins.put(UUID.fromString(key), w.getInt(key));
    }
}
