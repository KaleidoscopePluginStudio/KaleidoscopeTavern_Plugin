package ict.minesunshineone.tavern.block.entity;

import ict.minesunshineone.tavern.item.BrewOrigin;

/** Standalone regression; no server or world clock required. */
public final class BarrelFermentationTest {
    public static void main(String[] args) {
        long year = 365L * 24_000;
        check(BrewOrigin.UNKNOWN.started(0).year() == 1, "world start");
        check(BrewOrigin.UNKNOWN.started(year - 1).year() == 1, "last tick of year one");
        check(BrewOrigin.UNKNOWN.started(year).year() == 2, "year boundary");
        check(BrewOrigin.UNKNOWN.started(-1).year() == 0, "unknown time");
        check(BrewOrigin.UNKNOWN.started(Long.MAX_VALUE).year() == 0, "year overflow");

        var brew = new BarrelFermentation();
        check(!brew.start(97, year), "open barrel cannot start");
        brew.seal("First");
        check(brew.origin.equals(new BrewOrigin("First", 0)), "sealed, not yet started");
        check(brew.openLid() && brew.origin.equals(BrewOrigin.UNKNOWN), "cancelled seal");
        brew.seal("Second");
        brew.seal("");
        check(brew.start(97, year), "start sealed batch");
        var batch = new BrewOrigin("Second", 2);
        check(brew.origin.equals(batch) && brew.quality == 1, "last actual sealer and start year");
        check(!brew.openLid() && !brew.start(97, 2 * year), "active batch is locked");
        check(brew.check() && brew.quality == 1 && brew.remaining == 0, "97 tick check");
        check(brew.check() && brew.quality == 2 && brew.remaining == 194, "advance on following check");
        check(brew.accelerate(true) && brew.quality == 6 && brew.origin.equals(batch), "ageing preserves origin");
        brew.reset();
        check(brew.origin.equals(BrewOrigin.UNKNOWN), "empty barrel");
        brew.openLid();
        brew.seal("");
        check(brew.start(2400, 2 * year) && brew.origin.equals(new BrewOrigin("", 3)), "automatic batch has no brewer");
        var old = new BarrelFermentation();
        old.open = false;
        old.quality = 3;
        old.seal("NotTheBrewer");
        check(old.accelerate() && old.origin.equals(BrewOrigin.UNKNOWN), "do not backfill an old batch");
        System.out.println("BarrelFermentationTest passed");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
