package ict.minesunshineone.tavern.effect;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Owned by one connection's event loop; preserve upstream membership while borrowing the entry for yellow glow. */
public final class GoldTeams {
    private static final int MAX_UPSTREAM = 4096;
    private final String name = "ictlq_" + UUID.randomUUID().toString().substring(0, 8);
    private final Map<String, String> upstream = new HashMap<>();
    private final Set<String> owned = new HashSet<>();
    private boolean created;
    private Object parameters;

    public GoldTeams() { }

    public static boolean packet(Object packet) {
        return EffectCompatBridge.INSTANCE.isTeamPacket(packet);
    }

    public void seed(String entry, String team) {
        if (team != null && !team.isEmpty() && (upstream.size() < MAX_UPSTREAM || upstream.containsKey(entry))) {
            upstream.putIfAbsent(entry, team);
        }
    }

    public Object filter(Object packet) {
        if (!EffectCompatBridge.INSTANCE.isTeamPacket(packet)) return packet;
        String team = EffectCompatBridge.INSTANCE.teamPacketName(packet);
        int mode = EffectCompatBridge.INSTANCE.teamPacketMode(packet);
        Collection<String> players = EffectCompatBridge.INSTANCE.teamPacketPlayers(packet);
        List<String> filtered = observe(mode, team, players, upstream, owned);
        return filtered == null ? packet : EffectCompatBridge.INSTANCE.copyTeamPacket(
                team, mode, EffectCompatBridge.INSTANCE.teamPacketParameters(packet), filtered);
    }

    static List<String> observe(int mode, String team, Collection<String> players, Map<String, String> upstream, Set<String> owned) {
        if (mode == 0 || mode == 3) {
            for (String entry : players) {
                if (upstream.size() < MAX_UPSTREAM || upstream.containsKey(entry)) {
                    upstream.put(entry, team);
                }
            }
        } else if (mode == 4) {
            for (String entry : players) upstream.remove(entry, team);
        } else if (mode == 1) {
            upstream.values().removeIf(team::equals);
        }
        if ((mode == 0 || mode == 3 || mode == 4) && players.stream().anyMatch(owned::contains))
            return players.stream().filter(entry -> !owned.contains(entry)).toList();
        return null;
    }

    public void apply(String entry, boolean active, Consumer<Object> send) {
        if (active) {
            if (!owned.add(entry)) return;
            if (!created) create(send);
            else send.accept(EffectCompatBridge.INSTANCE.copyTeamPacket(name, 3, Optional.empty(), List.of(entry)));
        } else if (owned.remove(entry)) {
            if (created) {
                if (owned.isEmpty()) {
                    send.accept(EffectCompatBridge.INSTANCE.copyTeamPacket(name, 1, Optional.empty(), List.of()));
                    created = false;
                } else {
                    send.accept(EffectCompatBridge.INSTANCE.copyTeamPacket(name, 4, Optional.empty(), List.of(entry)));
                }
            }
            restore(List.of(entry), send);
        }
    }

    private void create(Consumer<Object> send) {
        if (parameters == null) {
            parameters = EffectCompatBridge.INSTANCE.createYellowTeamParameters(name);
        }
        send.accept(EffectCompatBridge.INSTANCE.copyTeamPacket(name, 0, parameters, List.copyOf(owned)));
        created = true;
    }

    private void restore(Collection<String> entries, Consumer<Object> send) {
        Map<String, List<String>> groups = new HashMap<>();
        for (String entry : entries) {
            String team = upstream.get(entry);
            if (team != null && !team.isEmpty()) groups.computeIfAbsent(team, key -> new ArrayList<>()).add(entry);
        }
        groups.forEach((team, members) -> send.accept(EffectCompatBridge.INSTANCE.copyTeamPacket(team, 3, Optional.empty(), members)));
    }

    public boolean clear(Consumer<Object> send) {
        boolean any = created || !owned.isEmpty();
        if (created) send.accept(EffectCompatBridge.INSTANCE.copyTeamPacket(name, 1, Optional.empty(), List.of()));
        restore(owned, send);
        owned.clear();
        created = false;
        return any;
    }

    public void resume(Consumer<Object> send) { clear(send); }
}
