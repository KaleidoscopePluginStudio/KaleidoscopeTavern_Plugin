package ict.minesunshineone.tavern.item.compat;

import ict.minesunshineone.tavern.item.ItemCompatBridge;
import ict.minesunshineone.tavern.item.LightMiningPackets;
import io.netty.buffer.ByteBuf;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.BundleDelimiterPacket;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.util.FriendlyByteBuf;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacketProxy;
import org.bukkit.Location;

/** Multi-version (1.21.1-26.3) Netty packet inspection and synthesis for StringLightMining. */
final class LightMiningPacketCompat implements ItemCompatBridge.LightMiningPacketHandle {
    private final int rawBlock, rawSection, rawChunk, rawForget, rawSpawn, rawRemove, rawRespawn, rawConfiguration;
    private final Packet<?> delimiter;
    private final MethodHandle sectionPos, positions, states;
    private final MethodHandle chunkPacketX, chunkPacketZ;
    private final MethodHandle chunkPosX, chunkPosZ;

    LightMiningPacketCompat() {
        try {
            Map<String, Integer> ids = clientIds();
            this.rawBlock = id(ids, "block_update");
            this.rawSection = id(ids, "section_blocks_update");
            this.rawChunk = id(ids, "level_chunk_with_light");
            this.rawForget = id(ids, "forget_level_chunk");
            this.rawSpawn = id(ids, "add_entity");
            this.rawRemove = id(ids, "remove_entities");
            this.rawRespawn = id(ids, "respawn");
            this.rawConfiguration = id(ids, "start_configuration");
            this.delimiter = bundleDelimiter();
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            this.sectionPos = fieldGetter(lookup, ClientboundSectionBlocksUpdatePacket.class, "sectionPos");
            this.positions = fieldGetter(lookup, ClientboundSectionBlocksUpdatePacket.class, "positions");
            this.states = fieldGetter(lookup, ClientboundSectionBlocksUpdatePacket.class, "states");

            MethodHandles.Lookup pub = MethodHandles.publicLookup();
            this.chunkPacketX = resolveIntGetter(pub, ClientboundLevelChunkWithLightPacket.class, "x", "getX")
                    .asType(MethodType.methodType(int.class, ClientboundLevelChunkWithLightPacket.class));
            this.chunkPacketZ = resolveIntGetter(pub, ClientboundLevelChunkWithLightPacket.class, "z", "getZ")
                    .asType(MethodType.methodType(int.class, ClientboundLevelChunkWithLightPacket.class));
            this.chunkPosX = resolveChunkPosCoord(pub, "x")
                    .asType(MethodType.methodType(int.class, ChunkPos.class));
            this.chunkPosZ = resolveChunkPosCoord(pub, "z")
                    .asType(MethodType.methodType(int.class, ChunkPos.class));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Native lamp mining packet API changed", error);
        }
    }

    private static MethodHandle resolveIntGetter(MethodHandles.Lookup lookup, Class<?> owner, String modern, String legacy)
            throws ReflectiveOperationException {
        try {
            return lookup.unreflect(owner.getMethod(modern));
        } catch (NoSuchMethodException fallback) {
            return lookup.unreflect(owner.getMethod(legacy));
        }
    }

    private static MethodHandle resolveChunkPosCoord(MethodHandles.Lookup lookup, String name)
            throws ReflectiveOperationException {
        try {
            return lookup.unreflect(ChunkPos.class.getMethod(name));
        } catch (NoSuchMethodException fallback) {
            return lookup.unreflectGetter(ChunkPos.class.getField(name));
        }
    }

    private static int id(Map<String, Integer> ids, String name) {
        Integer result = ids.get("minecraft:" + name);
        if (result == null) {
            throw new IllegalStateException("Missing native play packet " + name);
        }
        return result;
    }

    private static Packet<?> bundleDelimiter() {
        try {
            Object template = GameProtocols.class.getField("CLIENTBOUND_TEMPLATE").get(null);
            Method bind = template.getClass().getMethod("bind", Function.class);
            bind.setAccessible(true);
            ProtocolInfo<?> protocol = (ProtocolInfo<?>) bind.invoke(
                    template, RegistryFriendlyByteBuf.decorator(RegistryAccess.EMPTY));
            List<Packet<?>> output = new ArrayList<>();
            protocol.bundlerInfo().unbundlePacket(new ClientboundBundlePacket(List.of()), output::add);
            if (output.size() != 2 || output.getFirst() != output.getLast() || !(output.getFirst() instanceof BundleDelimiterPacket<?>)) {
                throw new IllegalStateException("Cannot resolve canonical play bundle delimiter");
            }
            return output.getFirst();
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot bind GameProtocols.CLIENTBOUND_TEMPLATE", error);
        }
    }

