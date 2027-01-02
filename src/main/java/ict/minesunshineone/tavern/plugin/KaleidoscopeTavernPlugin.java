package ict.minesunshineone.tavern.plugin;
import ict.minesunshineone.tavern.TavernIds;

import ict.minesunshineone.tavern.api.BarrelUseHandler;
import ict.minesunshineone.tavern.api.DrinkShatterHandler;
import ict.minesunshineone.tavern.api.DrinkWaterPolicy;
import ict.minesunshineone.tavern.api.StoolVariantExtension;
import ict.minesunshineone.tavern.api.TapSink;
import ict.minesunshineone.tavern.item.DrinkTooltips;

import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.block.WorkstationController;
import ict.minesunshineone.tavern.block.entity.PressingTubController;
import ict.minesunshineone.tavern.block.entity.BarrelController;
import ict.minesunshineone.tavern.block.entity.ShakerController;
import ict.minesunshineone.tavern.block.entity.TapController;
import ict.minesunshineone.tavern.item.TavernListener;
import ict.minesunshineone.tavern.item.ShakerListener;
import ict.minesunshineone.tavern.item.ShakerItemBehavior;
import ict.minesunshineone.tavern.item.VanillaBottleListener;
import ict.minesunshineone.tavern.item.MolotovManager;
import ict.minesunshineone.tavern.item.MolotovListener;
import ict.minesunshineone.tavern.effect.TavernEffects;
import ict.minesunshineone.tavern.recipe.BarrelRecipes;
import ict.minesunshineone.tavern.recipe.BarrelRecipe;
import ict.minesunshineone.tavern.recipe.BrewingSettings;
import ict.minesunshineone.tavern.recipe.BarrelFluids;
import ict.minesunshineone.tavern.recipe.CocktailIngredients;
import ict.minesunshineone.tavern.recipe.PressingRecipes;
import ict.minesunshineone.tavern.block.behavior.PressingTubBehavior;
import ict.minesunshineone.tavern.block.behavior.TavernBreakDropsListener;
import ict.minesunshineone.tavern.block.dispenser.PressingTubDispenser;
import ict.minesunshineone.tavern.block.behavior.TapBehavior;
import ict.minesunshineone.tavern.recipe.TapSources;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import ict.minesunshineone.tavern.block.behavior.BarrelBehavior;
import ict.minesunshineone.tavern.block.behavior.BarrelEvents;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.util.Key;
import ict.minesunshineone.tavern.block.behavior.DrinkBehavior;
import ict.minesunshineone.tavern.block.behavior.DrinkEvents;
import ict.minesunshineone.tavern.item.DrinkItemBehavior;
import net.momirealms.craftengine.core.item.behavior.ItemBehaviors;
import net.momirealms.craftengine.core.block.entity.BlockEntity;

public class KaleidoscopeTavernPlugin extends AddonPlugin {
    private static volatile KaleidoscopeTavernPlugin instance;
    private final java.util.Set<ict.minesunshineone.tavern.block.behavior.ConnectionLifecycle> connectionUpdates=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final java.util.List<TapSink> tapSinks = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final java.util.List<BarrelUseHandler> barrelUseHandlers = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final java.util.List<java.util.function.Function<Key, String>> bottlePopSoundProviders = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final java.util.List<DrinkWaterPolicy> drinkWaterPolicies = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final java.util.List<DrinkShatterHandler> drinkShatterHandlers = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final java.util.List<net.kaleidoscope.lib.effect.EffectProfiles.LegacySecondProfile> extraLegacySecondProfiles = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final java.util.List<String> extraConsumableNamespaces = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final java.util.List<net.kaleidoscope.lib.recipe.RecipeHub.Station> extraRecipeStations = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final java.util.List<Runnable> extraShapeUnloadHooks = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final java.util.List<java.util.function.Consumer<org.bukkit.command.CommandSender>> extraStatusProviders = new java.util.concurrent.CopyOnWriteArrayList<>();
    public static KaleidoscopeTavernPlugin instance() { return instance; }
    private ict.minesunshineone.tavern.compat.ItemLabels itemLabels;
    private net.kaleidoscope.lib.recipe.SourceRecipeDiscovery recipeDiscovery;
    private TavernEffects effects;
    private ict.minesunshineone.tavern.block.entity.Chalkboards chalkboards;
    private ict.minesunshineone.tavern.block.entity.TextBoards textBoards;
    public ict.minesunshineone.tavern.block.entity.Chalkboards chalkboards(){return chalkboards;}
    private ict.minesunshineone.tavern.item.WornStringLights wornLights;
    private ict.minesunshineone.tavern.item.StringLightMining lightMining;
    private net.kaleidoscope.lib.block.NativeShapeUnload shapeUnload;
    private volatile BrewingSettings brewingSettings = BrewingSettings.DEFAULT;
    private volatile boolean infiniteLavaFromTap = true;
    public BrewingSettings brewingSettings() { return brewingSettings; }
    public boolean infiniteLavaFromTap() { return infiniteLavaFromTap; }
    private BarrelRecipes barrelRecipes;
    private BarrelFluids barrelFluids;
    private CocktailIngredients cocktailIngredients;
    private DrinkTooltips drinkTooltips;
    private ShakerListener shakerListener;
    private ict.minesunshineone.tavern.block.dispenser.BottleDispenser bottleDispenser;
    private PressingTubDispenser pressingTubDispenser;
    private ict.minesunshineone.tavern.item.ShakerOverlay shakerOverlay;
    private net.kaleidoscope.lib.util.DeferredItemReturns drinkReturns;
    public net.kaleidoscope.lib.util.DeferredItemReturns drinkReturns(){return drinkReturns;}
    private net.kaleidoscope.lib.util.DeferredItemReturns foodReturns;
    public net.kaleidoscope.lib.util.DeferredItemReturns foodReturns(){return foodReturns;}
    private ict.minesunshineone.tavern.item.NpcDrinkConsumption npcDrinks;
    private PressingRecipes pressingRecipes;
    private TapSources tapSources;
    private ict.minesunshineone.tavern.block.behavior.StorageBlockShapes cabinetNative;
    private ict.minesunshineone.tavern.block.PaintingClientShapes paintingClientShapes;
    private ict.minesunshineone.tavern.block.behavior.PaintingShapes paintingShapes;
    public boolean lightShapesReady(){return cabinetNative!=null&&cabinetNative.lightStates()>0;}
    private ict.minesunshineone.tavern.block.entity.CircularRackParticles circularRackParticles;
    private ict.minesunshineone.tavern.block.entity.IncenseParticles incenseParticles;
    public ict.minesunshineone.tavern.block.entity.IncenseParticles incenseParticles(){return incenseParticles;}
    public ict.minesunshineone.tavern.block.entity.CircularRackParticles circularRackParticles(){return circularRackParticles;}
    private ict.minesunshineone.tavern.item.StoolSeats stoolSeats;
    private ict.minesunshineone.tavern.block.behavior.StoolNative stoolNative;
    private ict.minesunshineone.tavern.recipe.CabinetItems cabinetItems;
    public ict.minesunshineone.tavern.recipe.CabinetItems cabinetItems(){return cabinetItems;}
    private volatile MolotovManager molotovs;
    private ict.minesunshineone.tavern.crop.GrapeShapes grapeShapes;
    private ict.minesunshineone.tavern.worldgen.WildVineWorldgen grapeWorldgen;
    public MolotovManager molotovs() { return molotovs; }
    public TapSources tapSources() { return tapSources; }
    public PressingRecipes pressingRecipes() { return pressingRecipes; }
    public CocktailIngredients cocktailIngredients() { return cocktailIngredients; }
    public BarrelRecipes barrelRecipes() { return barrelRecipes; }

