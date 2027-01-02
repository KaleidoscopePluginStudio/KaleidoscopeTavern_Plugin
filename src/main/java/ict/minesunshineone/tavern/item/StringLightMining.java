package ict.minesunshineone.tavern.item;

import net.kaleidoscope.lib.compat.PacketTransport;
import ict.minesunshineone.tavern.block.entity.StringLightsController;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import ict.minesunshineone.tavern.recipe.StringLightRules;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.api.event.FurnitureBreakEvent;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.context.ContextHolder;
import net.momirealms.craftengine.core.plugin.context.EventTrigger;
import net.momirealms.craftengine.core.plugin.context.PlayerOptionalContext;
import net.momirealms.craftengine.core.plugin.context.function.Function;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.plugin.network.ConnectionState;
import net.momirealms.craftengine.core.util.Cancellable;
import net.momirealms.craftengine.core.util.ItemUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageAbortEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/** A private client block handoff; actual damage, tools, events and drops remain in CE/native mining. */
public final class StringLightMining implements Listener, AutoCloseable {
    private static final String HANDLER = "ict_light_mining";

    private record Resources(Object dry, Object wet) { }
    private record Visuals(Object vanilla, Object custom) {
        Object forClient(boolean enabled) { return enabled ? custom : vanilla; }
    }
    private record BreakCall(Player player, Furniture furniture, boolean drops) {
        boolean matches(Player actor, Furniture target) { return player == actor && furniture == target; }
    }
    private record WriteOutcome(Object packet, boolean suppress, boolean appendProxy) {
        static WriteOutcome pass(Object packet) { return new WriteOutcome(packet, false, false); }
        static WriteOutcome suppressed() { return new WriteOutcome(null, true, false); }
        static WriteOutcome append(Object packet) { return new WriteOutcome(packet, false, true); }
    }

    private final ThreadLocal<BreakCall> nativeBreak = new ThreadLocal<>();
    private final Map<UUID, FurnitureBreakEvent> approvals = new ConcurrentHashMap<>();

    private final class Viewer {
        final Player player;
        final BukkitServerPlayer user;
        final Channel channel;
        final ChannelOutboundHandlerAdapter handler;
        volatile ChannelHandlerContext context;
        volatile Use use;
        volatile boolean disposed;

        Viewer(Player player) {
            this.player = player;
            this.user = BukkitAdaptor.adapt(player);
            this.channel = this.user.nettyChannel();
            this.handler = new ChannelOutboundHandlerAdapter() {
                @Override
                public void handlerAdded(ChannelHandlerContext context) {
                    Viewer.this.context = context;
                }

                @Override
                public void handlerRemoved(ChannelHandlerContext context) {
                    finishWire(Viewer.this, use, context, true);
                    Viewer.this.context = null;
                }

                @Override
                public void write(ChannelHandlerContext context, Object packet, ChannelPromise promise) throws Exception {
                    Use current = use;
                    WriteOutcome outcome;
                    try {
                        outcome = current == null
                                ? WriteOutcome.pass(packet)
                                : handleOutbound(Viewer.this, current, context, packet);
                    } catch (RuntimeException | LinkageError error) {
                        report(error);
                        finishWire(Viewer.this, current, context, true);
                        outcome = WriteOutcome.pass(packet);
                    }
                    if (outcome.suppress()) {
                        promise.trySuccess();
                        return;
                    }
                    super.write(context, outcome.packet(), promise);
                    if (current == null || use != current || current.ended) return;
                    if (outcome.appendProxy()) {
                        // A section can expose the real lamp before we put the proxy back.
                        context.write(packets.update(current.nativePos, current.proxy));
                        refreshLight(current, false);
                    } else if (outcome.packet() != packet && !current.singleRefreshed) {
                        // Subsequent single replacements only repeat the identical proxy.
                        current.singleRefreshed = true;
                        refreshLight(current, false);
                    }
                }
            };
        }
    }

    private final class Use {
        final Viewer viewer;
        final BukkitFurniture furniture;
        final StringLightsController controller;
        final World world;
        final Location anchor;
        final BlockPos point;
        final Object nativePos, rawState, proxy, initialLight;
        final long generation, activation;
        final LightMiningState state;
        final Object placement;
        final boolean dropAllowed, clientBlocks;
        final int rawId;
        volatile Visuals baseline;
        volatile boolean ended, targetAlive = true, wireStarted, wireFinished;
        volatile ScheduledTask task;
        boolean singleRefreshed; // channel loop only
        volatile boolean proxyLightPending;

