package com.clfpwp.wildcardpattern.gui;

import com.gtnewhorizons.modularui.api.ModularUITextures;
import com.gtnewhorizons.modularui.api.drawable.AdaptableUITexture;
import com.gtnewhorizons.modularui.api.drawable.IDrawable;
import com.gtnewhorizons.modularui.api.drawable.UITexture;
import com.gtnewhorizons.modularui.api.drawable.shapes.Rectangle;
import net.minecraft.util.ResourceLocation;

/** Shared ModularUI resources allow resource packs to replace the composite window's surfaces. */
final class CompositeUiTextures {

    static final UITexture BODY = ModularUITextures.VANILLA_BACKGROUND;
    static final UITexture FIELD = new AdaptableUITexture(
        new ResourceLocation("appliedenergistics2", "textures/guis/newinterfaceterminal.png"),
        32 / 256f, 25 / 256f, 118 / 256f, 37 / 256f, 86, 12, 3, 3);
    static final UITexture CARD = ModularUITextures.ITEM_SLOT;
    static final IDrawable ACTIVE_BUTTON = new Rectangle().setColor(0x223E6FB0);
    static final IDrawable[] FIELD_BACKGROUND = { FIELD };
    static final IDrawable[] ITEM_SLOT_BACKGROUND = { ModularUITextures.ITEM_SLOT };
    static final IDrawable[] FLUID_SLOT_BACKGROUND = { ModularUITextures.FLUID_SLOT };

    private CompositeUiTextures() {}

    static UITexture slot(boolean fluid) {
        return fluid ? ModularUITextures.FLUID_SLOT : ModularUITextures.ITEM_SLOT;
    }

    static IDrawable[] slotBackground(boolean fluid) {
        return fluid ? FLUID_SLOT_BACKGROUND : ITEM_SLOT_BACKGROUND;
    }
}