    public boolean barrelBrewingEnabled() { return features().enabled("barrel-brewing"); }
    private boolean specialBottlesEnabled() { return features().enabled("molotov-brewing"); }

    // Admission only. Old barrels must still resolve their recipe ID for ageing and pickup.
    public boolean allowsBrewing(BarrelRecipe recipe) {
        return barrelBrewingEnabled() && (recipe == null
                || (allowsBottleResult(recipe.result()) && recipe.allowed()));
    }

    public boolean allowsBottling(TapSources.Source source) {
        return allowsBottleResult(source.item()) && allowsBottleResult(source.block()) && source.allowed();
    }

    private boolean allowsBottleResult(String id) {
        return !TavernIds.MOLOTOV.equals(id) || specialBottlesEnabled();
    }

    public BarrelFluids barrelFluids() { return barrelFluids; }
    public TavernEffects effects() { return effects; }
    public ict.minesunshineone.tavern.item.StoolSeats stoolSeats() { return stoolSeats; }
    public ict.minesunshineone.tavern.block.behavior.StorageBlockShapes storageBlockShapes() { return cabinetNative; }
    public DrinkTooltips drinkTooltips() { return drinkTooltips; }
    public ict.minesunshineone.tavern.compat.ItemLabels itemLabels() { return itemLabels; }

    public java.util.List<TapSink> tapSinks() { return tapSinks; }

    public AutoCloseable registerTapSink(TapSink sink) {
        java.util.Objects.requireNonNull(sink, "sink");
        tapSinks.add(sink);
        return () -> tapSinks.remove(sink);
    }

    public AutoCloseable registerBarrelUseHandler(BarrelUseHandler handler) {
        java.util.Objects.requireNonNull(handler, "handler");
        barrelUseHandlers.add(handler);
        return () -> barrelUseHandlers.remove(handler);
    }

    public AutoCloseable registerBottlePopSound(java.util.function.Function<Key, String> provider) {
        java.util.Objects.requireNonNull(provider, "provider");
        bottlePopSoundProviders.add(provider);
        return () -> bottlePopSoundProviders.remove(provider);
    }

    public AutoCloseable registerDrinkWaterPolicy(DrinkWaterPolicy policy) {
        java.util.Objects.requireNonNull(policy, "policy");
        drinkWaterPolicies.add(policy);
        return () -> drinkWaterPolicies.remove(policy);
    }

    public AutoCloseable registerDrinkShatterHandler(DrinkShatterHandler handler) {
        java.util.Objects.requireNonNull(handler, "handler");
        drinkShatterHandlers.add(handler);
        return () -> drinkShatterHandlers.remove(handler);
    }

    public AutoCloseable registerStoolVariant(StoolVariantExtension extension) {
        return ict.minesunshineone.tavern.block.behavior.StoolBehavior.registerVariant(extension);
    }

    public AutoCloseable registerLegacySecondProfile(net.kaleidoscope.lib.effect.EffectProfiles.LegacySecondProfile profile) {
        java.util.Objects.requireNonNull(profile, "profile");
        extraLegacySecondProfiles.add(profile);
        return () -> extraLegacySecondProfiles.remove(profile);
    }

