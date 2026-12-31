package cl.kekemon.trainers.battle;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Invitaciones pendientes: se puede tener varias y la última es la que se usa por defecto. */
final class Invites<T> {
    record Invite<T>(UUID from, T data, long expires) {}

    private static final long DURATION = 60_000;
    private final Map<UUID, LinkedHashMap<UUID, Invite<T>>> pending = new HashMap<>();

    void add(UUID to, UUID from, T data) {
        var mine = pending.computeIfAbsent(to, id -> new LinkedHashMap<>());
        mine.remove(from);
        mine.put(from, new Invite<>(from, data, System.currentTimeMillis() + DURATION));
    }

    /** Saca la invitación de ese jugador, o la más reciente si from es null. Devuelve null si no hay. */
    Invite<T> take(UUID to, UUID from) {
        var mine = pending.get(to);
        if (mine == null) return null;
        mine.values().removeIf(i -> i.expires() < System.currentTimeMillis());
        UUID key = from;
        if (key == null) {
            for (UUID id : mine.keySet()) key = id;
        }
        return key == null ? null : mine.remove(key);
    }

    void clear() {
        pending.clear();
    }
}
