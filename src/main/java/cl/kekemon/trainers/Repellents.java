package cl.kekemon.trainers;

import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.entity.SpawnEvent;
import com.cobblemon.mod.common.api.spawning.detail.SpawnAction;
import com.cobblemon.mod.common.api.spawning.influence.SpawningInfluence;
import com.cobblemon.mod.common.api.spawning.position.SpawnablePosition;
import com.cobblemon.mod.common.api.spawning.spawner.PlayerSpawnerFactory;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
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

    /** Marca guardada en la entidad para que un salvaje raro siga exento después de aparecer. */
    private static final String RARE_TAG = "kekemon_rare";
    private static final Set<String> COMMON_BUCKETS = Set.of("common", "uncommon", "rare");

    /** Rareza de la aparición que se está ejecutando: el evento de spawn no la trae. */
    private static SpawnAction<?> currentAction;

    private static final SpawningInfluence RARITY = new SpawningInfluence() {
        @Override
        public void affectAction(SpawnAction<?> action) {
            currentAction = action;
        }
    };

    /** ultra-rare o superior: cualquier categoría que no sea common, uncommon ni rare. */
    private static boolean rareBucket(SpawnablePosition where) {
        return currentAction != null && currentAction.getSpawnablePosition() == where
                && !COMMON_BUCKETS.contains(currentAction.getBucket());
    }

    private static boolean exempt(PokemonEntity entity) {
        Pokemon pokemon = entity.getPokemon();
        return pokemon.getShiny() || entity.getTags().contains(RARE_TAG)
                || pokemon.isLegendary() || pokemon.isMythical() || pokemon.isUltraBeast();
    }

    /** Solo salvajes libres: nunca los de jugadores, NPCs, combates ni los gigantes de raid (sin IA). */
    private static boolean repellable(PokemonEntity entity) {
        return entity.isAlive() && !entity.isNoAi() && !entity.isBattling() && entity.getOwnerUUID() == null
                && entity.getPokemon().isWild() && !exempt(entity);
    }

    /** Como un creeper ante un gato: los salvajes dentro del radio se alejan caminando. */
    private void scare(ServerLevel level) {
        for (var entry : blocks.entrySet()) {
            BlockPos pos = BlockPos.of(entry.getKey());
            if (!level.hasChunkAt(pos)) continue;
            int radius = entry.getValue();
            Vec3 center = Vec3.atCenterOf(pos);
            AABB area = new AABB(pos).inflate(radius);
            for (PokemonEntity entity : level.getEntitiesOfClass(PokemonEntity.class, area, Repellents::repellable)) {
                double dx = entity.getX() - center.x, dz = entity.getZ() - center.z;
                if (dx * dx + dz * dz > (double) radius * radius) continue;
                flee(entity, center, radius);
            }
        }
    }

    private static void flee(PokemonEntity entity, Vec3 center, int radius) {
        // Si ya va hacia fuera del radio, no se le cambia el destino
        BlockPos going = entity.getNavigation().getTargetPos();
        if (!entity.getNavigation().isDone() && going != null) {
            double gx = going.getX() + 0.5 - center.x, gz = going.getZ() + 0.5 - center.z;
            if (gx * gx + gz * gz > (double) radius * radius) return;
        }
        Vec3 target = DefaultRandomPos.getPosAway(entity, 16, 7, center);
        if (target == null) {
            // Voladores, acuáticos o rincones: en línea recta hacia fuera
            Vec3 out = new Vec3(entity.getX() - center.x, 0, entity.getZ() - center.z);
            out = out.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : out.normalize();
            target = entity.position().add(out.scale(10));
        }
        // La memoria evita que el cerebro de Cobblemon pise la ruta con otra tarea
        entity.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(target, FLEE_SPEED, 0));
        entity.getNavigation().moveTo(target.x, target.y, target.z, FLEE_SPEED);
    }

    private static final float FLEE_SPEED = 1.4F;

    /** Solo frena apariciones naturales: sacar tu Pokémon o los combates no pasan por este evento. */
    static void register() {
        Function1<SpawnEvent<?>, Unit> handler = event -> {
            if (event.getEntity() instanceof PokemonEntity entity) {
                var where = event.getSpawnablePosition();
                if (rareBucket(where)) entity.addTag(RARE_TAG);
                // El shiny ya está decidido aquí: se deja pasar sin cambiar su probabilidad
                if (!exempt(entity) && of(where.getWorld()).covers(where.getPosition())) event.cancel();
            }
            return Unit.INSTANCE;
        };
        CobblemonEvents.ENTITY_SPAWN.subscribe(Priority.NORMAL, handler);
        PlayerSpawnerFactory.INSTANCE.getInfluenceBuilders().add(player -> RARITY);

        ServerTickEvents.END_WORLD_TICK.register(level -> {
            if (level.getGameTime() % 10 == 0) of(level).scare(level);
        });

        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> {
            if (!state.is(KekemonTrainers.REPELLENT) || !(level instanceof ServerLevel server)) return true;
            if (of(server).canUse(pos, player)) return true;
            player.displayClientMessage(Component.literal("Este repelente no es tuyo"), true);
            return false;
        });
    }
}
