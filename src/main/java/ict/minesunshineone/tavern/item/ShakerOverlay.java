package ict.minesunshineone.tavern.item;

import net.kaleidoscope.lib.hud.BlockHudAccess;
import net.kaleidoscope.lib.block.BlockControllers;
import ict.minesunshineone.tavern.effect.TavernAttributes;
import net.kaleidoscope.lib.hud.ClientEnhancedHandshake;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.scheduler.ClientTickService;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import ict.minesunshineone.tavern.block.entity.ShakerController;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import ict.minesunshineone.tavern.recipe.CocktailIngredients;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** Source material colors and rhombus art, shown without changing device or item data. */
public final class ShakerOverlay implements AutoCloseable {
    // shortcut: vanilla action-bar anchor and five-tick sampling; exact source screen coordinates need client GUI support.
    private static final net.kyori.adventure.key.Key FONT=net.kyori.adventure.key.Key.key("kaleidoscope_tavern:shaker_ingredients");
    private static final class View {
        final Player player;Component last=Component.empty();boolean shown;int pollTicks;int ticks;
        View(Player player){this.player=player;}
    }
    private final KaleidoscopeTavernPlugin plugin;
    private final Map<UUID,View> views=new ConcurrentHashMap<>();
    private final AtomicInteger shownCount=new AtomicInteger();
    private final AtomicBoolean reported=new AtomicBoolean();
    private volatile AutoCloseable tickHandle;
    private volatile boolean closed;
    public ShakerOverlay(KaleidoscopeTavernPlugin plugin){
        this.plugin=plugin;
    }
    public void start(){
        tickHandle=ClientTickService.register(plugin,()->!closed&&(ShakerController.hasActive()||shownCount.get()>0),this::onClientTick,this::onQuit);
    }
    private void setShown(View view,boolean next){
        if(view.shown!=next){view.shown=next;shownCount.addAndGet(next?1:-1);}
    }
    private void onQuit(Player player){
        View view=views.get(player.getUniqueId());
        if(view!=null&&view.player==player)retire(view,false);
    }
    private void onClientTick(Player player){
        if(closed||!plugin.isEnabled()||Bukkit.getPlayer(player.getUniqueId())!=player)return;
        if(!Bukkit.isOwnedByCurrentRegion(player))return;
        UUID id=player.getUniqueId();
        View view=views.get(id);
        if(view==null||view.player!=player){
            if(!ShakerController.hasInWorld(player.getWorld())||ClientEnhancedHandshake.instance().isEnhanced(player))return;
            View fresh=new View(player);
            View old=views.put(id,fresh);
            if(old!=null)retire(old,false);
            view=fresh;
        }
        if(view.pollTicks>0&&view.pollTicks<5){view.pollTicks++;return;}
        view.pollTicks=1;
        tick(view);
    }
    private void tick(View view){
        Player player=view.player;
        if(closed||!plugin.isEnabled()||views.get(player.getUniqueId())!=view||Bukkit.getPlayer(player.getUniqueId())!=player){retire(view,true);return;}
        if(!Bukkit.isOwnedByCurrentRegion(player))return;
        try{
            if(ClientEnhancedHandshake.instance().isEnhanced(player)){if(view.shown){player.sendActionBar(Component.empty());setShown(view,false);view.last=Component.empty();view.ticks=0;}views.remove(player.getUniqueId(),view);return;}
            // The active shaker already owns this action-bar channel for its timing marker.
            if(player.hasActiveItem()&&ShakerData.shaker(player.getActiveItem())){setShown(view,false);view.last=Component.empty();return;}
            if(!ShakerController.hasInWorld(player.getWorld())){if(view.shown){player.sendActionBar(Component.empty());setShown(view,false);view.last=Component.empty();view.ticks=0;}views.remove(player.getUniqueId(),view);return;}
            Component next=player.isDead()||player.getGameMode()==GameMode.SPECTATOR||CraftEngine.instance().isReloading()?Component.empty():target(player);
            if(next==null)next=Component.empty();view.ticks+=5;
            if(!next.equals(view.last)||!next.equals(Component.empty())&&view.ticks>=20){player.sendActionBar(next);view.ticks=0;}
            view.last=next;setShown(view,!next.equals(Component.empty()));
        }catch(RuntimeException|LinkageError error){retire(view,true);if(reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.WARNING,"Shaker material overlay stopped for this viewer",error);}
    }
    private Component target(Player player){
        double blocks=player.getAttribute(TavernAttributes.BLOCK_INTERACTION_RANGE).getValue(),entities=player.getAttribute(TavernAttributes.ENTITY_INTERACTION_RANGE).getValue(),range=Math.max(blocks,entities);
        if(!Double.isFinite(range)||range<=0||range>64||blocks<=0)return null;
        var world=player.getWorld();
        double px=player.getX(),pz=player.getZ();
        if(!ShakerController.hasInRange(world,((int)Math.floor(px-range-1))>>4,((int)Math.floor(px+range+1))>>4,((int)Math.floor(pz-range-1))>>4,((int)Math.floor(pz+range+1))>>4))return null;
        var eye=player.getEyeLocation();var direction=eye.getDirection();
        double endX=eye.getX()+direction.getX()*range,endZ=eye.getZ()+direction.getZ()*range;
        int minX=(int)Math.floor(Math.min(eye.getX(),endX)-1)>>4,maxX=(int)Math.floor(Math.max(eye.getX(),endX)+1)>>4,minZ=(int)Math.floor(Math.min(eye.getZ(),endZ)-1)>>4,maxZ=(int)Math.floor(Math.max(eye.getZ(),endZ)+1)>>4;
        if(!ShakerController.hasInRange(world,minX,maxX,minZ,maxZ))return null;
        if (!BlockHudAccess.ownedSearchArea(world, Math.min(eye.getX(), endX) - 1,
                Math.min(eye.getZ(), endZ) - 1, Math.max(eye.getX(), endX) + 1,
                Math.max(eye.getZ(), endZ) + 1)) return null;
        var hit = world.rayTraceBlocks(eye, direction, blocks, FluidCollisionMode.NEVER, false);
        if (hit == null || hit.getHitBlock() == null) return null;
        var block = hit.getHitBlock();
        var shaker = BlockControllers.existing(world, new BlockPos(block.getX(), block.getY(), block.getZ()), ShakerController.class);
        if (shaker == null || !BlockHudAccess.canView(player, block.getLocation())) return null;
        Object vehicle=ItemCompatBridge.INSTANCE.rootVehicle(player);
        var obstruction=entities<=0?null:world.rayTraceEntities(eye,direction,entities,0,actor->actor!=player&&selectable(actor,vehicle));
        if(obstruction!=null&&obstruction.getHitPosition().distanceSquared(eye.toVector())<hit.getHitPosition().distanceSquared(eye.toVector()))return null;
        return shaker.ingredientHint();
    }
    private boolean selectable(Entity actor,Object vehicle){
        if(!Bukkit.isOwnedByCurrentRegion(actor))return false;
        return ItemCompatBridge.INSTANCE.selectableEntity(actor,vehicle);
    }
    public static Component ingredients(List<ItemStack> items,CocktailIngredients definitions){
        Component result=Component.empty();
        for(var item:items){if(!result.equals(Component.empty()))result=result.append(Component.text("\ue001").font(FONT));
            var definition=definitions.get(Items.id(item));result=result.append(material(TavernDataComponents.effectiveName(item),definition==null?-1:definition.color()));}
        return result;
    }
    // Source defaults all have color tags; uncolored operator additions fall back to their names.
    static Component material(Component name,int color){return color<0?name.color(NamedTextColor.GRAY):ItemCompatBridge.INSTANCE.noShadow(Component.text("\ue000").font(FONT).color(TextColor.color(color)));}
    private void retire(View view,boolean clearActionBar){
        views.remove(view.player.getUniqueId(),view);
        if(!view.shown)return;
        setShown(view,false);
        if(!clearActionBar)return;
        Runnable clear=()->{if(!views.containsKey(view.player.getUniqueId())&&Bukkit.getPlayer(view.player.getUniqueId())==view.player)view.player.sendActionBar(Component.empty());};
        if(Bukkit.isOwnedByCurrentRegion(view.player))clear.run();else SafeScheduler.runEntity(Bukkit.getPluginManager().getPlugin("CraftEngine"),view.player,clear);
    }
    @Override public void close(){
        closed=true;
        AutoCloseable handle=tickHandle;
        tickHandle=null;
        if(handle!=null)try{handle.close();}catch(Exception ignored){}
        List<View> old=List.copyOf(views.values());
        views.clear();
        for(var view:old)retire(view,true);
        shownCount.set(0);
    }
}
