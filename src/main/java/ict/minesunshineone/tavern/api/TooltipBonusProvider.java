package ict.minesunshineone.tavern.api;

import java.util.List;
import net.kaleidoscope.lib.effect.EffectTooltipText;

/**
 * Extension hook for contributing attribute modifier tooltip lines for custom effects rendered on Tavern drinks.
 */
@FunctionalInterface
public interface TooltipBonusProvider {
    void addBonuses(String effectId, int amplifier, List<EffectTooltipText.Bonus> bonuses);
}
