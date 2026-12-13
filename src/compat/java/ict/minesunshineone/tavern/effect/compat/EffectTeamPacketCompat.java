package ict.minesunshineone.tavern.effect.compat;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Optional;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

/** Multi-version (1.21.1-26.3) ClientboundSetPlayerTeamPacket helpers for GoldTeams. */
final class EffectTeamPacketCompat {
    private static final Constructor<ClientboundSetPlayerTeamPacket> COPY;
    private static final Field MODE;
    private static final Method SET_COLOR;
    private static final Object YELLOW_ARG;

    static {
        try {
            COPY = ClientboundSetPlayerTeamPacket.class.getDeclaredConstructor(
                    String.class, int.class, Optional.class, Collection.class);
            COPY.setAccessible(true);
            MODE = ClientboundSetPlayerTeamPacket.class.getDeclaredField("method");
            MODE.setAccessible(true);

            Method setColor;
            Object yellowArg;
            try {
                Class<?> teamColorClass = Class.forName("net.minecraft.world.scores.TeamColor");
                Object yellow = teamColorClass.getField("YELLOW").get(null);
                setColor = PlayerTeam.class.getMethod("setColor", Optional.class);
                yellowArg = Optional.of(yellow);
            } catch (ClassNotFoundException | NoSuchMethodException legacy) {
                Class<?> chatFormattingClass = Class.forName("net.minecraft.ChatFormatting");
                Object yellow = chatFormattingClass.getField("YELLOW").get(null);
                setColor = PlayerTeam.class.getMethod("setColor", chatFormattingClass);
                yellowArg = yellow;
            }
            SET_COLOR = setColor;
            YELLOW_ARG = yellowArg;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot initialize GoldTeams native bindings", error);
        }
    }

    private EffectTeamPacketCompat() { }

    static boolean isTeamPacket(Object packet) {
        return packet instanceof ClientboundSetPlayerTeamPacket;
    }

    static String teamPacketName(Object packet) {
        return ((ClientboundSetPlayerTeamPacket) packet).getName();
    }

    static int teamPacketMode(Object packet) {
        try {
            return MODE.getInt(packet);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    static Collection<String> teamPacketPlayers(Object packet) {
        return ((ClientboundSetPlayerTeamPacket) packet).getPlayers();
    }

    static Object teamPacketParameters(Object packet) {
        return ((ClientboundSetPlayerTeamPacket) packet).getParameters();
    }

    static Object copyTeamPacket(String team, int mode, Object parameters, Collection<String> players) {
        try {
            return COPY.newInstance(team, mode, parameters, players);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    static Object createYellowTeamParameters(String name) {
        try {
            PlayerTeam team = new PlayerTeam(new Scoreboard(), name);
            SET_COLOR.invoke(team, YELLOW_ARG);
            return ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(team, true).getParameters();
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }
}
