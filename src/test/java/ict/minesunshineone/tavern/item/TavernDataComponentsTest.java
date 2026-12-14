package ict.minesunshineone.tavern.item;

import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.inventory.ItemStack;

/** Standalone JVM contracts for multi-version USE_REMAINDER / ItemStackTemplate extraction. */
public final class TavernDataComponentsTest {
    public static void main(String[] args) {
        pre1_21_2SkipsUseRemainderProxy();
        nullComponentOrConvertInto();
        mc1_21_2To1_21_11DirectNmsStack();
        mc26_1PlusConvertsItemStackTemplate();
        mc26_1PlusHandlesDirectNmsFallback();
        defensiveBukkitStackAndEmptyHandling();
        System.out.println("TavernDataComponentsTest passed");
    }

    private static void pre1_21_2SkipsUseRemainderProxy() {
        check(TavernDataComponents.useRemainderItem(null) == null, "null stack returns null without bootstrapping");
        ItemStack result = TavernDataComponents.resolveUseRemainderComponent(
                new Object(),
                false,
                false,
                exact -> { throw new AssertionError("UseRemainderProxy must never run on < 1.21.2"); },
                value -> { throw new AssertionError("ItemStackTemplateProxy must never run on < 1.21.2"); },
                value -> { throw new AssertionError("ItemStackTemplateProxy.create must never run on < 1.21.2"); },
                nms -> { throw new AssertionError("asBukkitCopy must never run on < 1.21.2"); });
        check(result == null, "< 1.21.2 returns null");
    }

    private static void nullComponentOrConvertInto() {
        ItemStack missingComponent = TavernDataComponents.resolveUseRemainderComponent(
                null,
                true,
                true,
                exact -> { throw new AssertionError("null exact component must not invoke extractor"); },
                value -> { throw new AssertionError("null exact component must not check template"); },
                value -> { throw new AssertionError("null exact component must not materialize template"); },
                nms -> { throw new AssertionError("null exact component must not call asBukkitCopy"); });
        check(missingComponent == null, "null exact component returns null");

        ItemStack nullConvertInto = TavernDataComponents.resolveUseRemainderComponent(
                new Object(),
                true,
                true,
                exact -> null,
                value -> { throw new AssertionError("null convertInto must not check template"); },
                value -> { throw new AssertionError("null convertInto must not materialize template"); },
                nms -> { throw new AssertionError("null convertInto must not call asBukkitCopy"); });
        check(nullConvertInto == null, "null convertInto returns null");
    }

    private static void mc1_21_2To1_21_11DirectNmsStack() {
        Object exactComponent = new Object();
        Object nmsStack = new Object();
        FakeStack expected = new FakeStack("empty_bottle", 1);
        AtomicInteger copyCalls = new AtomicInteger();

        ItemStack result = TavernDataComponents.resolveUseRemainderComponent(
                exactComponent,
                true,
                false,
                exact -> {
                    check(exact == exactComponent, "passes exact USE_REMAINDER component");
                    return nmsStack;
                },
                value -> { throw new AssertionError("1.21.2-1.21.11 must never touch ItemStackTemplateProxy"); },
                value -> { throw new AssertionError("1.21.2-1.21.11 must never call ItemStackTemplateProxy.create"); },
                nms -> {
                    copyCalls.incrementAndGet();
                    check(nms == nmsStack, "passes NMS ItemStack directly to asBukkitCopy");
                    return expected;
                });

        check(result == expected && copyCalls.get() == 1, "1.21.2-1.21.11 converts NMS ItemStack via asBukkitCopy");
    }

