package cl.kekemon.trainers;

import cl.kekemon.trainers.battle.Battles;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** NPC entrenador: quieto, mira al jugador, no recibe daño ni desaparece. */
public class TrainerEntity extends PathfinderMob {
    public final TrainerConfig config = new TrainerConfig();

    public TrainerEntity(EntityType<? extends TrainerEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.put("Kekemon", config.save());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        config.load(tag.getCompound("Kekemon"));
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && !isRemoved() && config.raid) RaidVisual.update(this);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide) RaidVisual.remove(this);
        super.remove(reason);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer serverPlayer) Battles.challenge(serverPlayer, this);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, 8.0F));
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        // Solo /kill y el vacío pueden afectarlo
        return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && super.hurt(source, amount);
    }

    @Override
    public boolean removeWhenFarAway(double distance) { return false; }

    @Override
    public boolean isPushable() { return false; }

    @Override
    protected void doPush(Entity other) {}
}
