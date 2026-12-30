package cl.kekemon.trainers.battle;

import cl.kekemon.trainers.TrainerEntity;
import com.cobblemon.mod.common.api.battles.model.actor.EntityBackedBattleActor;
import com.cobblemon.mod.common.api.battles.model.ai.BattleAI;
import com.cobblemon.mod.common.battles.actor.TrainerBattleActor;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Actor ligado al NPC, para que sus Pokémon salgan a su lado en el mundo. */
public class TrainerActor extends TrainerBattleActor implements EntityBackedBattleActor<TrainerEntity> {
    private final TrainerEntity npc;
    private final Vec3 position;

    public TrainerActor(TrainerEntity npc, List<BattlePokemon> team, BattleAI ai) {
        super(npc.getName().getString(), npc.getUUID(), team, ai);
        this.npc = npc;
        this.position = npc.position();
    }

    @Override
    public TrainerEntity getEntity() { return npc; }

    @Override
    public Vec3 getInitialPos() { return position; }
}
