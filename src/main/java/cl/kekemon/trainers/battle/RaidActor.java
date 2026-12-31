package cl.kekemon.trainers.battle;

import cl.kekemon.trainers.TrainerEntity;
import com.cobblemon.mod.common.api.battles.model.ai.BattleAI;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;

import java.util.List;

/** Boss de raid: ligado al NPC para que su Pokémon salga al mundo, en el lugar del NPC. */
public class RaidActor extends TrainerActor {
    public RaidActor(TrainerEntity npc, List<BattlePokemon> team, BattleAI ai) {
        super(npc, team, ai);
    }
}
