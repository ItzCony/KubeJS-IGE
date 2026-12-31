package kubejsige.client;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.research.ResearchCategories;
import thaumcraft.api.research.ResearchEntry;
import thaumcraft.client.gui.GuiUtil;
import thaumcraft.common.lib.enchantment.EnumInfusionEnchantment;

/** All that is asked of Thaumcraft. Only its own recipes lead here, so the editor works without it. */
final class Thaum {
    /** @param detail what it means, null when the name says it */
    record Known(String key, Component name, @Nullable Component detail) {}

    static List<Known> aspects(boolean primal) {
        return (primal ? Aspect.getPrimalAspects() : Aspect.aspects.values()).stream()
            .map(a -> new Known(a.getTag(), Component.literal(a.getName()), a.getLocalizedDescription())).toList();
    }

    static void drawAspect(GuiGraphics g, String tag, int x, int y) {
        GuiUtil.aspect(g, Aspect.getAspect(tag), x, y, 0);
    }

    /** Those without a name were never finished, not even in 1.12. */
    static List<Known> enchantments() {
        return Stream.of(EnumInfusionEnchantment.values()).filter(e -> I18n.exists("enchantment.infusion." + e.name()))
            .map(e -> new Known(e.getSerializedName(), Component.translatable("enchantment.infusion." + e.name()), null)).toList();
    }

    static boolean isResearch(String name) {
        return ResearchCategories.getResearch(Minecraft.getInstance().player).stream()
            .anyMatch(e -> e.key().equals(ResearchEntry.cleanKey(name.trim())));
    }

    /** Researches by their key or by what the Thaumonomicon calls them. */
    static List<Known> research(String name, int most) {
        String wanted = name.toLowerCase(Locale.ROOT);
        var known = ResearchCategories.getResearch(Minecraft.getInstance().player);
        if (known.stream().anyMatch(e -> e.key().equalsIgnoreCase(name))) {
            return List.of();
        }
        return known.stream()
            .filter(e -> e.key().toLowerCase(Locale.ROOT).contains(wanted) || e.getLocalizedName().getString().toLowerCase(Locale.ROOT).contains(wanted))
            .sorted(Comparator.comparing((ResearchEntry e) -> !e.key().toLowerCase(Locale.ROOT).startsWith(wanted)).thenComparing(ResearchEntry::key))
            .limit(most).map(e -> new Known(e.key(), e.getLocalizedName(), null)).toList();
    }

    private Thaum() {}
}
