package com.clfpwp.wildcardpattern.mixin;

import java.util.LinkedList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.clfpwp.wildcardpattern.crafting.WildcardPatternGenerator;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator;
import com.clfpwp.wildcardpattern.crafting.CompositeRecipeExclusions;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.helpers.DualityInterface;
import appeng.helpers.IInterfaceHost;
import appeng.tile.inventory.AppEngInternalInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = DualityInterface.class, remap = false)
public abstract class DualityInterfaceMixin {

    @Shadow
    private AppEngInternalInventory patterns;

    @Shadow
    private IInterfaceHost iHost;

    @Shadow
    public List<ICraftingPatternDetails> craftingList;

    @Shadow
    protected abstract int getPriority();

    @Unique
    private Set<NBTTagCompound> wildcardpattern$allowedCompositeKeys = new HashSet<>();

    @Inject(method = "updateCraftingList", at = @At("HEAD"), remap = false)
    private void wildcardpattern$clearExactRegistration(CallbackInfo ci) {
        this.wildcardpattern$allowedCompositeKeys.clear();
    }

    @Inject(method = "updateCraftingList", at = @At("RETURN"), remap = false)
    private void wildcardpattern$rebuildExactRegistration(CallbackInfo ci) {
        this.wildcardpattern$allowedCompositeKeys.clear();
        if (this.craftingList != null) for (ICraftingPatternDetails details : this.craftingList) {
            wildcardpattern$rememberExactRegistration(details);
        }
    }

    @Unique
    private void wildcardpattern$rememberExactRegistration(ICraftingPatternDetails details) {
        ItemStack pattern = details == null ? null : details.getPattern();
        if (!CompositeWildcardPatternGenerator.isCompositeWildcardPattern(pattern)) return;
        NBTTagCompound key = CompositeRecipeExclusions.keyForEncoded(pattern);
        if (key != null) this.wildcardpattern$allowedCompositeKeys.add(key);
    }

    @Inject(method = "pushPattern", at = @At("HEAD"), cancellable = true, remap = false)
    private void wildcardpattern$guardExactCompositeRequest(ICraftingPatternDetails details, InventoryCrafting table,
        CallbackInfoReturnable<Boolean> cir) {
        ItemStack requested = details == null ? null : details.getPattern();
        if (!CompositeWildcardPatternGenerator.isCompositeWildcardPattern(requested)) return;
        NBTTagCompound key = CompositeRecipeExclusions.keyForEncoded(requested);
        if (!CompositeWildcardPatternState.isCurrentConfiguration(requested) || key == null
            || !this.wildcardpattern$allowedCompositeKeys.contains(key)) cir.setReturnValue(false);
    }

    @Inject(method = "addToCraftingList", at = @At("HEAD"), cancellable = true, remap = false)
    private void wildcardpattern$expandWildcardPattern(int slot, CallbackInfo ci) {
        ItemStack stack = this.patterns.getStackInSlot(slot);
        if (!WildcardPatternGenerator.isWildcardPattern(stack)) {
            return;
        }

        World world = this.iHost.getTileEntity().getWorldObj();
        List<ICraftingPatternDetails> detailsList = WildcardPatternGenerator.generateAllDetails(stack, world);
        if (this.craftingList == null) {
            this.craftingList = new LinkedList<>();
        }

        int priority = slot - 36 * this.getPriority();
        for (ICraftingPatternDetails details : detailsList) {
            details.setPriority(priority);
            this.craftingList.add(details);
            wildcardpattern$rememberExactRegistration(details);
        }
        ci.cancel();
    }
}
