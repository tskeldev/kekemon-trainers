package cl.kekemon.trainers.client;

import cl.kekemon.trainers.KekemonTrainers;
import cl.kekemon.trainers.Network;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class KekemonClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(KekemonTrainers.TRAINER, TrainerRenderer::new);
        ClientPlayNetworking.registerGlobalReceiver(cl.kekemon.trainers.TeamPickNet.Open.TYPE,
                (payload, context) -> context.client().setScreen(new TeamPickScreen(payload)));
        ClientPlayNetworking.registerGlobalReceiver(Network.OpenConfig.TYPE, (payload, context) ->
                context.client().setScreen(new TrainerConfigScreen(payload)));
        ClientPlayNetworking.registerGlobalReceiver(Network.Music.TYPE, (payload, context) -> BattleMusic.play(payload.source()));
        ClientTickEvents.END_CLIENT_TICK.register(BattleMusic::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(BattleMusic::stop));
        ClientPlayNetworking.registerGlobalReceiver(Network.Skin.TYPE, (payload, context) -> Skins.accept(payload));
    }
}