        Use(Viewer viewer, BukkitFurniture furniture, StringLightsController controller, ImmutableBlockState block, Resources resources, boolean dropAllowed) {
            this.dropAllowed = dropAllowed;
            this.clientBlocks = viewer.user.clientCustomBlockEnabled();
            this.viewer = viewer;
            this.furniture = furniture;
            this.controller = controller;
            this.placement = furniture.placement();
            this.anchor = controller.anchor();
            this.world = this.anchor.getWorld();
            this.point = new BlockPos(this.anchor.getBlockX(), this.anchor.getBlockY(), this.anchor.getBlockZ());
            this.nativePos = LocationUtils.toBlockPos(this.point);
            this.rawState = block.customBlockState().minecraftState();
            this.rawId = BlockStateUtils.blockStateToId(this.rawState);
            this.baseline = visual(this.rawState);
            this.proxy = block.<Boolean>get(block.getProperty("waterlogged")) ? resources.wet : resources.dry;
            this.initialLight = packets.lighting(this.anchor);
            this.generation = plugin.contentGeneration();
            this.activation = plugin.activation();
            this.state = new LightMiningState(this.world.getGameTime(), viewer.player.getPing());
        }
    }

    private final KaleidoscopeTavernPlugin plugin;
    private final LightMiningPackets packets = new LightMiningPackets();
    private final MethodHandle target;
    private final Map<UUID, Viewer> viewers = new ConcurrentHashMap<>();
    private final ThreadLocal<Consumer<Object>> hitboxSink = new ThreadLocal<>();
    private final net.momirealms.craftengine.core.entity.player.Player hitboxEmitter;
    private final AtomicBoolean reported = new AtomicBoolean();
    private volatile Resources resources;
    private volatile boolean closed;

    public StringLightMining(KaleidoscopeTavernPlugin plugin) {
        this.plugin = plugin;
        try {
            var lookup = MethodHandles.lookup();
            var at = BukkitServerPlayer.class.getDeclaredField("destroyPos");
            at.setAccessible(true);
            this.target = lookup.unreflectGetter(at).asType(MethodType.methodType(Object.class, Object.class));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("CE mining state API changed", error);
        }
        var playerType = net.momirealms.craftengine.core.entity.player.Player.class;
        this.hitboxEmitter = (net.momirealms.craftengine.core.entity.player.Player) Proxy.newProxyInstance(
                playerType.getClassLoader(),
                new Class<?>[]{playerType},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if (name.equals("sendPacket")) {
                        Consumer<Object> sink = this.hitboxSink.get();
                        if (sink != null) this.packets.emit(args[0], sink);
                        return null;
                    }
                    if (name.equals("sendPackets")) {
                        Consumer<Object> sink = this.hitboxSink.get();
                        if (sink != null) {
                            for (Object packet : (List<?>) args[0]) {
                                this.packets.emit(packet, sink);
                            }
                        }
                        return null;
                    }
                    if (name.equals("isBedrockPlayer")) {
                        return false;
                    }
                    throw new UnsupportedOperationException("Lamp hitbox emitted unexpected callback " + name);
                });
        LightMiningFunction.register();
        LightMiningFunction.bind((player, furniture, afterBreak) -> !plugin.isEnabled() || function(player, furniture, afterBreak));
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    private WriteOutcome handleOutbound(Viewer viewer, Use current, ChannelHandlerContext context, Object packet) {
        if (!playing(viewer) || packets.isRespawnOrConfiguration(packet)) {
            finishWire(viewer, current, context, false);
            return WriteOutcome.pass(packet);
        }
        if (current.clientBlocks != viewer.user.clientCustomBlockEnabled()) {
            finishWire(viewer, current, context, true);
            return WriteOutcome.pass(packet);
        }
        if (packet instanceof ByteBuf buffer) {
            return handleRawBuffer(viewer, current, context, buffer);
        }
        return handleDecodedPacket(viewer, current, context, packet);
    }