    public AutoCloseable registerConsumableNamespace(String namespace) {
        java.util.Objects.requireNonNull(namespace, "namespace");
        String prefix = namespace.endsWith(":") ? namespace : namespace + ":";
        extraConsumableNamespaces.add(prefix);
        return () -> extraConsumableNamespaces.remove(prefix);
    }

    public boolean isTrackedConsumableNamespace(String itemId) {
        if (itemId == null) return false;
        if (itemId.startsWith(namespace() + ":")) return true;
        for (String prefix : extraConsumableNamespaces) {
            if (itemId.startsWith(prefix)) return true;
        }
        return false;
    }

    public AutoCloseable registerExtraRecipeStation(net.kaleidoscope.lib.recipe.RecipeHub.Station station) {
        java.util.Objects.requireNonNull(station, "station");
        extraRecipeStations.add(station);
        if (isEnabled()) {
            registerTavernRecipeHub();
        }
        return () -> {
            extraRecipeStations.remove(station);
            if (isEnabled()) {
                registerTavernRecipeHub();
            }
        };
    }

    public void refreshRecipeHub() {
        if (isEnabled()) {
            registerTavernRecipeHub();
        }
    }

    public void refreshTooltips() {
        if (drinkTooltips != null) {
            drinkTooltips.reloadConfig();
        }
    }

    public AutoCloseable registerShapeUnloadHook(Runnable hook) {
        java.util.Objects.requireNonNull(hook, "hook");
        extraShapeUnloadHooks.add(hook);
        return () -> extraShapeUnloadHooks.remove(hook);
    }

    public AutoCloseable registerAdditionalStatusProvider(java.util.function.Consumer<org.bukkit.command.CommandSender> provider) {
        java.util.Objects.requireNonNull(provider, "provider");
        extraStatusProviders.add(provider);
        return () -> extraStatusProviders.remove(provider);
    }

    /** Pluggable shaker ingredient rhombus color lookup (-1 for non-colored item icons). */
    public int resolveShakerIngredientColor(org.bukkit.inventory.ItemStack item) {
        if (item == null || item.isEmpty() || cocktailIngredients == null) return -1;
        var definition = cocktailIngredients.get(net.kaleidoscope.lib.item.Items.id(item));
        return definition == null ? -1 : definition.color();
    }

    public boolean tryBarrelUse(org.bukkit.entity.Player player, BarrelController controller, org.bukkit.Location at) {
        for (BarrelUseHandler handler : barrelUseHandlers) {
            if (handler.onBarrelUse(player, controller, at)) return true;
        }
        return false;
    }

    public String bottlePopSound(Key profile) {
        for (var provider : bottlePopSoundProviders) {
            String sound = provider.apply(profile);
            if (sound != null && !sound.isEmpty()) return sound;
        }
        return "kaleidoscope_tavern:block.holder.pop";
    }

    public boolean retainDrinkWater(String itemId, boolean waterlogged, boolean manualPickup) {
        for (DrinkWaterPolicy policy : drinkWaterPolicies) {
            Boolean decision = policy.retainWater(itemId, waterlogged, manualPickup);
            if (decision != null) return decision;
        }
        return waterlogged;
    }

    public boolean handleDrinkShatter(org.bukkit.block.Block block, net.momirealms.craftengine.core.world.BlockPos pos, String itemId) {
        for (DrinkShatterHandler handler : drinkShatterHandlers) {
            if (handler.onShatter(block, pos, itemId)) return true;
        }
        return false;
    }
    public String namespace() { return "kaleidoscope_tavern"; }
    public String commandName() { return "kt"; }
    @Override protected boolean useManagedContentInstaller() { return true; }
    @Override
    protected java.util.List<String> requiredBlockPaths() {
        return java.util.List.of("barrel", "barrel_part", "pressing_tub", "bar_cabinet", "grape_crop");
    }

