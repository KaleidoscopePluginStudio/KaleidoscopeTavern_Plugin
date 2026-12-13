package ict.minesunshineone.tavern.item.compat;

import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Supplier;
import net.kaleidoscope.lib.compat.ItemCompat;
import net.kaleidoscope.lib.compat.NativeHookInstaller;
import net.kaleidoscope.lib.hook.NativeHookRegistry;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.bytecode.assign.Assigner;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArgument;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/** Native ItemStack consumption and shaker use-tick hooks installed through NativeHookInstaller. */
final class NpcDrinkCompat {
    private static final String ITEM_STACK_TARGET = "net.minecraft.world.item.ItemStack";

    private volatile ClassLoader npcServerLoader;
    private volatile int shakerTickSlot = -1;
    private volatile boolean npcInstalled;

    AutoCloseable installNpcDrinks(
            BiFunction<org.bukkit.entity.LivingEntity, Object, Function<Throwable, org.bukkit.inventory.ItemStack>> onFinish,
            BiPredicate<org.bukkit.entity.LivingEntity, Object> onPortion,
            Supplier<BiConsumer<Player, Object>> onShakerTick) {
        ClassLoader serverLoader = ItemStack.class.getClassLoader();
        int beginSlot = NativeHookInstaller.allocateSlot(serverLoader, TavernItemCompat.KEY_NPC_BEGIN);
        int preserveSlot = NativeHookInstaller.allocateSlot(serverLoader, TavernItemCompat.KEY_NPC_PRESERVE);
        int tickSlot = NativeHookInstaller.allocateSlot(serverLoader, TavernItemCompat.KEY_SHAKER_TICK);
        BiFunction<org.bukkit.entity.LivingEntity, Object, Function<Throwable, Object>> wrappedBegin = (actor, nativeStack) -> {
            Function<Throwable, org.bukkit.inventory.ItemStack> end = onFinish.apply(actor, nativeStack);
            if (end == null) {
                return null;
            }
            return failure -> {
                org.bukkit.inventory.ItemStack replacement = end.apply(failure);
                return replacement == null ? null : ItemCompat.asNMSCopy(replacement);
            };
        };
        BiConsumer<Player, Object> wrappedShakerTick = (player, nativeStack) -> {
            BiConsumer<Player, Object> active = onShakerTick == null ? null : onShakerTick.get();
            if (active != null) {
                active.accept(player, nativeStack);
            }
        };
        NativeHookInstaller.bindSlot(serverLoader, beginSlot, wrappedBegin);
        NativeHookInstaller.bindSlot(serverLoader, preserveSlot, onPortion);
        NativeHookInstaller.bindSlot(serverLoader, tickSlot, wrappedShakerTick);
        NativeHookInstaller.setSlotActive(serverLoader, tickSlot, false);
        NativeHookInstaller.InstalledHook hook;
        try {
            hook = NativeHookInstaller.retransform("npc drinks", Set.of(ITEM_STACK_TARGET),
                    (builder, type, loader, module, domain) -> builder
                            .visit(NativeHookInstaller.adviceForSlot(NpcFinishAdvice.class, beginSlot)
                                    .on(named("finishUsingItem").and(takesArguments(2))))
                            .visit(NativeHookInstaller.adviceForSlot(NpcPortionAdvice.class, preserveSlot)
                                    .on(named("consume").and(takesArguments(2))
                                            .and(takesArgument(0, int.class))
                                            .and(takesArgument(1, named("net.minecraft.world.entity.LivingEntity")))))
                            .visit(NativeHookInstaller.adviceForSlot(ShakerTickAdvice.class, tickSlot)
                                    .on(named("onUseTick").and(takesArguments(3)))));
        } catch (Throwable error) {
            NativeHookInstaller.unbindSlot(serverLoader, beginSlot, wrappedBegin);
            NativeHookInstaller.unbindSlot(serverLoader, preserveSlot, onPortion);
            NativeHookInstaller.unbindSlot(serverLoader, tickSlot, wrappedShakerTick);
            throw error;
        }
        this.npcServerLoader = serverLoader;
        this.shakerTickSlot = tickSlot;
        this.npcInstalled = true;
        return () -> {
            this.npcInstalled = false;
            NativeHookInstaller.setSlotActive(serverLoader, tickSlot, false);
            NativeHookInstaller.unbindSlot(serverLoader, beginSlot, wrappedBegin);
            NativeHookInstaller.unbindSlot(serverLoader, preserveSlot, onPortion);
            NativeHookInstaller.unbindSlot(serverLoader, tickSlot, wrappedShakerTick);
            hook.close();
        };
    }

    void setShakerTickActive(boolean active) {
        ClassLoader loader = this.npcServerLoader;
        int slot = this.shakerTickSlot;
        if (this.npcInstalled && loader != null && slot >= 0) {
            NativeHookInstaller.setSlotActive(loader, slot, active);
        }
    }

