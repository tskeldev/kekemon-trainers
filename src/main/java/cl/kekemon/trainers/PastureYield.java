package cl.kekemon.trainers;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.drop.DropEntry;
import com.cobblemon.mod.common.api.drop.ItemDropEntry;
import com.cobblemon.mod.common.block.entity.PokemonPastureBlockEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

import java.util.Set;

/** Pokémon en un criadero sueltan, de a poco, lo mismo que su especie larga al ser derrotada. */
public final class PastureYield {
    private static final double PER_HOUR = 2.5;
    private static final double MAX_FRIENDSHIP_BONUS = 1.0;
    private static final int MAX_NEARBY = 32;
    private static final Set<String> SKIP = Set.of(
            "minecraft:bone", "minecraft:bone_meal", "minecraft:rotten_flesh", "minecraft:spider_eye",
            "minecraft:leather", "minecraft:rabbit_hide", "minecraft:rabbit_foot", "minecraft:white_wool",
            "cobblemon:sharp_beak");

    private PastureYield() {}

    public static void tick(ServerLevel level, BlockPos pos, BlockEntity entity) {
        if (!(entity instanceof PokemonPastureBlockEntity pasture)) return;
        for (var tethering : pasture.getTetheredPokemon()) {
            Pokemon pokemon = tethering.getPokemon();
            if (pokemon == null || pokemon.isFainted() || pokemon.getEntity() == null) continue;
            double chance = chancePerTick(pokemon.getFriendship());
            if (level.random.nextDouble() >= chance || !roomNearby(level, pos)) continue;
            spawn(level, pokemon, pos);
        }
    }

    private static double chancePerTick(int friendship) {
        double bonus = 1.0 + MAX_FRIENDSHIP_BONUS * Math.max(0, Math.min(255, friendship)) / 255.0;
        return Math.min(PER_HOUR * bonus, 3600.0) / 72000.0;
    }

    private static boolean roomNearby(ServerLevel level, BlockPos pos) {
        int wander = Cobblemon.INSTANCE.getConfig().getPastureMaxWanderDistance();
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(wander)).size() < MAX_NEARBY;
    }

    private static void spawn(ServerLevel level, Pokemon pokemon, BlockPos pos) {
        var drops = pokemon.getForm().getDrops();
        for (DropEntry drop : drops.getDrops(drops.getAmount(), pokemon)) {
            if (!(drop instanceof ItemDropEntry item)) continue;
            String id = item.getItem().toString();
            if (SKIP.contains(id)) continue;
            var resource = ResourceLocation.tryParse(id);
            var mcItem = resource == null ? null : net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .getOptional(resource).orElse(null);
            if (mcItem == null || mcItem == Items.AIR) continue;
            var entity = pokemon.getEntity();
            level.addFreshEntity(new ItemEntity(level, entity.getX(), entity.getY() + 0.3, entity.getZ(),
                    new ItemStack(mcItem)));
        }
    }
}
