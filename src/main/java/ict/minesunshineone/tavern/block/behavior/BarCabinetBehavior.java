package ict.minesunshineone.tavern.block.behavior;

import ict.minesunshineone.tavern.block.entity.*;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.*;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.*;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.*;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.GameMode;

public class BarCabinetBehavior extends BukkitBlockBehavior implements EntityBlock,WorldlyContainerHolder {
    protected final KaleidoscopeTavernPlugin plugin;
    protected final Key profile;
    protected final Property<Direction> facing;
    protected final Property<String> position;
    protected final Property<String> woodSide;
    protected final Property<String> shape;
    protected final String woodType;
    protected final boolean glass;
    public final boolean automation,comparator;
    public final double shapeInset;
    @SuppressWarnings("unchecked")
    public BarCabinetBehavior(BlockDefinition definition,KaleidoscopeTavernPlugin plugin,ConfigSection data) {
        super(definition);this.plugin=plugin;profile=data.getNonNullIdentifier("item_profile");
        automation=data.getBoolean("automation",true);comparator=data.getBoolean("comparator_output",true);shapeInset=data.getDouble("shape_inset",.001);
        String configuredWood=data.getString("wood_type","");woodType=configuredWood==null?"":configuredWood.trim();
        glass=data.getBoolean("glass",false);
        if(!Double.isFinite(shapeInset)||shapeInset<0||shapeInset>=8)throw new IllegalArgumentException("Cabinet shape inset must be in [0,8) pixels");
        facing=BlockBehaviorFactory.getProperty(data.path(),definition,"facing",Direction.class);
        Property<?> maybeShape=definition.defaultState().getProperty("shape");
        if(maybeShape!=null) {
            if(!new java.util.HashSet<>(maybeShape.possibleValues()).equals(java.util.Set.of("single","left","left_1","right","right_1","middle","middle_1","middle_left","middle_right")))
                throw new IllegalArgumentException("Bar cabinet shape requires its nine folded connection states");
            shape=(Property<String>)maybeShape;position=null;woodSide=null;
        } else {
            shape=null;
            position=BlockBehaviorFactory.getProperty(data.path(),definition,"position",String.class);
            if(!new java.util.HashSet<>(position.possibleValues()).equals(java.util.Set.of("single","left","middle","right")))throw new IllegalArgumentException("Bar cabinet requires its four source connection states");
            Property<?> maybeWoodSide=definition.defaultState().getProperty("wood_side");
            woodSide=maybeWoodSide!=null&&new java.util.HashSet<>(maybeWoodSide.possibleValues()).equals(java.util.Set.of("none","left","right","both"))?(Property<String>)maybeWoodSide:null;
        }
    }
    @Override public void initControllerId(int id){ }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity){return new BarCabinetController(entity,plugin,profile,comparator);}
    private BarCabinetController controller(org.bukkit.World world,BlockPos pos) {
        if(!plugin.cabinetItems().active()||!world.isChunkLoaded(pos.x()>>4,pos.z()>>4)||!Bukkit.isOwnedByCurrentRegion(new Location(world,pos.x(),pos.y(),pos.z())))return null;
        var storage=BukkitAdaptor.adapt(world).storageWorld();var entity=storage==null?null:storage.getBlockEntityAtIfLoaded(pos);
        return entity==null?null:entity.controller.get(BarCabinetController.class,0);
    }
    private boolean connects(Object nativeState,Direction direction) {
        var state=BlockStateUtils.getOptionalCustomBlockState(nativeState).orElse(null);
        if(state==null)return false;
        var other=state.behavior().getFirst(BarCabinetBehavior.class);
        if(other==null||state.get(other.facing)!=direction)return false;
        return woodType.isEmpty()?state.owner().value()==blockDefinition:woodType.equals(other.woodType);
    }
    private boolean sameWoodNonGlass(Object nativeState,Direction direction) {
        if(woodType.isEmpty())return false;
        var state=BlockStateUtils.getOptionalCustomBlockState(nativeState).orElse(null);
        if(state==null)return false;
        var other=state.behavior().getFirst(BarCabinetBehavior.class);
        return other!=null&&!other.glass&&woodType.equals(other.woodType)&&state.get(other.facing)==direction;
    }
    private static String computeWoodSide(String posValue,boolean leftWood,boolean rightWood) {
        return switch(posValue) {
            case "left" -> rightWood?"right":"none";
            case "right" -> leftWood?"left":"none";
            case "middle" -> leftWood&&rightWood?"both":(leftWood?"left":(rightWood?"right":"none"));
            default -> "none";
        };
    }
    private static String basePosition(String shapeValue) {
        return switch(shapeValue) {
            case "left","left_1" -> "left";
            case "right","right_1" -> "right";
            case "middle","middle_1","middle_left","middle_right" -> "middle";
            default -> "single";
        };
    }
    private static String computeShape(String posValue,boolean leftWood,boolean rightWood) {
        return switch(posValue) {
            case "left" -> rightWood?"left_1":"left";
            case "right" -> leftWood?"right_1":"right";
            case "middle" -> leftWood&&rightWood?"middle_1":(leftWood?"middle_right":(rightWood?"middle_left":"middle"));
            default -> "single";
        };
    }
    private Object neighborState(Object minecraftLevel,org.bukkit.World world,BlockPos pos) {
        if(world==null||!world.isChunkLoaded(pos.x()>>4,pos.z()>>4)||!Bukkit.isOwnedByCurrentRegion(new Location(world,pos.x(),pos.y(),pos.z())))return null;
        return BlockGetterProxy.INSTANCE.getBlockState(minecraftLevel,LocationUtils.toBlockPos(pos));
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state) {
        Direction direction=context.getHorizontalDirection().opposite();var pos=context.getClickedPos();var world=(org.bukkit.World)context.getLevel().platformWorld();
        Object level=context.getLevel().minecraftWorld();
        Object leftState=neighborState(level,world,pos.relative(direction.clockWise()));
        Object rightState=neighborState(level,world,pos.relative(direction.counterClockWise()));
        boolean a=leftState!=null&&connects(leftState,direction),b=rightState!=null&&connects(rightState,direction);
        String nextPos=BarCabinetRules.connection(a,b);
        ImmutableBlockState placed=state.with(facing,direction);
        if(shape!=null) {
            boolean lw=leftState!=null&&sameWoodNonGlass(leftState,direction);
            boolean rw=rightState!=null&&sameWoodNonGlass(rightState,direction);
            return placed.with(shape,computeShape(nextPos,lw,rw));
        }
        placed=placed.with(position,nextPos);
        if(woodSide!=null) {
            boolean lw=leftState!=null&&sameWoodNonGlass(leftState,direction);
            boolean rw=rightState!=null&&sameWoodNonGlass(rightState,direction);
            placed=placed.with(woodSide,computeWoodSide(nextPos,lw,rw));
        }
        return placed;
    }
    @Override public Object updateShape(Object block,Object[] args) {
        if(!plugin.isEnabled())return args[0];
        var state=BlockStateUtils.getOptionalCustomBlockState(args[0]).orElse(null);if(state==null)return args[0];
        Direction direction=state.get(facing),side=DirectionUtils.fromNMSDirection(args[updateShape$direction]);
        boolean left=side==direction.clockWise();if(!left&&side!=direction.counterClockWise())return args[0];
        String currentPos=shape!=null?basePosition(state.get(shape)):state.get(position);
        String next=BarCabinetRules.neighbor(currentPos,left,connects(args[updateShape$neighborState],direction));
        if(shape!=null) {
            Object level=args[updateShape$level];
            org.bukkit.World world=LevelProxy.INSTANCE.getWorld(level);
            BlockPos pos=LocationUtils.fromBlockPos(args[updateShape$blockPos]);
            Object leftState=left?args[updateShape$neighborState]:neighborState(level,world,pos.relative(direction.clockWise()));
            Object rightState=!left?args[updateShape$neighborState]:neighborState(level,world,pos.relative(direction.counterClockWise()));
            boolean lw=leftState!=null&&sameWoodNonGlass(leftState,direction);
            boolean rw=rightState!=null&&sameWoodNonGlass(rightState,direction);
            return state.with(shape,computeShape(next,lw,rw)).customBlockState().minecraftState();
        }
        ImmutableBlockState updated=state.with(position,next);
        if(woodSide!=null) {
            Object level=args[updateShape$level];
            org.bukkit.World world=LevelProxy.INSTANCE.getWorld(level);
            BlockPos pos=LocationUtils.fromBlockPos(args[updateShape$blockPos]);
            Object leftState=left?args[updateShape$neighborState]:neighborState(level,world,pos.relative(direction.clockWise()));
            Object rightState=!left?args[updateShape$neighborState]:neighborState(level,world,pos.relative(direction.counterClockWise()));
            boolean lw=leftState!=null&&sameWoodNonGlass(leftState,direction);
            boolean rw=rightState!=null&&sameWoodNonGlass(rightState,direction);
            updated=updated.with(woodSide,computeWoodSide(next,lw,rw));
        }
        return updated.customBlockState().minecraftState();
    }
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state) {
        if(!plugin.isEnabled()||context.getPlayer()==null||context.getHand()!=InteractionHand.MAIN_HAND)return InteractionResult.PASS;
        var player=(org.bukkit.entity.Player)context.getPlayer().platformPlayer();var pos=context.getClickedPos();var world=(org.bukkit.World)context.getLevel().platformWorld();
        var location=new Location(world,pos.x(),pos.y(),pos.z());
        if(player.getGameMode()==GameMode.SPECTATOR||!Bukkit.isOwnedByCurrentRegion(player)||!BukkitCraftEngine.instance().antiGriefProvider().test(player,Flag.INTERACT,location))return InteractionResult.FAIL;
        var controller=controller(world,pos);var hit=context.getClickedLocation();
        return controller!=null&&controller.interact(player,BarCabinetRules.left(state.get(facing),hit.x()-pos.x(),hit.z()-pos.z()))?InteractionResult.SUCCESS_AND_CANCEL:InteractionResult.PASS;
    }
    @Override public Object getContainer(Object block,Object[] args){if(!automation)return null;var value=controller(LevelProxy.INSTANCE.getWorld(args[1]),LocationUtils.fromBlockPos(args[2]));return value==null?null:value.container();}
    @Override public boolean hasAnalogOutputSignal(Object block,Object[] args){return comparator;}
    @Override public int getAnalogOutputSignal(Object block,Object[] args){if(!comparator)return 0;var value=controller(LevelProxy.INSTANCE.getWorld(args[1]),LocationUtils.fromBlockPos(args[2]));return value==null?0:value.signal();}
}
