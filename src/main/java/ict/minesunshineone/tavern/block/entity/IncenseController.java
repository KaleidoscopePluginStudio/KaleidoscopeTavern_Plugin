package ict.minesunshineone.tavern.block.entity;

import net.kaleidoscope.lib.effect.EffectEntities;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.minecraft.world.level.SignalGetterProxy;
import org.bukkit.*;
import org.bukkit.damage.*;
import org.bukkit.entity.*;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/** Open blocks pulse on source world time; cross-region targets use the existing owned entity visitor. */
public final class IncenseController extends BlockEntityController {
    private static final class Native {
        static final Tag<EntityType> UNDEAD=Objects.requireNonNull(Bukkit.getTag(Tag.REGISTRY_ENTITY_TYPES,NamespacedKey.minecraft("undead"),EntityType.class),"Missing vanilla undead tag");
        static final DamageSource MAGIC_DAMAGE=DamageSource.builder(DamageType.MAGIC).build();
    }
    private final KaleidoscopeTavernPlugin plugin;
    private final IncenseParticles particles;
    private final Particle large;
    private final Object largeData;
    private final double offset,range;
    private final AtomicBoolean querying=new AtomicBoolean(),reported=new AtomicBoolean();
    private volatile boolean loaded,open;
    private boolean powered,poweredLoaded;
    private volatile long revision;
    private long previous=Long.MIN_VALUE;
    public IncenseController(BlockEntity entity,KaleidoscopeTavernPlugin plugin,IncenseParticles particles,Particle large,Object largeData,double offset,double range){super(entity);this.plugin=plugin;this.particles=particles;this.large=large;this.largeData=largeData;this.offset=offset;this.range=range;}
    public static void validate(){Objects.requireNonNull(Native.UNDEAD);}
    private World world(){return (World)blockEntity.world.world().platformWorld();}
    private boolean owned(){return loaded&&particles.active()&&blockEntity.world!=null&&blockEntity.isValid()&&!CraftEngine.instance().isReloading()&&Bukkit.isOwnedByCurrentRegion(world(),blockEntity.pos.x()>>4,blockEntity.pos.z()>>4)&&blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos,false)==blockEntity;}
    private boolean live(long version,long generation,long activation){return loaded&&open&&revision==version&&particles.active()&&plugin.contentGeneration()==generation&&plugin.activation()==activation&&!CraftEngine.instance().isReloading();}
    private void publish(ImmutableBlockState state){open=state.get(state.<Boolean>getProperty("open"));revision++;if(loaded&&blockEntity.world!=null)particles.update(blockEntity.world.world().uuid(),blockEntity.pos,this,open,large,largeData,offset,range);}
    public boolean powered(){return powered;}
    public void setPowered(boolean value){powered=value;poweredLoaded=true;if(blockEntity.world!=null)blockEntity.world.blockEntityChanged(blockEntity.pos);}
    @Override public void saveCustomData(CompoundTag tag){tag.putBoolean("incense_powered",powered);}
    @Override public void loadCustomData(CompoundTag tag){if(tag.containsKey("incense_powered")){powered=tag.getBoolean("incense_powered",false);poweredLoaded=true;}}
    @Override public void onLoad(){
        loaded=true;
        if(!poweredLoaded&&blockEntity.world!=null){
            var prop=blockEntity.blockState.<Boolean>getProperty("powered");
            powered=prop!=null?blockEntity.blockState.get(prop):SignalGetterProxy.INSTANCE.hasNeighborSignal(blockEntity.world.world().minecraftWorld(),LocationUtils.toBlockPos(blockEntity.pos));
            poweredLoaded=true;
        }
        publish(blockEntity.blockState);
    }
    @Override public void preBlockStateChange(ImmutableBlockState state){publish(state);}
    @Override public void onUnload(){loaded=false;revision++;if(blockEntity.world!=null)particles.remove(blockEntity.world.world().uuid(),blockEntity.pos,this);}
    @Override public void onRemove(){onUnload();}
    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world,ImmutableBlockState state){return state.get(state.<Boolean>getProperty("open"))?createTickerHelper((BlockEntityTicker<IncenseController>)(level,pos,block,value)->value.tick()):null;}
    private void tick(){
        if(!loaded||!open||!particles.active()||blockEntity.world==null)return;
        long time=world().getGameTime();
        if(!IncenseRules.due(time,previous)||!owned()||!querying.compareAndSet(false,true))return;
        previous=time;
        long version=revision,generation=plugin.contentGeneration(),activation=plugin.activation();World world=world();var pos=blockEntity.pos;var area=IncenseRules.area(pos.x(),pos.y(),pos.z());
        try{
            var magic=Native.MAGIC_DAMAGE;
            EffectEntities.visit(plugin,new Location(world,pos.x()+.5,pos.y()+.5,pos.z()+.5),area,ict.minesunshineone.tavern.block.BlockCompatBridge.INSTANCE.livingEntityClass(),LivingEntity.class,()->live(version,generation,activation),target->{
                if(target.isDead()||!Native.UNDEAD.isTagged(target.getType()))return;
                target.damage(1,magic);
                if(live(version,generation,activation)&&Bukkit.isOwnedByCurrentRegion(target)&&target.isValid()&&!target.isDead()&&target.getWorld()==world&&area.overlaps(target.getBoundingBox())&&target instanceof ZombieVillager zombie&&zombie.getHealth()<=1)zombie.setConversionTime(IncenseRules.CURE_TICKS);
            }).whenComplete((ignored,error)->{querying.set(false);if(error!=null)report(error);});
        }catch(RuntimeException|LinkageError error){querying.set(false);report(error);}
    }
    private void report(Throwable error){if(particles.active()&&reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Incense undead pulse failed",error);}
}
