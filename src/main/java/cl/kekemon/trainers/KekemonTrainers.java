package cl.kekemon.trainers;

import cl.kekemon.trainers.battle.Battles;
import cl.kekemon.trainers.battle.PvpCommand;
import cl.kekemon.trainers.battle.TeamBattleCommand;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.item.Item;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class KekemonTrainers implements ModInitializer {
    public static final String MOD_ID = "kekemon_trainers";
    public static EntityType<TrainerEntity> TRAINER;
    public static Item TRAINER_EGG;
    public static Item CONFIG_CUBE;
    public static Block REPELLENT;

    /** Jugador -> NPC que está moviendo. */
    private static final Map<UUID, UUID> SELECTED = new HashMap<>();
    /** Jugador -> NPC copiado. */
    private static final Map<UUID, CompoundTag> CLIPBOARD = new HashMap<>();
    private static final Set<UUID> SNEAKING = new HashSet<>();

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    /** Solo operadores o jugadores en creativo pueden crear y editar NPCs. */
    public static boolean canEdit(Player player) {
        return player.hasPermissions(2) || player.isCreative();
    }

    private static void say(Player player, String text) {
        player.displayClientMessage(Component.literal(text), true);
    }

    @Override
    public void onInitialize() {
        TRAINER = Registry.register(BuiltInRegistries.ENTITY_TYPE, id("trainer"),
                EntityType.Builder.<TrainerEntity>of(TrainerEntity::new, MobCategory.MISC)
                        .sized(0.6F, 1.8F).clientTrackingRange(10).build("trainer"));
        FabricDefaultAttributeRegistry.register(TRAINER, Mob.createMobAttributes());
        TRAINER_EGG = Registry.register(BuiltInRegistries.ITEM, id("trainer_egg"),
                new TrainerEggItem(new Item.Properties(), false));
        Item raidEgg = Registry.register(BuiltInRegistries.ITEM, id("raid_egg"),
                new TrainerEggItem(new Item.Properties(), true));
        CONFIG_CUBE = Registry.register(BuiltInRegistries.ITEM, id("config_cube"),
                new ConfigCubeItem(new Item.Properties().stacksTo(1)));
        // Solo su dueño o un operador puede quitarlo (ver Repellents)
        REPELLENT = Registry.register(BuiltInRegistries.BLOCK, id("repellent"),
                new RepellentBlock(BlockBehaviour.Properties.of().strength(2.0F, 3600000.0F)
                        .pushReaction(PushReaction.BLOCK)));
        Item repellent = Registry.register(BuiltInRegistries.ITEM, id("repellent"),
                new BlockItem(REPELLENT, new Item.Properties()));
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> {
            tab.accept(TRAINER_EGG);
            tab.accept(raidEgg);
            tab.accept(CONFIG_CUBE);
            tab.accept(repellent);
        });
        Network.register();
        Battles.register();
        Achievements.register();
        Repellents.register();
        RaidVisual.register();
        GivePasteCommand.register();
        PvpCommand.register();
        TeamBattleCommand.register();
        registerCube();

        // /kekemon forma Raichu-Alola
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(
                Commands.literal("kekemon").then(Commands.literal("forma")
                        .then(Commands.argument("nombre", StringArgumentType.greedyString()).executes(context -> {
                            String name = StringArgumentType.getString(context, "nombre");
                            var found = CobblemonCatalog.build().find(name);
                            String message = found
                                    .map(e -> name + " -> especie " + e.species() + ", forma "
                                            + (e.form() == null ? "base" : e.form()) + ", aspectos " + e.aspects())
                                    .orElse("No reconozco: " + name);
                            context.getSource().sendSuccess(() -> Component.literal(message), false);
                            return found.isPresent() ? 1 : 0;
                        })))));
    }

    private static void paste(ServerLevel level, Player player, BlockPos pos) {
        CompoundTag copy = CLIPBOARD.get(player.getUUID());
        if (copy == null) {
            say(player, "Primero haz click derecho sobre un NPC para copiarlo");
            return;
        }
        TrainerEntity npc = TRAINER.create(level);
        if (npc == null) return;
        npc.config.load(copy);
        float yaw = player.getYRot() + 180.0F;
        npc.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0.0F);
        npc.setYHeadRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setCustomName(Component.literal(copy.getString("name")));
        npc.setCustomNameVisible(true);
        level.addFreshEntity(npc);
        say(player, "NPC pegado");
    }

    private static void registerCube() {
        // Shift (al presionarlo) con el cubo en la mano: siguiente modo
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (!player.isShiftKeyDown()) {
                    SNEAKING.remove(player.getUUID());
                } else if (SNEAKING.add(player.getUUID()) && player.getMainHandItem().is(CONFIG_CUBE)) {
                    var mode = ConfigCubeItem.cycle(player.getMainHandItem());
                    SELECTED.remove(player.getUUID());
                    say(player, "Modo: " + mode.name());
                }
            }
        });

        // Click derecho sobre el NPC
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            var stack = player.getItemInHand(hand);
            if (hand != InteractionHand.MAIN_HAND || !stack.is(CONFIG_CUBE)
                    || !(RaidVisual.owner(entity) instanceof TrainerEntity npc)) {
                return InteractionResult.PASS;
            }
            if (level.isClientSide) return InteractionResult.SUCCESS;
            if (!canEdit(player)) {
                say(player, "No tienes permiso para editar NPCs");
                return InteractionResult.FAIL;
            }
            switch (ConfigCubeItem.mode(stack)) {
                case MOVER -> {
                    SELECTED.put(player.getUUID(), npc.getUUID());
                    say(player, "NPC seleccionado. Click izquierdo en el bloque de destino");
                }
                case ELIMINAR -> {
                    npc.discard();
                    say(player, "NPC eliminado");
                }
                case CONFIGURAR -> Network.open((ServerPlayer) player, npc);
                case COPIAR -> {
                    CompoundTag copy = npc.config.save();
                    copy.remove("wins");
                    copy.putString("name", npc.getName().getString());
                    CLIPBOARD.put(player.getUUID(), copy);
                    say(player, "NPC copiado. Click izquierdo en un bloque para pegarlo");
                }
            }
            return InteractionResult.SUCCESS;
        });

        // Click izquierdo en un bloque: mover ahí al NPC seleccionado (no rompe el bloque)
        AttackBlockCallback.EVENT.register((player, level, hand, pos, face) -> {
            var stack = player.getItemInHand(hand);
            if (!stack.is(CONFIG_CUBE)) return InteractionResult.PASS;
            if (level.isClientSide) return InteractionResult.SUCCESS;
            if (canEdit(player) && ConfigCubeItem.mode(stack) == ConfigCubeItem.Mode.COPIAR) {
                paste((ServerLevel) level, player, pos.relative(face));
                return InteractionResult.SUCCESS;
            }
            if (!canEdit(player) || ConfigCubeItem.mode(stack) != ConfigCubeItem.Mode.MOVER) {
                return InteractionResult.SUCCESS;
            }
            UUID selected = SELECTED.get(player.getUUID());
            if (selected == null || !(((ServerLevel) level).getEntity(selected) instanceof TrainerEntity npc)) {
                say(player, "Primero haz click derecho sobre un NPC");
                return InteractionResult.SUCCESS;
            }
            var target = pos.relative(face);
            npc.teleportTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5);
            SELECTED.remove(player.getUUID());
            say(player, "NPC movido");
            return InteractionResult.SUCCESS;
        });
    }
}
