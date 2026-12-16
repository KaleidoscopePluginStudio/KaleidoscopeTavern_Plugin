package ict.minesunshineone.tavern.block.entity;

import ict.minesunshineone.tavern.item.BrewOrigin;
import ict.minesunshineone.tavern.recipe.BrewingSettings;

/** Mirrors the source's 97-tick checks, including the following-check transition after time reaches zero. */
public final class BarrelFermentation {
    public static final int INTERVAL = 97;
    BrewingSettings.Barrel rules = BrewingSettings.DEFAULT.barrel();
    public int quality;
    public int remaining = -1;
    public int unitTime = 2400;
    public boolean open = true;
    BrewOrigin origin = BrewOrigin.UNKNOWN;

    // Zero means an unseeded clock, including saves written before this field existed.
    private int ticksToCheck;

    int ticksToCheck() { return ticksToCheck; }

    void restoreClock(int ticks) {
        ticksToCheck = ticks >= 1 && ticks <= rules.checkInterval() ? ticks : 0;
    }

    boolean tickLoaded(int positionHash) {
        // Folia world time can repeat or skip between block entity ticks. Stagger only the first check.
        if (ticksToCheck == 0) ticksToCheck = 1 + Math.floorMod(positionHash, rules.checkInterval());
        if (--ticksToCheck != 0) return false;
        ticksToCheck = rules.checkInterval();
        return true;
    }

    void seal(String brewer) {
        if (open && quality == 0) origin = new BrewOrigin(brewer, 0);
        open = false;
    }

    public boolean start(int unitTime) { return start(unitTime, -1); }
    boolean start(int unitTime, long fullTime) {
        if (open || quality != 0) return false;
        if (unitTime < 1 || unitTime > Integer.MAX_VALUE / 6) throw new IllegalArgumentException("Invalid fermentation unit time");
        origin = origin.started(fullTime);
        this.unitTime = unitTime;
        quality = 1;
        remaining = rules.maxQuality() == 1 ? -1 : unitTime;
        return true;
    }
    public boolean check() {
        if (open || quality <= 0 || quality >= rules.maxQuality()) return false;
        if (remaining > 0) remaining -= rules.checkInterval();
        else { quality++; remaining = quality >= rules.maxQuality() ? -1 : unitTime * quality; }
        return true;
    }
    public boolean openLid() {
        if (quality > 0) return false;
        origin = BrewOrigin.UNKNOWN;
        open = true;
        ticksToCheck = 0;
        return true;
    }
    public boolean accelerate() { return accelerate(false); }
    public boolean accelerate(boolean maximum) {
        if(quality<=0 || quality>=rules.maxQuality()) return false;
        quality=maximum?rules.maxQuality():quality+1;remaining=quality>=rules.maxQuality()?-1:unitTime*quality;return true;
    }
    public void reset() { rules = BrewingSettings.DEFAULT.barrel(); ticksToCheck = 0; quality = 0; remaining = -1; unitTime = 2400; origin = BrewOrigin.UNKNOWN; }
}