    private WriteOutcome handleRawBuffer(Viewer viewer, Use current, ChannelHandlerContext context, ByteBuf buffer) {
        var signal = packets.raw(buffer, current.point, current.rawId, current.furniture);
        if (current.ended && (signal == LightMiningPackets.Raw.REPLACE || signal == LightMiningPackets.Raw.APPEND)) {
            finishWire(viewer, current, context, true);
            return WriteOutcome.pass(buffer);
        }
        if (current.ended && signal == LightMiningPackets.Raw.HIDE) {
            return WriteOutcome.pass(buffer);
        }
        return switch (signal) {
            case HIDE -> {
                buffer.release();
                yield WriteOutcome.suppressed();
            }
            case REPLACE -> {
                buffer.release();
                yield WriteOutcome.pass(packets.update(current.nativePos, current.proxy));
            }
            case APPEND -> WriteOutcome.append(buffer);
            case RESTORE -> {
                finishWire(viewer, current, context, true);
                yield WriteOutcome.pass(buffer);
            }
            case REMOVED -> {
                current.targetAlive = false;
                finishWire(viewer, current, context, false);
                yield WriteOutcome.pass(buffer);
            }
            case LEAVE -> {
                finishWire(viewer, current, context, false);
                yield WriteOutcome.pass(buffer);
            }
            case PASS -> WriteOutcome.pass(buffer);
        };
    }