    private static Map<String, Integer> clientIds() {
        try {
            Map<String, Integer> result = new HashMap<>();
            Object template = GameProtocols.class.getField("CLIENTBOUND_TEMPLATE").get(null);
            Object target = template;
            try {
                Method details = template.getClass().getMethod("details");
                details.setAccessible(true);
                target = details.invoke(template);
            } catch (NoSuchMethodException legacyBefore1215) {
                // MC 1.21.1-1.21.4 exposes listPackets directly on ProtocolInfo.Unbound
            }
            Method listPackets = null;
            for (Method candidate : target.getClass().getMethods()) {
                if ("listPackets".equals(candidate.getName()) && candidate.getParameterCount() == 1) {
                    listPackets = candidate;
                    break;
                }
            }
            if (listPackets == null) {
                throw new NoSuchMethodException("listPackets on " + target.getClass().getName());
            }
            listPackets.setAccessible(true);
            Class<?> visitorType = listPackets.getParameterTypes()[0];
            Object visitor = Proxy.newProxyInstance(
                    visitorType.getClassLoader(),
                    new Class<?>[]{visitorType},
                    (proxy, method, args) -> {
                        if (args != null && args.length == 2) {
                            Method idMethod = args[0].getClass().getMethod("id");
                            idMethod.setAccessible(true);
                            Object id = idMethod.invoke(args[0]);
                            result.put(id.toString(), (Integer) args[1]);
                        }
                        return null;
                    });
            listPackets.invoke(target, visitor);
            return Map.copyOf(result);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot read GameProtocols clientbound packet IDs", error);
        }
    }

    private static MethodHandle fieldGetter(MethodHandles.Lookup lookup, Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return lookup.unreflectGetter(field).asType(MethodType.methodType(Object.class, Object.class));
    }

    @Override public boolean isRespawnOrConfiguration(Object packet) {
        return packet instanceof ClientboundRespawnPacket || packet instanceof ClientboundStartConfigurationPacket;
    }

    @Override public boolean isForgotten(Object packet) { return packet instanceof ClientboundForgetLevelChunkPacket; }
    @Override public boolean isRemoved(Object packet) { return packet instanceof ClientboundRemoveEntitiesPacket; }
    @Override public boolean isSpawn(Object packet) { return packet instanceof ClientboundAddEntityPacket; }
    @Override public boolean isBlockUpdate(Object packet) { return packet instanceof ClientboundBlockUpdatePacket; }
    @Override public boolean isSectionUpdate(Object packet) { return packet instanceof ClientboundSectionBlocksUpdatePacket; }

    @Override public Object update(Object pos, Object state) {
        return new ClientboundBlockUpdatePacket((BlockPos) pos, (BlockState) state);
    }

    @Override public Object lighting(Location point) {
        return new ClientboundLightUpdatePacket(
                new ChunkPos(point.getBlockX() >> 4, point.getBlockZ() >> 4),
                ((Level) BukkitAdaptor.adapt(point.getWorld()).minecraftWorld()).getLightEngine(), null, null);
    }

    @Override public Object position(Object packet) { return ((ClientboundBlockUpdatePacket) packet).getPos(); }
    @Override public Object state(Object packet) { return ((ClientboundBlockUpdatePacket) packet).getBlockState(); }
    @Override public int spawnId(Object packet) { return ((ClientboundAddEntityPacket) packet).getId(); }

    @Override public boolean removes(Object packet, int id) {
        return ClientboundRemoveEntitiesPacketProxy.INSTANCE.getEntityIds(packet).contains(id);
    }

    @Override public boolean sameChunk(Object packet, net.momirealms.craftengine.core.world.BlockPos point) {
        try {
            if (packet instanceof ClientboundLevelChunkWithLightPacket chunkPacket) {
                int cx = (int) this.chunkPacketX.invokeExact(chunkPacket);
                int cz = (int) this.chunkPacketZ.invokeExact(chunkPacket);
                return cx == (point.x() >> 4) && cz == (point.z() >> 4);
            }
            if (packet instanceof ClientboundForgetLevelChunkPacket forgetPacket) {
                ChunkPos at = forgetPacket.pos();
                int cx = (int) this.chunkPosX.invokeExact(at);
                int cz = (int) this.chunkPosZ.invokeExact(at);
                return cx == (point.x() >> 4) && cz == (point.z() >> 4);
            }
            return false;
        } catch (Throwable error) {
            throw failure(error);
        }
    }

