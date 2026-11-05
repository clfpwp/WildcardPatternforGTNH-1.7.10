package com.clfpwp.wildcardpattern.gui;

import com.gtnewhorizons.modularui.api.ModularUITextures;
import com.gtnewhorizons.modularui.api.drawable.IDrawable;
import com.gtnewhorizons.modularui.api.drawable.UITexture;
import com.gtnewhorizons.modularui.api.drawable.shapes.Rectangle;

/** Preloaded button drawables; no texture lookup or background allocation per frame. */
enum CompositeToolbarTextures {
    EXCLUDE("exclude"),
    DEDUPE("dedupe"),
    VALIDATE("validate"),
    CLEAR("clear"),
    PREVIEW("preview"),
    SAVE("save");

    private final IDrawable[] normal;
    private final IDrawable[] hover;
    private final IDrawable[] unavailable;

    CompositeToolbarTextures(String name) {
        UITexture icon = UITexture.fullImage("wildcardpattern", "gui/buttons/" + name + "_icon");
        this.normal = new IDrawable[] { ModularUITextures.VANILLA_BUTTON_NORMAL, icon };
        this.hover = new IDrawable[] { ModularUITextures.VANILLA_BUTTON_HOVERED, icon };
        this.unavailable = new IDrawable[] {
            ModularUITextures.VANILLA_BUTTON_DISABLED, icon, new Rectangle().setColor(0x66000000) };
    }

    IDrawable[] background(boolean hovering, boolean available) {
        return !available ? this.unavailable : hovering ? this.hover : this.normal;
    }
}
