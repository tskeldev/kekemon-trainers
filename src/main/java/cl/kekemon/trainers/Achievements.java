package cl.kekemon.trainers;

import cl.kekemon.trainers.mixin.ServerAdvancementManagerAccessor;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.pokedex.PokedexEntryProgress;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.advancements.TreeNodePositioner;
import net.minecraft.advancements.critereon.ImpossibleTrigger;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Logros del mod: hitos de la Pokédex y los que se crean desde un NPC. Se añaden sin /reload. */
public final class Achievements {
    private record Definition(String title, String description, String icon, boolean announce) {}

    private record Milestone(int count, String title) {}

    private static final List<Milestone> MILESTONES = List.of(
            new Milestone(100, "Se vienen cositas"),
            new Milestone(300, "Pokelocura"),
            new Milestone(600, "Insanidad"),
            new Milestone(900, "¿Qué estoy leyendo?"));

    private static final ResourceLocation ROOT = KekemonTrainers.id("root");
    /** Logros creados desde NPCs; se guardan dentro del mundo. */
    private static final Map<ResourceLocation, Definition> CUSTOM = new LinkedHashMap<>();
    private static int ticks;

    static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            load(server);
            inject(server.getAdvancements());
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> CUSTOM.clear());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> award(handler.getPlayer(), ROOT));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            // Cada 5 segundos: sirve también para quien ya tenía las especies
            if (++ticks % 100 == 0) server.getPlayerList().getPlayers().forEach(Achievements::checkPokedex);
        });
    }

    private static void checkPokedex(ServerPlayer player) {
        long caught = Cobblemon.INSTANCE.getPlayerDataManager().getPokedexData(player).getSpeciesRecords().values()
                .stream().filter(r -> r.getKnowledge() == PokedexEntryProgress.CAUGHT).count();
        award(player, ROOT);
        for (Milestone m : MILESTONES) {
            if (caught >= m.count()) award(player, KekemonTrainers.id("pokedex/" + m.count()));
        }
    }

    private static void award(ServerPlayer player, ResourceLocation id) {
        var holder = player.getServer().getAdvancements().get(id);
        if (holder != null && !player.getAdvancements().getOrStartProgress(holder).isDone()) {
            player.getAdvancements().award(holder, "done");
        }
    }

    /** El mismo título da el mismo logro (por eso las copias de un NPC lo comparten). */
    private static ResourceLocation npcId(String title) {
        return KekemonTrainers.id("npc/" + UUID.nameUUIDFromBytes(title.strip().getBytes(StandardCharsets.UTF_8)));
    }

    public static void awardNpc(ServerPlayer player, TrainerConfig config) {
        if (!config.achievementTitle.isBlank()) award(player, npcId(config.achievementTitle));
    }

    /** Crea o actualiza el logro de un NPC y lo envía a los jugadores conectados. */
    public static void define(MinecraftServer server, TrainerConfig config) {
        if (config.achievementTitle.isBlank()) return;
        Definition definition = new Definition(config.achievementTitle.strip(), config.achievementDescription.strip(),
                config.achievementIcon.strip(), config.achievementAnnounce);
        if (definition.equals(CUSTOM.put(npcId(definition.title()), definition))) return;
        save(server);
        // Se guarda el progreso antes de recargarlo para no perder nada
        server.getPlayerList().getPlayers().forEach(p -> p.getAdvancements().save());
        inject(server.getAdvancements());
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            player.getAdvancements().reload(server.getAdvancements());
            player.getAdvancements().flushDirty(player);
        }
    }

    /** Añade (o reemplaza) los logros del mod dentro del gestor del juego. */
    public static void inject(ServerAdvancementManager manager) {
        var accessor = (ServerAdvancementManagerAccessor) manager;
        Map<ResourceLocation, AdvancementHolder> all = new LinkedHashMap<>(accessor.kekemon$getAdvancements());
        List<AdvancementHolder> mine = new ArrayList<>();

        AdvancementHolder root = Advancement.Builder.advancement()
                .display(icon("cobblemon:poke_ball"), Component.literal("KEKEMON"),
                        Component.literal("Logros del servidor"),
                        ResourceLocation.withDefaultNamespace("textures/gui/advancements/backgrounds/stone.png"),
                        AdvancementType.TASK, false, false, false)
                .addCriterion("done", CriteriaTriggers.IMPOSSIBLE.createCriterion(new ImpossibleTrigger.TriggerInstance()))
                .build(ROOT);
        mine.add(root);

        AdvancementHolder previous = root;
        for (Milestone m : MILESTONES) {
            previous = child(previous, KekemonTrainers.id("pokedex/" + m.count()),
                    new Definition(m.title(), "Captura " + m.count() + " especies distintas", "cobblemon:poke_ball", true),
                    m.count() >= 600 ? AdvancementType.CHALLENGE : AdvancementType.GOAL);
            mine.add(previous);
        }
        CUSTOM.forEach((id, definition) -> mine.add(child(root, id, definition, AdvancementType.TASK)));

        Set<ResourceLocation> old = new java.util.HashSet<>();
        all.keySet().stream().filter(id -> id.getNamespace().equals(KekemonTrainers.MOD_ID)).forEach(old::add);
        accessor.kekemon$getTree().remove(old);
        old.forEach(all::remove);
        mine.forEach(h -> all.put(h.id(), h));
        accessor.kekemon$setAdvancements(all);
        accessor.kekemon$getTree().addAll(mine);
        TreeNodePositioner.run(accessor.kekemon$getTree().get(ROOT));
    }

    private static AdvancementHolder child(AdvancementHolder parent, ResourceLocation id, Definition d,
                                           AdvancementType type) {
        return Advancement.Builder.advancement()
                .parent(parent)
                .display(icon(d.icon()), Component.literal(d.title()), Component.literal(d.description()),
                        null, type, true, d.announce(), false)
                .addCriterion("done", CriteriaTriggers.IMPOSSIBLE.createCriterion(new ImpossibleTrigger.TriggerInstance()))
                .build(id);
    }

    public static boolean validIcon(String id) {
        ResourceLocation parsed = ResourceLocation.tryParse(id.strip());
        return id.isBlank() || parsed != null && BuiltInRegistries.ITEM.containsKey(parsed);
    }

    private static ItemStack icon(String id) {
        ResourceLocation parsed = ResourceLocation.tryParse(id.isBlank() ? "cobblemon:poke_ball" : id);
        var item = parsed == null ? null : BuiltInRegistries.ITEM.getOptional(parsed).orElse(null);
        if (item == null) item = BuiltInRegistries.ITEM.get(ResourceLocation.parse("cobblemon:poke_ball"));
        return new ItemStack(item);
    }

    private static Path file(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("kekemon_logros.nbt");
    }

    private static void load(MinecraftServer server) {
        CUSTOM.clear();
        if (!Files.exists(file(server))) return;
        try {
            CompoundTag all = NbtIo.read(file(server));
            for (String key : all.getAllKeys()) {
                CompoundTag t = all.getCompound(key);
                CUSTOM.put(ResourceLocation.parse(key), new Definition(t.getString("title"), t.getString("description"),
                        t.getString("icon"), t.getBoolean("announce")));
            }
        } catch (IOException e) {
            LoggerFactory.getLogger(KekemonTrainers.MOD_ID).error("No se pudieron leer los logros", e);
        }
    }

    private static void save(MinecraftServer server) {
        CompoundTag all = new CompoundTag();
        CUSTOM.forEach((id, d) -> {
            CompoundTag t = new CompoundTag();
            t.putString("title", d.title());
            t.putString("description", d.description());
            t.putString("icon", d.icon());
            t.putBoolean("announce", d.announce());
            all.put(id.toString(), t);
        });
        try {
            NbtIo.write(all, file(server));
        } catch (IOException e) {
            LoggerFactory.getLogger(KekemonTrainers.MOD_ID).error("No se pudieron guardar los logros", e);
        }
    }
}
