package ict.minesunshineone.tavern.effect;

import org.bukkit.entity.Player;

/** Bind once; client-controlled entities do not expose their client velocity through server getDeltaMovement. */
public final class MovementNative {
    private MovementNative() { }

    public static void validate() {
        EffectCompatBridge.INSTANCE.validateMovement();
    }

    public static boolean moved(Player player) {
        return EffectCompatBridge.INSTANCE.playerMoved(player);
    }

    public static MovementRules.Motion known(Player player) {
        return EffectCompatBridge.INSTANCE.knownMovement(player);
    }

    public static float power(Player player) {
        return EffectCompatBridge.INSTANCE.jumpPower(player);
    }

    public static void boat(Player player, int id, MovementRules.Motion velocity) {
        EffectCompatBridge.INSTANCE.sendEntityMotion(player, id, velocity);
    }
}
