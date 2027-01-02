package ict.minesunshineone.tavern.effect;

import ict.minesunshineone.tavern.api.TooltipBonusProvider;
import net.kaleidoscope.lib.effect.EffectCategory;
import net.kaleidoscope.lib.effect.EffectService;
import net.kaleidoscope.lib.effect.LivingEffects;
import net.kaleidoscope.lib.effect.TrackedLivingEffect;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.plugin.ConfigValues;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import java.util.*;

public final class TavernEffects extends LivingEffects implements AutoCloseable {
    public static final double HIGH_HEELS_HEIGHT=.5,LONG_REACH_DISTANCE=3;
    private static final String PREFIX = "kaleidoscope_tavern:";
    private static final String TIPSY = PREFIX + "slightly_tipsy";
    private static final Set<String> IDS = Set.of(TIPSY, PREFIX + "high_heels", PREFIX + "grass_stealth",
            PREFIX + "vision", PREFIX + "bloody_mary", PREFIX + "ardent_heat", PREFIX + "long_reach", PREFIX + "tomb_raider",
            PREFIX + "xp_drain", PREFIX + "upside_down", PREFIX + "zenith", PREFIX + "shriek_attack");
    private static final Set<String> INSTANT_IDS = Set.of(PREFIX + "upside_down", PREFIX + "zenith", PREFIX + "shriek_attack");
    private static final Set<String> FULL_IDS=IDS.stream().filter(id->!id.equals(GrassStealth.EFFECT)&&!id.equals(TIPSY)).collect(java.util.stream.Collectors.toUnmodifiableSet());
    private static final List<TooltipBonusProvider> EXTRA_TOOLTIP_BONUSES = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final Map<String, Integer> EXTRA_COLORS = new java.util.concurrent.ConcurrentHashMap<>();

    public static AutoCloseable registerTooltipBonusProvider(TooltipBonusProvider provider) {
        Objects.requireNonNull(provider, "provider");
        EXTRA_TOOLTIP_BONUSES.add(provider);
        return () -> EXTRA_TOOLTIP_BONUSES.remove(provider);
    }

    public static AutoCloseable registerEffectColor(String effectId, int rgb) {
        Objects.requireNonNull(effectId, "effectId");
        EXTRA_COLORS.put(effectId, rgb);
        return () -> EXTRA_COLORS.remove(effectId, rgb);
    }
    private record Reach(double perLevel, double maximum) {
        static final Reach DEFAULT = new Reach(LONG_REACH_DISTANCE, -1);
        double amount(int amplifier) {
            if (amplifier < 0) return 0;
            double amount = perLevel * (amplifier + 1);
            return maximum < 0 ? amount : Math.min(maximum, amount);
        }
    }
    private volatile Reach reachPolicy = Reach.DEFAULT;

    private Reach readReach() {
        var config = plugin.getConfig();
        var log = plugin.getLogger();
        return new Reach(
                ConfigValues.number(config, log, "long-reach.per-level", Reach.DEFAULT.perLevel, reachPolicy.perLevel, 0, 64),
                ConfigValues.number(config, log, "long-reach.maximum", Reach.DEFAULT.maximum, reachPolicy.maximum, -1, 64));
    }

    public void reloadReach() {
        Reach next = readReach();
        if (!next.equals(reachPolicy)) {
            reachPolicy = next;
            refreshActiveEffects();
        }
    }

    private final Set<UUID> bloodyMaryHolders = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Set<UUID> tombRaiderHolders = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final TrackedLivingEffect tipsyProjection;
    private final ExperienceDrain experience;
    private final Vision vision;
    private final GrassStealth grass;
    private final ArdentHeat ardent;
    private final BloodyMary bloody;
    private final TombRaider tomb;
    private final Zenith zenith;
    private final InstantWaves waves;

