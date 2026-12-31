package cl.kekemon.trainers;

import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.entity.SpawnEvent;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Posiciones de los repelentes de una dimensión; funciona aunque su chunk no esté cargado. */
public final class Repellents extends SavedData {
    private final Map<Long, Integer> blocks = new HashMap<>();

    private final Map<Long, UUID> owners = new HashMap<>();

    public static Repellents of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(Repellents::new, Repellents::load, null), "kekemon_repelentes");
    }

    private static Repellents load(CompoundTag tag, HolderLookup.Provider registries) {
        Repellents data = new Repellents();
        for (String key : tag.getAllKeys()) {
            if (!key.equals("owners")) data.blocks.put(Long.parseLong(key), tag.getInt(key));
        }
        CompoundTag owners = tag.getCompound("owners");
        for (String key : owners.getAllKeys()) data.owners.put(Long.parseLong(key), owners.getUUID(key));
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        blocks.forEach((pos, radius) -> tag.putInt(Long.toString(pos), radius));
        CompoundTag owned = new CompoundTag();
        owners.forEach((pos, owner) -> owned.putUUID(Long.toString(pos), owner));
        tag.put("owners", owned);
        return tag;
    }

    void put(BlockPos pos, int radius) {
        blocks.put(pos.asLong(), radius);
        setDirty();
    }

    void remove(BlockPos pos) {
        owners.remove(pos.asLong());
        if (blocks.remove(pos.asLong()) != null) setDirty();
    }

    void setOwner(BlockPos pos, UUID owner) {
        owners.put(pos.asLong(), owner);
        setDirty();
    }

    boolean canUse(BlockPos pos, Player player) {
        return KekemonTrainers.canEdit(player) || player.getUUID().equals(owners.get(pos.asLong()));
    }

    /** Círculo en horizontal; en altura llega la misma distancia hacia arriba y hacia abajo. */
    private boolean covers(BlockPos target) {
        for (var entry : blocks.entrySet()) {
            BlockPos pos = BlockPos.of(entry.getKey());
            int radius = entry.getValue();
            int dx = target.getX() - pos.getX(), dz = target.getZ() - pos.getZ();
            if (dx * dx + dz * dz <= radius * radius && Math.abs(target.getY() - pos.getY()) <= radius) return true;
        }
        return false;
    }

    /** Solo frena apariciones naturales: sacar tu Pokémon o los combates no pasan por este evento. */
    static void register() {
        Function1<SpawnEvent<?>, Unit> handler = event -> {
            if (event.getEntity() instanceof PokemonEntity) {
                var where = event.getSpawnablePosition();
                if (of(where.getWorld()).covers(where.getPosition())) event.cancel();
            }
            return Unit.INSTANCE;
        };
        CobblemonEvents.ENTITY_SPAWN.subscribe(Priority.NORMAL, handler);

        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> {
            if (!state.is(KekemonTrainers.REPELLENT) || !(level instanceof ServerLevel server)) return true;
            if (of(server).canUse(pos, player)) return true;
            player.displayClientMessage(Component.literal("Este repelente no es tuyo"), true);
            return false;
        });
    }
}