    private WriteOutcome handleDecodedPacket(Viewer viewer, Use current, ChannelHandlerContext context, Object packet) {
        if (packets.sameChunk(packet, current.point)) {
            finishWire(viewer, current, context, !packets.isForgotten(packet));
            return WriteOutcome.pass(packet);
        }
        if (packets.isRemoved(packet) && packets.removes(packet, current.furniture.metaDataEntityId)) {
            current.targetAlive = false;
            finishWire(viewer, current, context, false);
            return WriteOutcome.pass(packet);
        }
        if (!current.ended && packets.isSpawn(packet) && current.furniture.hitboxByEntityId(packets.spawnId(packet)) != null) {
            return WriteOutcome.suppressed();
        }
        if (packets.isBlockUpdate(packet) && current.nativePos.equals(packets.position(packet))) {
            Object raw = packets.state(packet);
            if (raw != current.proxy) {
                current.baseline = visual(raw);
            }
            return WriteOutcome.pass(current.ended ? packet : packets.update(current.nativePos, current.proxy));
        }
        if (packets.isSectionUpdate(packet)) {
            Object raw = packets.sectionState(packet, current.point);
            if (raw != null) {
                if (raw != current.proxy) {
                    current.baseline = visual(raw);
                }
                return current.ended ? WriteOutcome.pass(packet) : WriteOutcome.append(packet);
            }
        }
        return WriteOutcome.pass(packet);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void reload(CraftEngineReloadEvent event) {
        suspend();
        if (closed) {
            return;
        }
        var dry = CraftEngineBlocks.byId(Key.of("kaleidoscope_tavern:light_mining_proxy_dry"));
        var wet = CraftEngineBlocks.byId(Key.of("kaleidoscope_tavern:light_mining_proxy_wet"));
        if (dry == null || wet == null) {
            return;
        }
        for (int i = 0; i < 10; i++) {
            if (CraftEngineItems.byId(Key.of("show:kaleidoscope_tavern/light_break/" + i)) == null) {
                return;
            }
        }
        resources = new Resources(
                dry.defaultState().customBlockState().minecraftState(),
                wet.defaultState().customBlockState().minecraftState());
    }

    public boolean ready() { return !closed && resources != null && plugin.lightShapesReady(); }

    public boolean function(Player player, Furniture value, boolean afterBreak) {
        var active = nativeBreak.get();
        if (active != null && active.matches(player, value)) {
            return false;
        }
        FurnitureBreakEvent approved = afterBreak ? approvals.remove(player.getUniqueId()) : null;
        if (!afterBreak || (approved != null && approved.player() == player && approved.furniture() == value)) {
            begin(player, value, approved);
        }
        return true;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void remember(FurnitureBreakEvent event) {
        if (event.furniture().controller.get(StringLightsController.class, 0) == null) {
            return;
        }
        var active = nativeBreak.get();
        if (active != null && active.matches(event.player(), event.furniture())) {
            return;
        }
        var id = event.player().getUniqueId();
        approvals.put(id, event);
        if (!SafeScheduler.runEntity(plugin, event.player(), () -> approvals.remove(id, event), () -> approvals.remove(id, event))) {
            approvals.remove(id, event);
        }
    }

    private boolean begin(Player player, Furniture value, FurnitureBreakEvent approved) {
        Resources definitions = resources;
        if (definitions == null || !ready() || !Bukkit.isOwnedByCurrentRegion(player)
                || player.getGameMode() == GameMode.SPECTATOR || CraftEngine.instance().isReloading()
                || !(value instanceof BukkitFurniture furniture)) {
            return false;
        }
        var controller = furniture.controller.get(StringLightsController.class, 0);
        if (controller == null || !controller.owned() || !furniture.isValid()) {
            return false;
        }
        Location anchor = controller.anchor();
        if (player.getWorld() != anchor.getWorld() || !LightWaterInteraction.permitted(player, anchor)
                || !BukkitCraftEngine.instance().antiGriefProvider().test(player, Flag.BREAK, anchor)) {
            return false;
        }
        var state = CraftEngineBlocks.getCustomBlockState(anchor.getBlock());
        if (state == null || !StringLightRules.light(state.owner().value().id().asString())) {
            return false;
        }
        var user = BukkitAdaptor.adapt(player);
        if (!user.canInteractPoint(new Vec3d(anchor.getBlockX() + .5, anchor.getBlockY() + .5, anchor.getBlockZ() + .5), 1)) {
            return false;
        }
        if (player.getGameMode() == GameMode.CREATIVE
                || user.getDestroyProgress(state.customBlockState().minecraftState(), new BlockPos(anchor.getBlockX(), anchor.getBlockY(), anchor.getBlockZ())) >= 1) {
            var previous = nativeBreak.get();
            if (approved != null) {
                nativeBreak.set(new BreakCall(player, furniture, approved.dropItems()));
            }
            try {
                return player.breakBlock(anchor.getBlock());
            } finally {
                if (previous == null) {
                    nativeBreak.remove();
                } else {
                    nativeBreak.set(previous);
                }
            }
        }
        if (user.isFakePlayer() || user.nettyChannel() == null) {
            return false;
        }
        // shortcut: this carrier has a full-cell client outline during mining; an exact outline needs a different client path.
        var viewer = viewer(player);
        if (viewer.disposed || definitions != resources || !playing(viewer) || !ready()) {
            return false;
        }
        endOwner(viewer.use, true);
        user.stopMiningBlock();
        Use use = new Use(viewer, furniture, controller, state, definitions, approved == null || approved.dropItems());
        viewer.use = use;
        if (!execute(viewer, () -> attachWire(viewer, use, definitions, user))) {
            endOwner(use, true);
            return false;
        }
        use.task = player.getScheduler().runAtFixedRate(plugin, task -> tick(use), () -> retired(use), 1, 1);
        if (use.task == null) {
            retired(use);
            return false;
        }
        return true;
    }

    private void attachWire(Viewer viewer, Use use, Resources definitions, BukkitServerPlayer user) {
        if (closed || viewer.disposed || viewer.use != use || use.ended
                || definitions != resources || use.clientBlocks != user.clientCustomBlockEnabled() || !playing(viewer)) {
            use.ended = true;
            return;
        }
        ChannelPipeline pipeline = viewer.channel.pipeline();
        try {
            if (pipeline.get(HANDLER) == null && pipeline.context("encoder") != null) {
                pipeline.addAfter("encoder", HANDLER, viewer.handler);
            }
            if (viewer.context == null || pipeline.get(HANDLER) != viewer.handler) {
                use.ended = true;
                report(new IllegalStateException("Cannot locate CE play encoder"));
                return;
            }
            use.wireStarted = true;
            hitboxes(use, false, viewer.context::write);
            viewer.context.write(packets.update(use.nativePos, use.proxy));
            viewer.context.write(use.initialLight);
            viewer.context.flush();
        } catch (RuntimeException | LinkageError error) {
            report(error);
            finishWire(viewer, use, viewer.context, true);
        }
    }

    private boolean isSessionValid(Use use) {
        var player = use.viewer.player;
        if (closed || !plugin.isEnabled() || !playing(use.viewer) || use.clientBlocks != use.viewer.user.clientCustomBlockEnabled()) {
            return false;
        }
        if (!player.isOnline() || !Bukkit.isOwnedByCurrentRegion(player) || player.getWorld() != use.world) {
            return false;
        }
        if (plugin.contentGeneration() != use.generation || plugin.activation() != use.activation || CraftEngine.instance().isReloading()) {
            return false;
        }
        if (!use.controller.owned() || !use.furniture.isValid() || use.furniture.placement() != use.placement || !use.controller.anchor().equals(use.anchor)) {
            return false;
        }
        return use.world.isChunkLoaded(use.point.x() >> 4, use.point.z() >> 4);
    }

    private boolean canBreakLight(Player player, Location anchor, StringLightsController controller, BukkitFurniture furniture) {
        if (closed || !plugin.isEnabled() || CraftEngine.instance().isReloading()) {
            return false;
        }
        if (!controller.owned() || !furniture.isValid() || !controller.anchor().equals(anchor)) {
            return false;
        }
        return Bukkit.isOwnedByCurrentRegion(player) && player.getWorld() == anchor.getWorld();
    }

    private void tick(Use use) {
        try {
            if (use.ended) {
                endOwner(use, true);
                return;
            }
            boolean valid = isSessionValid(use);
            if (valid) {
                var state = CraftEngineBlocks.getCustomBlockState(use.anchor.getBlock());
                valid = state != null
                        && state.customBlockState().minecraftState() == use.rawState
                        && use.viewer.user.canInteractPoint(new Vec3d(use.point.x() + .5, use.point.y() + .5, use.point.z() + .5), 1);
                use.targetAlive = state != null && StringLightRules.light(state.owner().value().id().asString());
            }
            if (!valid) {
                endOwner(use, true);
                return;
            }
            Object at = target.invokeExact((Object) use.viewer.user);
            boolean mining = use.viewer.user.isMiningBlock();
            if (!use.state.observe(use.world.getGameTime(), valid, mining, use.point.equals(at))) {
                endOwner(use, true);
            }
        } catch (Throwable error) {
            report(error);
            endOwner(use, true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void damage(BlockDamageEvent event) {
        var use = current(event.getPlayer(), event.getBlock());
        if (use != null) {
            if (event.isCancelled()) {
                endOwner(use, true);
            } else {
                use.state.acknowledge();
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void swing(PlayerAnimationEvent event) {
        if (viewers.isEmpty()) {
            return;
        }
        var viewer = viewers.get(event.getPlayer().getUniqueId());
        var use = viewer == null ? null : viewer.use;
        if (use != null) {
            use.state.swing(use.world.getGameTime());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void nativeBreaking(BlockBreakEvent event) {
        if (!StringLightsController.hasAnchors()) {
            return;
        }
        var block = event.getBlock();
        var controller = StringLightsController.at(block);
        if (controller == null) {
            return;
        }
        var anchor = block.getLocation();
        var player = event.getPlayer();
        var furniture = (BukkitFurniture) controller.furniture();
        if (!canBreakLight(player, anchor, controller, furniture)) {
            event.setCancelled(true);
            return;
        }
        if (!ready()) {
            return;
        }
        var use = current(player, anchor);
        if (use != null && !use.dropAllowed) {
            event.setDropItems(false);
        }
        var approved = nativeBreak.get();
        if (approved != null && approved.matches(player, furniture)) {
            event.setDropItems(event.isDropItems() && approved.drops);
            return;
        }
        var before = CraftEngineBlocks.getCustomBlockState(event.getBlock());
        var call = new BreakCall(player, furniture, event.isDropItems());
        nativeBreak.set(call);
        try {
            var forwarded = new FurnitureBreakEvent(player, furniture);
            forwarded.setDropItems(event.isDropItems());
            if (forwarded.callEvent()) {
                var user = BukkitAdaptor.adapt(player);
                var hand = user.getItemInHand(InteractionHand.MAIN_HAND);
                Function.execute(PlayerOptionalContext.of(user, ContextHolder.builder()
                        .withParameter(DirectContextParameters.PLAYER, user)
                        .withParameter(DirectContextParameters.FURNITURE, furniture)
                        .withParameter(DirectContextParameters.HAND, InteractionHand.MAIN_HAND)
                        .withOptionalParameter(DirectContextParameters.ITEM_IN_HAND, ItemUtils.emptyToNull(hand))
                        .withParameter(DirectContextParameters.POSITION, furniture.position())
                        .withParameter(DirectContextParameters.EVENT, Cancellable.of(forwarded::isCancelled, forwarded::setCancelled))
                        .build()), furniture.config.eventFunctions(EventTrigger.FURNITURE_BREAK));
            }
            if (forwarded.isCancelled() || !canBreakLight(player, anchor, controller, furniture)
                    || CraftEngineBlocks.getCustomBlockState(event.getBlock()) != before) {
                event.setCancelled(true);
            }
            event.setDropItems(event.isDropItems() && forwarded.dropItems());
        } catch (RuntimeException | LinkageError error) {
            event.setCancelled(true);
            throw error;
        } finally {
            if (approved == null) {
                nativeBreak.remove();
            } else {
                nativeBreak.set(approved);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void abort(BlockDamageAbortEvent event) {
        var use = current(event.getPlayer(), event.getBlock());
        if (use != null) {
            endOwner(use, true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void breaking(BlockBreakEvent event) {
        if (!event.isCancelled()) {
            return;
        }
        var use = current(event.getPlayer(), event.getBlock());
        if (use != null) {
            endOwner(use, true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void interact(PlayerInteractEvent event) {
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            var use = current(event.getPlayer(), event.getClickedBlock());
            if (use != null) {
                endOwner(use, true);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void teleport(PlayerTeleportEvent event) {
        if (viewers.isEmpty()) {
            return;
        }
        var viewer = viewers.get(event.getPlayer().getUniqueId());
        if (viewer != null && viewer.player == event.getPlayer()) {
            endOwner(viewer.use, true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void quit(PlayerQuitEvent event) {
        if (viewers.isEmpty()) {
            return;
        }
        var viewer = viewers.get(event.getPlayer().getUniqueId());
        if (viewer != null && viewer.player == event.getPlayer()) {
            dispose(viewer);
        }
    }

    private Use current(Player player, Location point) {
        if (viewers.isEmpty()) {
            return null;
        }
        var viewer = viewers.get(player.getUniqueId());
        var use = viewer == null || viewer.player != player ? null : viewer.use;
        return use != null && use.anchor.equals(point) ? use : null;
    }

    private Use current(Player player, org.bukkit.block.Block block) {
        if (viewers.isEmpty()) {
            return null;
        }
        var viewer = viewers.get(player.getUniqueId());
        var use = viewer == null || viewer.player != player ? null : viewer.use;
        return use != null && use.world == block.getWorld()
                && use.point.x() == block.getX()
                && use.point.y() == block.getY()
                && use.point.z() == block.getZ() ? use : null;
    }

    private void endOwner(Use use, boolean stop) {
        if (use == null) {
            return;
        }
        use.ended = true;
        use.state.close();
        if (use.task != null) {
            use.task.cancel();
        }
        try {
            if (stop) {
                stop(use);
            }
        } catch (RuntimeException | LinkageError error) {
            report(error);
        } finally {
            execute(use.viewer, () -> finishWire(use.viewer, use, use.viewer.context, true));
        }
    }

    private void retired(Use use) {
        use.ended = true;
        execute(use.viewer, () -> finishWire(use.viewer, use, use.viewer.context, false));
    }

    private void finishWire(Viewer viewer, Use use, ChannelHandlerContext context, boolean show) {
        if (use == null || use.wireFinished) {
            return;
        }
        use.wireFinished = true;
        use.ended = true;
        Use next = viewer.use;
        if (next == use) {
            viewer.use = null;
        }
        if (next != null && next != use && next.nativePos.equals(use.nativePos)) {
            return;
        }
        if (use.wireStarted && context != null && playing(viewer)) {
            try {
                context.write(packets.update(use.nativePos, use.baseline.forClient(viewer.user.clientCustomBlockEnabled())));
                if (show || !use.targetAlive) {
                    refreshLight(use, true);
                }
                if (show && use.targetAlive) {
                    hitboxes(use, true, context::write);
                }
            } catch (RuntimeException | LinkageError error) {
                report(error);
            } finally {
                context.flush();
            }
        }
    }

    // Called on the channel loop. Only the entity owner may sample lighting; the initial snapshot
    // can already be stale (including unrelated lights in the same chunk). Coalesce proxy bursts.
    private void refreshLight(Use use, boolean restoring) {
        Viewer viewer = use.viewer;
        if (closed || viewer.disposed || (!restoring && use.proxyLightPending)) return;
        if (!restoring) use.proxyLightPending = true;
        SafeScheduler.runEntityDelayed(plugin, viewer.player, () -> {
            if (!restoring) use.proxyLightPending = false;
            if (closed || viewer.disposed || !playing(viewer)) return;
            Use current = viewer.use;
            int x = use.point.x() >> 4, z = use.point.z() >> 4;
            if (restoring) {
                if (current != null && current.world == use.world
                        && (current.point.x() >> 4) == x && (current.point.z() >> 4) == z) return;
            } else if (current != use || use.ended) return;
            Player player = viewer.player;
            if (!player.isOnline() || player.getWorld() != use.world || !Bukkit.isOwnedByCurrentRegion(use.anchor)
                    || !use.world.isChunkLoaded(x, z) || !player.isChunkSent(org.bukkit.Chunk.getChunkKey(x, z))) return;
            PacketTransport.send(viewer.user, packets.lighting(use.anchor));
        }, 2L);
    }

    private void hitboxes(Use use, boolean show, Consumer<Object> sink) {
        Consumer<Object> previous = this.hitboxSink.get();
        this.hitboxSink.set(sink);
        try {
            for (var box : use.furniture.hitboxes()) {
                if (show) {
                    box.show(this.hitboxEmitter);
                } else {
                    box.hide(this.hitboxEmitter);
                }
            }
        } finally {
            if (previous == null) {
                this.hitboxSink.remove();
            } else {
                this.hitboxSink.set(previous);
            }
        }
    }

    private Visuals visual(Object state) {
        int id = BlockStateUtils.blockStateToId(state);
        var network = CraftEngine.instance().networkManager();
        return new Visuals(
                BlockStateUtils.idToBlockState(network.remapBlockState(id, false)),
                BlockStateUtils.idToBlockState(network.remapBlockState(id, true)));
    }

    private Viewer viewer(Player player) {
        var id = player.getUniqueId();
        for (;;) {
            var previous = viewers.get(id);
            if (previous != null && previous.player == player && !previous.disposed) {
                return previous;
            }
            var next = new Viewer(player);
            boolean installed = previous == null
                    ? viewers.putIfAbsent(id, next) == null
                    : viewers.replace(id, previous, next);
            if (installed) {
                if (previous != null) {
                    dispose(previous);
                }
                if (closed) {
                    dispose(next);
                }
                return next;
            }
        }
    }

    private void stop(Use use) {
        var player = use.viewer.player;
        if (!Bukkit.isOwnedByCurrentRegion(player)) {
            SafeScheduler.runEntity(BukkitCraftEngine.instance().javaPlugin(), player, () -> stop(use));
            return;
        }
        if ((use.viewer.use == null || use.viewer.use == use) && player.getWorld() == use.world) {
            try {
                if (use.point.equals((Object) target.invokeExact((Object) use.viewer.user))) {
                    use.viewer.user.stopMiningBlock();
                }
            } catch (Throwable error) {
                report(error);
            }
        }
    }

    private static boolean playing(Viewer viewer) {
        return viewer.user.encoderState() == ConnectionState.PLAY && viewer.channel.isActive();
    }

    private static boolean execute(Viewer viewer, Runnable task) {
        try {
            if (!viewer.channel.isActive()) {
                return false;
            }
            viewer.channel.eventLoop().execute(task);
            return true;
        } catch (RejectedExecutionException error) {
            return false;
        }
    }

    private void dispose(Viewer viewer) { dispose(viewer, false); }

    private void dispose(Viewer viewer, boolean restore) {
        viewer.disposed = true;
        viewers.remove(viewer.player.getUniqueId(), viewer);
        Use use = viewer.use;
        if (use != null) {
            use.ended = true;
            if (use.task != null) {
                use.task.cancel();
            }
            if (restore) {
                stop(use);
            }
        }
        execute(viewer, () -> {
            finishWire(viewer, use, viewer.context, restore);
            if (viewer.channel.pipeline().get(HANDLER) == viewer.handler) {
                viewer.channel.pipeline().remove(viewer.handler);
            }
        });
    }

    public void suspend() {
        resources = null;
        approvals.clear();
        for (var viewer : viewers.values()) {
            endOwner(viewer.use, true);
        }
    }

    private void report(Throwable error) {
        if (reported.compareAndSet(false, true)) {
            plugin.getLogger().log(Level.SEVERE, "Lamp mining handoff failed", error);
        }
    }

    @Override
    public void close() {
        closed = true;
        LightMiningFunction.unbind();
        resources = null;
        approvals.clear();
        for (var viewer : new ArrayList<>(viewers.values())) {
            dispose(viewer, true);
        }
    }
}