    private static void mc26_1PlusConvertsItemStackTemplate() {
        Object exactComponent = new Object();
        FakeTemplate template = new FakeTemplate("empty_glassware");
        Object materializedNms = new Object();
        FakeStack expected = new FakeStack("empty_glassware", 1);
        AtomicInteger createCalls = new AtomicInteger();
        AtomicInteger copyCalls = new AtomicInteger();

        ItemStack result = TavernDataComponents.resolveUseRemainderComponent(
                exactComponent,
                true,
                true,
                exact -> {
                    check(exact == exactComponent, "passes exact USE_REMAINDER component on 26.1+");
                    return template;
                },
                value -> value instanceof FakeTemplate,
                value -> {
                    createCalls.incrementAndGet();
                    check(value == template, "materializes ItemStackTemplate via create()");
                    return materializedNms;
                },
                nms -> {
                    copyCalls.incrementAndGet();
                    check(nms == materializedNms, "passes materialized NMS ItemStack, not ItemStackTemplate, to asBukkitCopy");
                    return expected;
                });

        check(result == expected && createCalls.get() == 1 && copyCalls.get() == 1,
                "26.1+ converts ItemStackTemplate -> NMS ItemStack -> Bukkit copy");

        ItemStack nullMaterialized = TavernDataComponents.resolveUseRemainderComponent(
                exactComponent,
                true,
                true,
                exact -> template,
                value -> value instanceof FakeTemplate,
                value -> null,
                nms -> { throw new AssertionError("null materialized stack must not call asBukkitCopy"); });
        check(nullMaterialized == null, "null materialized stack returns null");
    }

    private static void mc26_1PlusHandlesDirectNmsFallback() {
        Object exactComponent = new Object();
        Object directNms = new Object();
        FakeStack expected = new FakeStack("empty_bottle", 1);

        ItemStack result = TavernDataComponents.resolveUseRemainderComponent(
                exactComponent,
                true,
                true,
                exact -> directNms,
                value -> value instanceof FakeTemplate,
                value -> { throw new AssertionError("non-template NMS stack must bypass ItemStackTemplate.create"); },
                nms -> {
                    check(nms == directNms, "passes non-template NMS stack directly to asBukkitCopy");
                    return expected;
                });

        check(result == expected, "26.1+ handles non-template NMS ItemStack cleanly");
    }

    private static void defensiveBukkitStackAndEmptyHandling() {
        FakeStack bukkitConvertInto = new FakeStack("empty_bottle", 1);
        ItemStack cloned = TavernDataComponents.resolveUseRemainderComponent(
                new Object(),
                true,
                true,
                exact -> bukkitConvertInto,
                value -> { throw new AssertionError("Bukkit ItemStack must bypass template check"); },
                value -> { throw new AssertionError("Bukkit ItemStack must bypass template create"); },
                nms -> { throw new AssertionError("Bukkit ItemStack must bypass asBukkitCopy"); });
        check(cloned instanceof FakeStack copy && copy != bukkitConvertInto && copy.id.equals("empty_bottle") && copy.amount == 1,
                "already-Bukkit convertInto returns fresh clone");

        ItemStack emptyBukkit = TavernDataComponents.resolveUseRemainderComponent(
                new Object(),
                true,
                true,
                exact -> new FakeStack("empty_bottle", 0),
                value -> false,
                value -> value,
                nms -> { throw new AssertionError("empty Bukkit stack must return null"); });
        check(emptyBukkit == null, "empty Bukkit convertInto returns null");

        ItemStack emptyCopied = TavernDataComponents.resolveUseRemainderComponent(
                new Object(),
                true,
                true,
                exact -> new Object(),
                value -> false,
                value -> value,
                nms -> new FakeStack("air", 0));
        check(emptyCopied == null, "empty copied ItemStack returns null");
    }

    private record FakeTemplate(String id) { }

    private static final class FakeStack extends ItemStack {
        final String id;
        final int amount;

        FakeStack(String id, int amount) {
            this.id = id;
            this.amount = amount;
        }

        @Override public boolean isEmpty() { return amount <= 0; }
        @Override public int getAmount() { return amount; }
        @Override public ItemStack clone() { return new FakeStack(id, amount); }
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError(message);
        }
    }
}