    @Override protected int requiredLibApiLevel() { return 18; }
    @Override protected int bstatsPluginId() { return 36050; }
    @Override
    protected net.kaleidoscope.lib.plugin.KaleidoscopeUpdateChecker.ReleaseTarget updateCheckTarget() {
        return new net.kaleidoscope.lib.plugin.KaleidoscopeUpdateChecker.ReleaseTarget(
                "森罗物语 · 酒馆",
                "KaleidoscopePluginStudio/KaleidoscopeTavern_Plugin",
                "https://www.minebbs.com/resources/kaleidoscope-tavern.19363/");
    }
    protected String recipeHubTitle() { return "森罗酒馆"; }
    protected java.util.List<String> recipeHubDescription() {
        return java.util.List.of("酒桶酿造、压榨桶踩踏、调酒器摇制与龙头采集");
    }
    protected void registerExtraRecipeStations(java.util.List<net.kaleidoscope.lib.recipe.RecipeHub.Station> stations) { }
    private void registerTavernRecipeHub() {
        var stations = new java.util.ArrayList<net.kaleidoscope.lib.recipe.RecipeHub.Station>();
        ict.minesunshineone.tavern.recipe.TavernRecipeHub.registerBaseStations(this, stations);
        registerExtraRecipeStations(stations);
        stations.addAll(extraRecipeStations);
        registerRecipeHub(recipeHubTitle(), "kaleidoscope_tavern:barrel", recipeHubDescription(), stations);
    }
    private ict.minesunshineone.tavern.compat.SourceDrinkEffectProfiles sourceDrinkEffects;
    @Override protected net.kaleidoscope.lib.effect.EffectProfiles.LegacySecondProfile legacySecondProfiles() {
        return (path, item, profile) -> {
            if (sourceDrinkEffects != null && sourceDrinkEffects.matches(path, item, profile)) {
                return true;
            }
            for (var extra : extraLegacySecondProfiles) {
                if (extra.matches(path, item, profile)) return true;
            }
            return false;
        };
    }
    @Override public void onLoad() {
        instance = this;
        checkDuplicatePluginJars();
        super.onLoad();
        try {
            sourceDrinkEffects = ict.minesunshineone.tavern.compat.SourceDrinkEffectProfiles.load(
                    getDataFolder().toPath().getParent().resolve("CraftEngine/resources/"+namespace()), getResource("pack.zip"));
        } catch (java.io.IOException error) { throw new IllegalStateException("Cannot read the built-in drink effect schema", error); }
        net.kaleidoscope.lib.consumption.ConsumptionGuards.register(namespace(),getName());
        try{int count=ict.minesunshineone.tavern.compat.GrapeSoilMigration.apply(getDataFolder().toPath().getParent().resolve("CraftEngine/resources/"+namespace()));if(count>0)getLogger().info("Restored source grape soil selectors; original configuration backed up.");}
        catch(java.io.IOException error){throw new IllegalStateException("Cannot migrate grape soils; original configuration retained",error);}
        try{int count=ict.minesunshineone.tavern.compat.ShakerMigration.apply(getDataFolder().toPath().getParent().resolve("CraftEngine/resources/"+namespace()),getResource("pack.zip"));if(count>0)getLogger().info("Migrated "+count+" legacy shaker bindings/recognized consume events; original configurations backed up.");}
        catch(java.io.IOException error){throw new IllegalStateException("Cannot migrate shaker definitions; original configuration preserved",error);}
        try {
            int count=ict.minesunshineone.tavern.compat.BarCabinetMigration.apply(getDataFolder().toPath().getParent().resolve("CraftEngine/resources/"+namespace()),getResource("pack.zip"));
            if(count>0)getLogger().info("Migrated "+count+" base furniture placements/painting definitions; preserved legacy furniture and storage with byte-exact configuration backups.");
        } catch(java.io.IOException error){throw new IllegalStateException("Cannot migrate base furniture placements; original configuration preserved",error);}
        try{int count=ict.minesunshineone.tavern.compat.LightMiningMigration.apply(getDataFolder().toPath().getParent().resolve("CraftEngine/resources/"+namespace()));if(count>0)getLogger().info("Connected native mining for "+count+" lamp definitions; existing events and configuration backups retained.");}
        catch(java.io.IOException error){throw new IllegalStateException("Cannot migrate lamp mining; original configuration retained",error);}
    }
    @Override protected void registerCommands() {
        getLifecycleManager().registerEventHandler(io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(commandName(),"酒馆配方与管理",java.util.List.of("ktavern"),new io.papermc.paper.command.brigadier.BasicCommand() {
                @Override public void execute(io.papermc.paper.command.brigadier.CommandSourceStack source,String[] args) {executeCommand(source.getSender(),commandName(),args);}
                @Override public java.util.Collection<String> suggest(io.papermc.paper.command.brigadier.CommandSourceStack source,String[] args) {return completeCommand(source.getSender(),args);}
            });
            event.registrar().register(commandName() + "recipe","打开酒馆配方图鉴",java.util.List.of(),recipeBrowserCommand());
        });
    }
    @Override protected java.util.Set<String> additionalStations() { return java.util.Set.of("barrel", "pressing_tub", "tap"); }
    @Override protected void additionalStatus(org.bukkit.command.CommandSender sender) {
        long drinks = net.momirealms.craftengine.bukkit.api.CraftEngineBlocks.loadedBlocks().values().stream()
                .filter(block -> block.defaultState().behavior().getFirst(DrinkBehavior.class) != null).count();
        sender.sendMessage("CE酒桶配方=" + barrelRecipes.all().size() + ", 压汁桶配方=" + pressingRecipes.all().size() + ", 已加载饮品/容器方块=" + drinks);
        if (grapeWorldgen != null) sender.sendMessage("葡萄自然生成配置=" + grapeWorldgen.profileCount() + ", 原生树记录=" + grapeWorldgen.boundTreeCount() + ", 就绪=" + grapeWorldgen.generationReady());
        if (cabinetNative != null) sender.sendMessage("灯串原生轮廓绑定="+cabinetNative.lightStates()+"状态；持续挖掘就绪="+(lightMining!=null&&lightMining.ready()));
        for (var provider : extraStatusProviders) provider.accept(sender);
    }
    @Override protected java.util.List<String> additionalRecipeDescriptions(String station) {
        var descriptions = new java.util.ArrayList<String>();
        if (pressingRecipes != null && (station.equals("all") || station.equals("pressing_tub"))) descriptions.addAll(pressingRecipes.all().stream()
                .filter(recipe -> recipe.allowed(barrelFluids.empty("minecraft:bucket", recipe.fluid(), 1000)))
                .map(recipe -> "pressing_tub: " + String.join("/", recipe.ingredients()) + " ×1 → " + recipe.fluid() + " " + recipe.amount() + " mB；跳踩压汁，满1000 mB后用容器取出").toList());
        if (barrelRecipes != null && (station.equals("all") || station.equals("barrel"))) descriptions.addAll(barrelRecipes.all().stream().filter(this::allowsBrewing).map(recipe -> "barrel: " + recipe.fluid() + " " + brewingSettings.barrel().capacityMb() + " mB + "
                + String.join(" + ", recipe.ingredients().stream().map(group -> String.join("/", group)).toList())
                + " → " + recipe.result() + " ×最少一槽数量（纯液体为16）；出酒容器=" + String.join("/", recipe.carriers())).toList());
        return java.util.List.copyOf(descriptions);
    }
    public WorkstationController createController(BlockEntity entity, String station) {
        return switch (station) {
            case "pressing_tub" -> new PressingTubController(entity, this);
            case "barrel" -> new BarrelController(entity, this);
            case "shaker" -> new ShakerController(entity, this);
            case "tap" -> new TapController(entity, this);
            default -> new WorkstationController(entity, this, station);
        };
    }

    @Override
    public void onEnable() {
        var content=getDataFolder().toPath().getParent().resolve("CraftEngine/resources/"+namespace());
        try{int labels=ict.minesunshineone.tavern.compat.ItemLabels.migrate(content,getResource("pack.zip"));if(labels>0)getLogger().info("Filled "+labels+" missing item labels/use components; custom names/configuration backups retained.");}
        catch(java.io.IOException error){getLogger().log(java.util.logging.Level.WARNING,"Cannot migrate item labels; original configuration retained",error);}
        try{int count=applyConsumptionGuards(content,java.util.Set.of(namespace()),namespace());if(count>0)getLogger().info("Protected "+count+" Tavern consumables with CE provider guards; original files backed up.");}
        catch(java.io.IOException error){throw new IllegalStateException("Cannot migrate Tavern consumption guards; original configuration retained",error);}
        super.onEnable();
        if (!isEnabled()) return;
        ict.minesunshineone.tavern.crop.GrapeShapes.registerCrops(this);
        var clientShapes = net.kaleidoscope.lib.block.ClientShapes.instance();
        manage(clientShapes.registerBlock(this, TavernIds.SHAKER));
        manage(clientShapes.register(this,
                ict.minesunshineone.tavern.block.behavior.StringLightsBehavior.class,
                ict.minesunshineone.tavern.block.behavior.BarCabinetBehavior.class,
                PressingTubBehavior.class,
                DrinkBehavior.class,
                BarrelBehavior.class,
                ict.minesunshineone.tavern.block.behavior.GlasswareHolderBehavior.class,
                ict.minesunshineone.tavern.block.behavior.BottleRackBehavior.class,
                ict.minesunshineone.tavern.block.behavior.IncenseBehavior.class,
                ict.minesunshineone.tavern.block.behavior.StoolBehavior.class,
                ict.minesunshineone.tavern.block.behavior.SofaBehavior.class,
                ict.minesunshineone.tavern.block.behavior.TableBehavior.class,
                ict.minesunshineone.tavern.block.behavior.TapBehavior.class,
                ict.minesunshineone.tavern.block.behavior.GrapeCropBehavior.class,
                ict.minesunshineone.tavern.block.behavior.WildGrapevineBehavior.class,
                ict.minesunshineone.tavern.block.behavior.TrellisBehavior.class,
                ict.minesunshineone.tavern.block.behavior.StepladderBehavior.class,
                ict.minesunshineone.tavern.block.behavior.PendantLampBehavior.class));
        recipeDiscovery = new net.kaleidoscope.lib.recipe.SourceRecipeDiscovery(this, namespace());
        getServer().getPluginManager().registerEvents(recipeDiscovery, this);
        itemLabels=new ict.minesunshineone.tavern.compat.ItemLabels(this);itemLabels.start();
        chalkboards=new ict.minesunshineone.tavern.block.entity.Chalkboards(this);
        textBoards=new ict.minesunshineone.tavern.block.entity.TextBoards(this);
        net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviors.register(Key.of("kaleidoscope_tavern:text_board"),(definition,section)->textBoards.template(definition));
        net.momirealms.craftengine.core.loot.entry.LootEntryContainers.register(Key.of("kaleidoscope_tavern:text_board"),ict.minesunshineone.tavern.block.entity.TextBoards.Drops::new);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:board_anchor"),(block,section)->new ict.minesunshineone.tavern.block.behavior.BoardAnchorBehavior(block));
        net.momirealms.craftengine.core.loot.entry.LootEntryContainers.register(Key.of("kaleidoscope_tavern:board_anchor"),ict.minesunshineone.tavern.block.entity.BoardAnchorDrops::new);
        getServer().getPluginManager().registerEvents(new ict.minesunshineone.tavern.block.behavior.BoardAnchorEvents(),this);
        net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviors.register(Key.of("kaleidoscope_tavern:chalkboard"),(definition,section)->chalkboards.template(definition));
        net.momirealms.craftengine.core.loot.entry.LootEntryContainers.register(Key.of("kaleidoscope_tavern:chalkboard_group"),ict.minesunshineone.tavern.block.entity.Chalkboards.Drops::new);
        getServer().getPluginManager().registerEvents(chalkboards,this);
        cabinetItems=new ict.minesunshineone.tavern.recipe.CabinetItems(this);registerManagedParser(cabinetItems);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:bar_cabinet"),(block,section)->new ict.minesunshineone.tavern.block.behavior.BarCabinetBehavior(block,this,section));
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:cellar_cabinet"),(block,section)->new ict.minesunshineone.tavern.block.behavior.CellarCabinetBehavior(block,this,section));
        circularRackParticles=new ict.minesunshineone.tavern.block.entity.CircularRackParticles(this);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:bottle_rack"),(block,section)->new ict.minesunshineone.tavern.block.behavior.BottleRackBehavior(block,this,section));
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:glassware_holder"),(block,section)->new ict.minesunshineone.tavern.block.behavior.GlasswareHolderBehavior(block,this));
        cabinetNative=new ict.minesunshineone.tavern.block.behavior.StorageBlockShapes();getServer().getPluginManager().registerEvents(cabinetNative,this);
        stoolSeats=new ict.minesunshineone.tavern.item.StoolSeats(this);getServer().getPluginManager().registerEvents(stoolSeats,this);
        incenseParticles=new ict.minesunshineone.tavern.block.entity.IncenseParticles(this);
        ict.minesunshineone.tavern.block.entity.IncenseController.validate();
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:stool"),(block,section)->new ict.minesunshineone.tavern.block.behavior.StoolBehavior(block,stoolSeats,section));
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:sofa"),(block,section)->{var sofa=new ict.minesunshineone.tavern.block.behavior.SofaBehavior(block,stoolSeats,section);if(sofa.connectionUpdates()!=null)connectionUpdates.add(sofa.connectionUpdates());return sofa;});
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:bar_counter"),(block,section)->{var counter=new ict.minesunshineone.tavern.block.behavior.BarCounterBehavior(block,this);connectionUpdates.add(counter);return counter;});
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:stepladder"),ict.minesunshineone.tavern.block.behavior.StepladderBehavior::new);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:table"),(block,section)->{var table=new ict.minesunshineone.tavern.block.behavior.TableBehavior(block,this);connectionUpdates.add(table);return table;});
        getServer().getPluginManager().registerEvents(new org.bukkit.event.Listener(){
            @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.MONITOR)
            public void reload(net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent event){
                connectionUpdates.removeIf(behavior->{behavior.clearPending(true);return !behavior.currentDefinition();});
                ict.minesunshineone.tavern.block.entity.BottleStorageController.refreshAll();
                ict.minesunshineone.tavern.block.entity.GlasswareHolderController.refreshAll();
                ict.minesunshineone.tavern.block.entity.BarCabinetController.refreshAll();
            }
        },this);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:pendant_lamp"),ict.minesunshineone.tavern.block.behavior.PendantLampBehavior::new);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:incense"),(block,section)->new ict.minesunshineone.tavern.block.behavior.IncenseBehavior(block,this,section));
        stoolNative=new ict.minesunshineone.tavern.block.behavior.StoolNative();getServer().getPluginManager().registerEvents(stoolNative,this);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:trellis"), ict.minesunshineone.tavern.block.behavior.TrellisBehavior::new);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:grape_crop"), ict.minesunshineone.tavern.block.behavior.GrapeCropBehavior::new);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:wild_grapevine"), ict.minesunshineone.tavern.block.behavior.WildGrapevineBehavior::new);
        grapeShapes = new ict.minesunshineone.tavern.crop.GrapeShapes();
        getServer().getPluginManager().registerEvents(grapeShapes, this);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:source_painting"), ict.minesunshineone.tavern.block.behavior.PaintingBlockBehavior::new);
        paintingShapes = new ict.minesunshineone.tavern.block.behavior.PaintingShapes();
        getServer().getPluginManager().registerEvents(paintingShapes, this);
        paintingClientShapes = new ict.minesunshineone.tavern.block.PaintingClientShapes(this);
        getServer().getPluginManager().registerEvents(paintingClientShapes, this);
        shapeUnload=new net.kaleidoscope.lib.block.NativeShapeUnload(()->{if(lightMining!=null)lightMining.suspend();for(Runnable hook:extraShapeUnloadHooks)hook.run();},cabinetNative::close,stoolNative::close,grapeShapes::close,paintingShapes::close);
        grapeWorldgen = new ict.minesunshineone.tavern.worldgen.WildVineWorldgen(this);
        registerManagedParser(grapeWorldgen);
        getServer().getPluginManager().registerEvents(grapeWorldgen, this);
        grapeWorldgen.install();
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:string_lights"), (block, section) -> new ict.minesunshineone.tavern.block.behavior.StringLightsBehavior(block));
        net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviors.register(Key.of("kaleidoscope_tavern:string_lights"),
                (definition, section) -> new ict.minesunshineone.tavern.block.behavior.StringLightsFurniture(definition, this));
        ItemBehaviors.register(Key.of("kaleidoscope_tavern:string_lights"), (pack, path, id, section) -> new ict.minesunshineone.tavern.item.StringLightsItemBehavior(this,
                net.momirealms.craftengine.bukkit.item.behavior.FurnitureItemBehavior.FACTORY.create(pack, path, id, section)));
        ItemBehaviors.register(Key.of("kaleidoscope_tavern:sandwich_board"),(pack,path,id,section)->new ict.minesunshineone.tavern.item.SandwichBoardItemBehavior(this,net.momirealms.craftengine.bukkit.item.behavior.FurnitureItemBehavior.FACTORY.create(pack,path,id,section)));
        getServer().getPluginManager().registerEvents(new ict.minesunshineone.tavern.block.behavior.StringLightsEvents(), this);
        lightMining=new ict.minesunshineone.tavern.item.StringLightMining(this);
        wornLights=new ict.minesunshineone.tavern.item.WornStringLights(this);wornLights.start();
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:barrel"), (block, section) -> new BarrelBehavior(block, this));
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:drink"), (block, section) -> new DrinkBehavior(block, this, section.getInt("max_count", 1), section.getBoolean("bottled", false),
                section.getString("stored_item", ""), section.getBoolean("populate_default", true)));
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:pressing_tub"), (block, section) -> new PressingTubBehavior(block, this));
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:tap"), (block, section) -> new TapBehavior(block, this));
        ItemBehaviors.register(Key.of("kaleidoscope_tavern:drink"), (pack, path, id, section) -> new DrinkItemBehavior(section.getNonNullIdentifier("block"), section.getBoolean("drinkable", true)));
        ItemBehaviors.register(Key.of(TavernIds.SHAKER), (pack, path, id, section) -> new ShakerItemBehavior(section.getNonNullIdentifier("block"), this));
        getServer().getPluginManager().registerEvents(new BarrelEvents(), this);
        getServer().getPluginManager().registerEvents(new DrinkEvents(this), this);
        getServer().getPluginManager().registerEvents(new VanillaBottleListener(this), this);
        bottleDispenser=new ict.minesunshineone.tavern.block.dispenser.BottleDispenser(this);
        registerBlockShape(TavernIds.PRESSING_TUB, PressingTubBehavior::boxes, true);
        getServer().getPluginManager().registerEvents(new TavernBreakDropsListener(), this);
        pressingTubDispenser = new PressingTubDispenser(this);
        effects = new TavernEffects(this);
        effects.start();
        barrelRecipes = new BarrelRecipes(this);
        barrelFluids = new BarrelFluids(this);
        cocktailIngredients = new CocktailIngredients(this);
        pressingRecipes = new PressingRecipes(this);
        tapSources = new TapSources(this);
        registerManagedParser(barrelRecipes);
        registerManagedParser(barrelFluids);
        manage(barrelFluids.shareStorage());
        net.kaleidoscope.lib.plugin.IntegrationStatus.register(this, "液体容器", barrelFluids::sharingStatus);
        net.kaleidoscope.lib.plugin.IntegrationStatus.register(this, "酿造", () -> "酒桶配方 " + barrelRecipes.all().size() + "，酒头接收器 " + tapSinks.size());
        registerManagedParser(cocktailIngredients);
        registerManagedParser(pressingRecipes);
        registerManagedParser(tapSources);
        drinkTooltips=new DrinkTooltips(this);
        shakerListener = new ShakerListener(this);
        drinkReturns = new net.kaleidoscope.lib.util.DeferredItemReturns(this,getDataFolder().toPath().resolve("pending-glassware-v1.tsv"));
        foodReturns = new net.kaleidoscope.lib.util.DeferredItemReturns(this,getDataFolder().toPath().resolve("pending-food-containers-v1.tsv"));
        getServer().getPluginManager().registerEvents(shakerListener, this);
        shakerOverlay=new ict.minesunshineone.tavern.item.ShakerOverlay(this);shakerOverlay.start();
        net.kaleidoscope.lib.hud.BlockHudService.instance().register(this, new ict.minesunshineone.tavern.item.TavernBlockHud(this));
        TavernListener listener = new TavernListener(this);
        registerConsumption(listener::consume);
        npcDrinks=new ict.minesunshineone.tavern.item.NpcDrinkConsumption(this, shakerListener::nativeUseTick);npcDrinks.install();
        molotovs = new MolotovManager(this);
        molotovs.start();
        getServer().getPluginManager().registerEvents(new MolotovListener(this), this);
        registerTavernRecipeHub();
    }

    private void checkDuplicatePluginJars() {
        java.nio.file.Path pluginsDir = getDataFolder().toPath().getParent();
        if (pluginsDir == null || !java.nio.file.Files.isDirectory(pluginsDir)) {
            return;
        }
        java.util.List<String> matching = new java.util.ArrayList<>();
        String selfName = getName();
        try (java.util.stream.Stream<java.nio.file.Path> entries = java.nio.file.Files.list(pluginsDir)) {
            for (java.nio.file.Path entry : entries.sorted().toList()) {
                if (!java.nio.file.Files.isRegularFile(entry)) {
                    continue;
                }
                String fileName = entry.getFileName().toString();
                if (!fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".jar")) {
                    continue;
                }
                if (jarDeclaresPluginName(entry, selfName)) {
                    matching.add(fileName);
                }
            }
        } catch (java.io.IOException ignored) {
            return;
        }
        if (matching.size() > 1) {
            getLogger().severe("================================================================");
            getLogger().severe("[冲突告警] 检测到同命名空间的合并扩展酒馆插件共存：" + String.join(" / ", matching));
            getLogger().severe("二者提供相同的酒馆命名空间与资源包，严禁同时安装！共存会导致配置被覆盖、模型异常或只加载其一。");
            getLogger().severe("请仅保留其中一个酒馆插件 JAR 文件后重启服务器。");
            getLogger().severe("================================================================");
        }
    }

    private static boolean jarDeclaresPluginName(java.nio.file.Path jarPath, String expectedName) {
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jarPath.toFile())) {
            java.util.zip.ZipEntry entry = zip.getEntry("paper-plugin.yml");
            if (entry == null) {
                entry = zip.getEntry("plugin.yml");
            }
            if (entry == null) {
                return false;
            }
            try (java.io.BufferedReader reader = new java.io.BufferedReader(
                    new java.io.InputStreamReader(zip.getInputStream(entry), java.nio.charset.StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("name:")) {
                        String declared = trimmed.substring(5).trim();
                        if ((declared.startsWith("'") && declared.endsWith("'")) || (declared.startsWith("\"") && declared.endsWith("\""))) {
                            declared = declared.substring(1, declared.length() - 1);
                        }
                        return expectedName.equals(declared);
                    }
                }
            }
        } catch (java.io.IOException ignored) {
            return false;
        }
        return false;
    }

    public static int applyConsumptionGuards(java.nio.file.Path content, java.util.Set<String> namespaces, String ownerNamespace) throws java.io.IOException {
        java.nio.file.Path root = content.toRealPath();
        java.nio.file.Path configDir = root.resolve("configuration");
        java.util.Map<java.nio.file.Path, byte[]> beforeByFile = new java.util.LinkedHashMap<>();
        if (java.nio.file.Files.isDirectory(configDir)) {
            try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(configDir)) {
                for (java.nio.file.Path file : files.filter(java.nio.file.Files::isRegularFile)
                        .filter(p -> p.toString().endsWith(".yml") || p.toString().endsWith(".yaml"))
                        .sorted().toList()) {
                    java.nio.file.Path real = file.toRealPath();
                    if (real.startsWith(root)) {
                        beforeByFile.put(real, java.nio.file.Files.readAllBytes(real));
                    }
                }
            }
        }
        int count = net.kaleidoscope.lib.consumption.ConsumptionGuards.apply(content, namespaces, ownerNamespace);
        if (count > 0) {
            for (java.util.Map.Entry<java.nio.file.Path, byte[]> entry : beforeByFile.entrySet()) {
                java.nio.file.Path file = entry.getKey();
                if (!java.nio.file.Files.isRegularFile(file)) {
                    continue;
                }
                byte[] after = java.nio.file.Files.readAllBytes(file);
                if (!java.util.Arrays.equals(entry.getValue(), after)) {
                    net.kaleidoscope.lib.plugin.ContentInstaller.recordMigration(root, file, entry.getValue(), after);
                }
            }
        }
        return count;
    }

    @Override
    public void reloadConfig() {
        boolean barrels = barrelBrewingEnabled();
        boolean specialBottles = specialBottlesEnabled();
        super.reloadConfig();
        infiniteLavaFromTap = getConfig().getBoolean("infinite-lava-from-tap", true);
        if (effects != null) effects.reloadReach();
        if (barrels != barrelBrewingEnabled() || specialBottles != specialBottlesEnabled()) {
            net.kaleidoscope.lib.recipe.RecipeHub.invalidateRecipes();
        }
        BrewingSettings next = brewingSettings;
        try {
            var config = getConfig();
            for (String key : java.util.List.of("brewing", "shaker")) {
                if (config.get(key) != null && !config.isConfigurationSection(key))
                    throw new IllegalArgumentException(key + ": expected a section");
            }
            next = BrewingSettings.read(config::get);
        } catch (IllegalArgumentException invalid) {
            getLogger().warning("Invalid brewing/shaker configuration; keeping previous settings: " + invalid.getMessage());
        }
        if (!next.equals(brewingSettings)) {
            brewingSettings = next;
            if (barrelRecipes != null) refreshRecipeHub();
        }
        if (drinkTooltips != null) {
            drinkTooltips.reloadConfig();
        }
    }

    @Override public void onDisable() {
        try (var unload=shapeUnload;var nativeCabinets=cabinetNative;var nativeStools=stoolNative;var nativePaintings=paintingShapes;var seats=stoolSeats;var rackParticles=circularRackParticles;
             var clientPaintings=paintingClientShapes;var effectSystems=effects;var npcDrinkBridge=npcDrinks;var shaker=shakerListener;var bottleActions=bottleDispenser;var pressingActions=pressingTubDispenser;var shakerHud=shakerOverlay;var projectiles=molotovs;var vines=grapeShapes;var worldgen=grapeWorldgen;
             var items=cabinetItems;var labels=itemLabels;var discovery=recipeDiscovery;var worn=wornLights;var chalk=chalkboards;var tips=drinkTooltips;var mining=lightMining;var incense=incenseParticles;var text=textBoards) {
            try{connectionUpdates.forEach(behavior->behavior.clearPending(false));}finally{connectionUpdates.clear();}
            ict.minesunshineone.tavern.block.entity.BarrelController.clearLoaded();
            ict.minesunshineone.tavern.block.entity.BottleStorageController.clearLoaded();
            ict.minesunshineone.tavern.block.entity.BarCabinetController.clearLoaded();
            ict.minesunshineone.tavern.block.entity.GlasswareHolderController.clearLoaded();
            ict.minesunshineone.tavern.block.entity.ShakerController.clearTracking();
            ict.minesunshineone.tavern.block.entity.StringLightsController.clearAnchors();
            BarrelBehavior.clearRemoving();
            ict.minesunshineone.tavern.compat.ItemLabels.clearTemplates();
            // Every scope must close even when an earlier native reset fails.
        } finally {
            if (instance == this) instance = null;
            super.onDisable();
        }
    }
}