    static int activeHand(org.bukkit.entity.LivingEntity actor, Object nmsStack) {
        LivingEntity raw = (LivingEntity) BukkitAdaptor.adapt(actor).minecraftEntity();
        if (raw.getItemInHand(InteractionHand.MAIN_HAND) == nmsStack) {
            return 1;
        }
        if (raw.getItemInHand(InteractionHand.OFF_HAND) == nmsStack) {
            return 2;
        }
        return 0;
    }

    static Object handStack(org.bukkit.entity.LivingEntity actor, int hand) {
        LivingEntity raw = (LivingEntity) BukkitAdaptor.adapt(actor).minecraftEntity();
        if (hand == 1) {
            return raw.getItemInHand(InteractionHand.MAIN_HAND);
        }
        if (hand == 2) {
            return raw.getItemInHand(InteractionHand.OFF_HAND);
        }
        return null;
    }

    static boolean isConsumeCallerPortion() {
        return StackWalker.getInstance().walk(frames -> {
            var iterator = frames.iterator();
            while (iterator.hasNext()) {
                var frame = iterator.next();
                if (ITEM_STACK_TARGET.equals(frame.getClassName())
                        && "consume".equals(frame.getMethodName())) {
                    if (!iterator.hasNext()) {
                        return false;
                    }
                    var caller = iterator.next();
                    if (VersionHelper.isOrAbove1_21_2) {
                        return "net.minecraft.world.item.component.Consumable".equals(caller.getClassName())
                                && "onConsume".equals(caller.getMethodName());
                    }
                    String cls = caller.getClassName();
                    return "finishUsingItem".equals(caller.getMethodName())
                            && ("net.minecraft.world.item.Item".equals(cls)
                            || "net.minecraft.world.item.PotionItem".equals(cls)
                            || "net.minecraft.world.item.HoneyBottleItem".equals(cls));
                }
            }
            return false;
        });
    }

    public static final class NpcFinishAdvice {
        @Advice.OnMethodEnter
        @SuppressWarnings({"rawtypes", "unchecked"})
        public static Function enter(@Advice.This Object stack,
                                     @Advice.Argument(1) Object nativeActor,
                                     @NativeHookInstaller.HookSlot int slot) {
            if ((NativeHookRegistry.activeMask & (1L << slot)) == 0L || nativeActor == null
                    || nativeActor instanceof net.minecraft.world.entity.player.Player) {
                return null;
            }
            Entity value = ((net.minecraft.world.entity.Entity) nativeActor).getBukkitEntity();
            if (!(value instanceof org.bukkit.entity.LivingEntity actor)) {
                return null;
            }
            Object callback = NativeHookRegistry.getSlot(slot);
            if (!(callback instanceof BiFunction begin)) {
                return null;
            }
            return (Function) begin.apply(actor, stack);
        }

        @Advice.OnMethodExit(onThrowable = Throwable.class)
        @SuppressWarnings({"rawtypes", "unchecked"})
        public static void exit(@Advice.Enter Function end,
                                @Advice.Thrown Throwable failure,
                                @Advice.Return(readOnly = false, typing = Assigner.Typing.DYNAMIC) Object result) {
            if (end == null) {
                return;
            }
            Object replacement = end.apply(failure);
            if (failure == null && replacement != null) {
                result = replacement;
            }
        }
    }

    public static final class NpcPortionAdvice {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        @SuppressWarnings({"rawtypes", "unchecked"})
        public static boolean enter(@Advice.This Object stack,
                                    @Advice.Argument(0) int count,
                                    @Advice.Argument(1) Object nativeActor,
                                    @NativeHookInstaller.HookSlot int slot) {
            if (count != 1 || (NativeHookRegistry.activeMask & (1L << slot)) == 0L || nativeActor == null
                    || nativeActor instanceof net.minecraft.world.entity.player.Player) {
                return false;
            }
            Entity value = ((net.minecraft.world.entity.Entity) nativeActor).getBukkitEntity();
            if (!(value instanceof org.bukkit.entity.LivingEntity actor)) {
                return false;
            }
            Object callback = NativeHookRegistry.getSlot(slot);
            return callback instanceof BiPredicate predicate && predicate.test(actor, stack);
        }
    }

    public static final class ShakerTickAdvice {
        @Advice.OnMethodEnter
        @SuppressWarnings({"rawtypes", "unchecked"})
        public static void enter(@Advice.This Object stack,
                                 @Advice.Argument(1) Object nativeActor,
                                 @NativeHookInstaller.HookSlot int slot) {
            if ((NativeHookRegistry.activeMask & (1L << slot)) == 0L || nativeActor == null) {
                return;
            }
            Object callback = NativeHookRegistry.getSlot(slot);
            if (!(callback instanceof BiConsumer tick)) {
                return;
            }
            Entity actor = ((net.minecraft.world.entity.Entity) nativeActor).getBukkitEntity();
            if (actor instanceof Player player) {
                tick.accept(player, stack);
            }
        }
    }
}
