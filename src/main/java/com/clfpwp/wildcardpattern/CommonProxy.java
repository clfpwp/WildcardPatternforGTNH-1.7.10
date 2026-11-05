package com.clfpwp.wildcardpattern;

import com.clfpwp.wildcardpattern.gui.WildcardGuiHandler;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardRecipe;
import com.clfpwp.wildcardpattern.network.WildcardNetwork;

import appeng.api.AEApi;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.registry.GameRegistry;
import net.minecraft.item.ItemStack;

public class CommonProxy {

    public void preInit(FMLPreInitializationEvent event) {
        ModItems.init();
        WildcardNetwork.init();
    }

    public void init(FMLInitializationEvent event) {
        ItemStack blankPattern = AEApi.instance().definitions().materials().blankPattern().maybeStack(1).orNull();
        if (blankPattern != null) {
            GameRegistry.addShapelessRecipe(new ItemStack(ModItems.wildcardPattern), blankPattern);
            ItemStack oreFilterCard = AEApi.instance().definitions().materials().cardOreFilter().maybeStack(1).orNull();
            if (oreFilterCard != null) {
                GameRegistry.addRecipe(new CompositeWildcardRecipe(blankPattern, oreFilterCard));
            } else {
                WildcardPatternMod.LOG.warn(
                    "Composite wildcard recipe not registered: AE2 ore dictionary filter card is unavailable");
            }
        }
        NetworkRegistry.INSTANCE.registerGuiHandler(WildcardPatternMod.instance, new WildcardGuiHandler());
    }
}