    @Override public void emit(Object packet, Consumer<Object> sink) {
        if (packet instanceof BundlePacket<?>) {
            sink.accept(this.delimiter);
            flat(packet, sink);
            sink.accept(this.delimiter);
        } else {
            sink.accept(packet);
        }
    }

    private void flat(Object packet, Consumer<Object> sink) {
        if (packet instanceof BundlePacket<?> bundled) {
            for (Object part : bundled.subPackets()) {
                flat(part, sink);
            }
        } else {
            sink.accept(packet);
        }
    }

    @Override public LightMiningPackets.Raw raw(ByteBuf packet, net.momirealms.craftengine.core.world.BlockPos point, int expected, Furniture furniture) {
        if (!packet.isReadable()) return LightMiningPackets.Raw.PASS;
        FriendlyByteBuf reader = new FriendlyByteBuf(packet.duplicate());
        int type = reader.readVarInt();
        if (type == this.rawRespawn || type == this.rawConfiguration) return LightMiningPackets.Raw.LEAVE;
        if (type == this.rawBlock) {
            var at = reader.readBlockPos();
            int state = reader.readVarInt();
            return point.equals(at) ? (state == expected ? LightMiningPackets.Raw.REPLACE : LightMiningPackets.Raw.RESTORE) : LightMiningPackets.Raw.PASS;
        }
        if (type == this.rawSpawn) {
            return furniture.hitboxByEntityId(reader.readVarInt()) != null ? LightMiningPackets.Raw.HIDE : LightMiningPackets.Raw.PASS;
        }
        if (type == this.rawRemove) {
            int count = reader.readVarInt();
            if (count < 0 || count > reader.readableBytes()) throw new IllegalArgumentException("Invalid entity removal count");
            for (int i = 0; i < count; i++) {
                if (reader.readVarInt() == furniture.metaDataEntityId) return LightMiningPackets.Raw.REMOVED;
            }
            return LightMiningPackets.Raw.PASS;
        }
        if (type == this.rawChunk) {
            return reader.readInt() == (point.x() >> 4) && reader.readInt() == (point.z() >> 4)
                    ? LightMiningPackets.Raw.RESTORE : LightMiningPackets.Raw.PASS;
        }
        if (type == this.rawForget) {
            return reader.readLong() == (((long) (point.x() >> 4) & 0xffffffffL) | (((long) (point.z() >> 4) & 0xffffffffL) << 32))
                    ? LightMiningPackets.Raw.LEAVE : LightMiningPackets.Raw.PASS;
        }
        if (type == this.rawSection) {
            if (reader.readLong() != sectionAt(point)) return LightMiningPackets.Raw.PASS;
            int count = reader.readVarInt();
            if (count < 0 || count > reader.readableBytes()) throw new IllegalArgumentException("Invalid section update count");
            int local = localAt(point);
            for (int i = 0; i < count; i++) {
                long entry = reader.readVarLong();
                if ((entry & 0xfff) == local) {
                    return (entry >>> 12) == expected ? LightMiningPackets.Raw.APPEND : LightMiningPackets.Raw.RESTORE;
                }
            }
        }
        return LightMiningPackets.Raw.PASS;
    }

    private static long sectionAt(net.momirealms.craftengine.core.world.BlockPos point) {
        return (((long) (point.x() >> 4) & 0x3fffffL) << 42)
                | (((long) (point.z() >> 4) & 0x3fffffL) << 20)
                | ((long) (point.y() >> 4) & 0xfffffL);
    }

    private static int localAt(net.momirealms.craftengine.core.world.BlockPos point) {
        return ((point.x() & 15) << 8) | ((point.z() & 15) << 4) | (point.y() & 15);
    }

    @Override public Object sectionState(Object packet, net.momirealms.craftengine.core.world.BlockPos point) {
        try {
            long expected = sectionAt(point);
            SectionPos section = (SectionPos) (Object) this.sectionPos.invokeExact(packet);
            if (section.asLong() != expected) return null;
            short[] at = (short[]) (Object) this.positions.invokeExact(packet);
            BlockState[] values = (BlockState[]) (Object) this.states.invokeExact(packet);
            int local = localAt(point);
            for (int i = 0; i < at.length; i++) {
                if ((at[i] & 0xfff) == local) return values[i];
            }
            return null;
        } catch (Throwable error) {
            throw failure(error);
        }
    }

    private static RuntimeException failure(Throwable error) {
        return error instanceof RuntimeException value
                ? value
                : new IllegalStateException("Cannot inspect lamp mining packet", error);
    }
}
