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
    public String achievementTitle = "", achievementDescription = "", achievementIcon = "";
    public boolean achievementAnnounce = true;
    /** Apaga el diálogo de derrota (el logro ya anuncia la victoria). */
    public boolean muteDefeat;
    /** NPC raid: un boss contra varios jugadores. Los porcentajes son configurables. */
    public boolean raid, raidPokemon = true;
    public int raidMaxPlayers = 4, raidHp = 300, raidPerPlayer = 50, raidDefence = 25, raidAttack = 15;
    public double raidSize = 4;
    public String raidModel = "";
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
        tag.putString("achTitle", achievementTitle);
        tag.putString("achDescription", achievementDescription);
        tag.putString("achIcon", achievementIcon);
        tag.putBoolean("achAnnounce", achievementAnnounce);
        tag.putBoolean("muteDefeat", muteDefeat);
        tag.putBoolean("raid", raid);
        tag.putBoolean("raidPokemon", raidPokemon);
        tag.putInt("raidMax", raidMaxPlayers);
        tag.putInt("raidHp", raidHp);
        tag.putInt("raidPerPlayer", raidPerPlayer);
        tag.putInt("raidDef", raidDefence);
        tag.putInt("raidAtk", raidAttack);
        tag.putDouble("raidSize", raidSize);
        tag.putBoolean("raidSizeV2", true);
        tag.putString("raidModel", raidModel);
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
        achievementTitle = tag.getString("achTitle");
        achievementDescription = tag.getString("achDescription");
        achievementIcon = tag.getString("achIcon");
        achievementAnnounce = !tag.contains("achAnnounce") || tag.getBoolean("achAnnounce");
        muteDefeat = tag.getBoolean("muteDefeat");
        raid = tag.getBoolean("raid");
        raidPokemon = !tag.contains("raidPokemon") || tag.getBoolean("raidPokemon");
        raidMaxPlayers = number(tag, "raidMax", 4, 1, 8);
        raidHp = number(tag, "raidHp", 300, 100, 10000);
        raidPerPlayer = number(tag, "raidPerPlayer", 50, 0, 1000);
        raidDefence = number(tag, "raidDef", 25, 0, 500);
        raidAttack = number(tag, "raidAtk", 15, 0, 500);
        raidSize = tag.contains("raidSize") ? Math.max(0.5, Math.min(10, tag.getDouble("raidSize"))) : 4;
        // Los boss guardados con el antiguo valor por defecto (3) pasan a 4
        if (!tag.getBoolean("raidSizeV2") && raidSize == 3) raidSize = 4;
        raidModel = tag.getString("raidModel");
    }

    private static int number(CompoundTag tag, String key, int fallback, int min, int max) {
        return tag.contains(key) ? Math.max(min, Math.min(max, tag.getInt(key))) : fallback;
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