    public TavernEffects(AddonPlugin plugin) {
        super(plugin, plugin.namespace());
        reachPolicy = readReach();
        tipsyProjection = new TrackedLivingEffect(plugin, "tipsy_prediction/tracked_v1");
        var created=new ArrayList<AutoCloseable>();
        try {
            experience=new ExperienceDrain(plugin,this);created.add(experience);
            vision=new Vision(plugin,this);created.add(vision);
            grass=new GrassStealth(plugin,this);created.add(grass);
            ardent=new ArdentHeat(plugin,this);created.add(ardent);
            bloody=new BloodyMary(plugin,this);created.add(bloody);
            tomb=new TombRaider(plugin,this);created.add(tomb);
            zenith=new Zenith(plugin);created.add(zenith);
            waves=new InstantWaves(plugin);created.add(waves);
        } catch(RuntimeException|Error failure) {
            // A later native binding failure must not leave earlier transformers or listeners active.
            for(var resource:created.reversed())try{resource.close();}catch(Exception|LinkageError cleanup){failure.addSuppressed(cleanup);}
            throw failure;
        }
    }
    @Override public EffectCategory effectCategory(String id) {
        return switch (id) {
            case TIPSY, PREFIX + "upside_down", PREFIX + "zenith" -> EffectCategory.NEUTRAL;
            default -> EffectCategory.BENEFICIAL;
        };
    }
    @Override public Set<String> fullySupportedIds(){return FULL_IDS;}
    public boolean grassHidesModel(LivingEntity actor){return actor instanceof Player&&grass.hidden(actor,actor.getWorld());}
    @Override public void start() {tipsyProjection.start();grass.start();super.start();}
    int effectLevel(LivingEntity entity,String id) { return amplifier(entity,id); }
    public static void addTooltipBonuses(String id,int amplifier,List<net.kaleidoscope.lib.effect.EffectTooltipText.Bonus> bonuses){
        switch(id){
            case PREFIX+"high_heels"->bonuses.add(new net.kaleidoscope.lib.effect.EffectTooltipText.Bonus("attribute.name.step_height",HIGH_HEELS_HEIGHT*(amplifier+1),0));
            case PREFIX+"long_reach" -> {
                var plugin = KaleidoscopeTavernPlugin.instance();
                var effects = plugin == null ? null : plugin.effects();
                double amount = (effects == null ? Reach.DEFAULT : effects.reachPolicy).amount(amplifier);
                bonuses.add(new net.kaleidoscope.lib.effect.EffectTooltipText.Bonus("attribute.name.block_interaction_range", amount, 0));
                bonuses.add(new net.kaleidoscope.lib.effect.EffectTooltipText.Bonus("attribute.name.entity_interaction_range", amount, 0));
            }
        }
        for (TooltipBonusProvider provider : EXTRA_TOOLTIP_BONUSES) {
            provider.addBonuses(id, amplifier, bonuses);
        }
    }
    void endArdentHeat(Player player){remove(player,ArdentHeat.EFFECT);}
    @Override protected int effectColor(String id){return color(id);}
    public static int color(String id) {
        return switch (id) {
            case TIPSY -> 0xFFD94A; case PREFIX + "high_heels" -> 0xE85BAA;
            case PREFIX + "grass_stealth" -> 0x71BDE7; case PREFIX + "vision" -> 0x408997;
            case PREFIX + "bloody_mary" -> 0xF73A36; case PREFIX + "ardent_heat" -> 0xFF6B35;
            case PREFIX + "long_reach" -> 0x8B6914; case PREFIX + "tomb_raider" -> 0xDAA520;
            case PREFIX + "xp_drain" -> 0x7CFC00; case PREFIX + "upside_down" -> 0x9B59B6;
            case PREFIX + "zenith" -> 0x87CEEB; case PREFIX + "shriek_attack" -> 0x0D4C4A;
            default -> {
                Integer registered = EXTRA_COLORS.get(id);
                if (registered != null) yield registered;
                var def = EffectService.instance().definition(id);
                yield def != null && def.rgbColor() >= 0 ? def.rgbColor() : 0x385DC6;
            }
        };
    }
    protected Set<String> supported() { return IDS; }
    public boolean instant(String id) { return INSTANT_IDS.contains(id); }
    boolean hasBloodyMaryHolders() { return !bloodyMaryHolders.isEmpty(); }
    boolean hasTombRaiderHolders() { return !tombRaiderHolders.isEmpty(); }
    protected void departed(LivingEntity player) {
        UUID id = player.getUniqueId();
        bloodyMaryHolders.remove(id);
        tombRaiderHolders.remove(id);
        tipsyProjection.departed(player); waves.departed(player);grass.departed(player); vision.departed(player);experience.departed(player);
    }
    @EventHandler public void effectWorld(PlayerChangedWorldEvent event){experience.departed(event.getPlayer());vision.departed(event.getPlayer());grass.changedWorld(event.getPlayer());}

    @Override
    protected void changed(LivingEntity player) {
        UUID id = player.getUniqueId();
        if (has(id, BloodyMary.EFFECT)) bloodyMaryHolders.add(id); else bloodyMaryHolders.remove(id);
        if (has(id, TombRaider.EFFECT)) tombRaiderHolders.add(id); else tombRaiderHolders.remove(id);
        if (player instanceof Player) tipsyProjection.update(player, has(player, TIPSY));
        vision.changed(player);
        grass.changed(player);
        experience.changed(player);
        attribute(player, TavernAttributes.STEP_HEIGHT, "high_heels", HIGH_HEELS_HEIGHT * (amplifier(player, PREFIX + "high_heels") + 1));
        double reach = reachPolicy.amount(amplifier(player, PREFIX + "long_reach"));
        attribute(player, TavernAttributes.BLOCK_INTERACTION_RANGE, "long_reach_block", reach);
        attribute(player, TavernAttributes.ENTITY_INTERACTION_RANGE, "long_reach_entity", reach);
    }

    @Override
    protected void tick(LivingEntity player, int tick) {
        experience.tick(player);
        int visionRemaining = remaining(player, Vision.EFFECT);
        if (visionRemaining > 0) vision.tick(player, visionRemaining);
        int grassRemaining = remaining(player, GrassStealth.EFFECT);
        if (grassRemaining > 0) grass.tick(player, grassRemaining);
        if (player instanceof Player human) {
            int ardentRemaining = remaining(player, ArdentHeat.EFFECT);
            if (ardentRemaining > 0) ardent.tick(human, ardentRemaining);
        }
    }

    @Override
    protected void performInstant(LivingEntity player, String id, int amplifier) {
        switch(id){case PREFIX+"zenith"->zenith.apply(player);case PREFIX+"upside_down"->waves.upsideDown(player);case PREFIX+"shriek_attack"->waves.shriek(player);
            default->throw new IllegalArgumentException("Unknown instant tavern effect: "+id);}
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void target(EntityTargetLivingEntityEvent event) {
        if(!grass.hasHolders()) return;
        if(event.getEntity() instanceof LivingEntity&&Bukkit.isOwnedByCurrentRegion(event.getEntity())&&event.getTarget()!=null&&grass.hidden(event.getTarget(),event.getEntity().getWorld()))event.setCancelled(true);
    }

    @Override public void close() {
        bloodyMaryHolders.clear();
        tombRaiderHolders.clear();
        try(var xp=experience;var sight=vision;var stealth=grass;var collision=ardent;var blood=bloody;var disarming=tomb;var summit=zenith;var instant=waves;var tipsy=tipsyProjection){
            // Preserve shutdown order while attempting every native cleanup after a failure.
        }finally{super.close();}
    }
}
