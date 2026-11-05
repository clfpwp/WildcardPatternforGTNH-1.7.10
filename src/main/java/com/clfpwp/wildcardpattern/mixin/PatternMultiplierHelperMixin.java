package com.clfpwp.wildcardpattern.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.util.PatternMultiplierHelper;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator;
import com.clfpwp.wildcardpattern.crafting.WildcardPatternGenerator;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;
import com.clfpwp.wildcardpattern.item.WildcardPatternState;
import net.minecraft.item.ItemStack;

@Mixin(value = PatternMultiplierHelper.class, remap = false)
public abstract class PatternMultiplierHelperMixin {

    @Inject(method = "applyModification", at = @At("HEAD"), cancellable = true)
    private static void wildcardpattern$applyModification(ItemStack stack, int bitMultiplier, CallbackInfo ci) {
        if (!WildcardPatternGenerator.isWildcardPattern(stack)) {
            return;
        }
        if (CompositeWildcardPatternGenerator.isCompositeWildcardPattern(stack)) {
            CompositeWildcardPatternState.applyBitModification(stack, bitMultiplier);
        } else {
            WildcardPatternState.applyBitModification(stack, bitMultiplier);
        }
        ci.cancel();
    }

    @Inject(method = "getMaxBitMultiplier", at = @At("HEAD"), cancellable = true)
    private static void wildcardpattern$getMaxBitMultiplier(
        ICraftingPatternDetails details,
        CallbackInfoReturnable<Integer> cir) {
        ItemStack pattern = details == null ? null : details.getPattern();
        if (WildcardPatternGenerator.isWildcardPattern(pattern)) {
            cir.setReturnValue(
                Integer.valueOf(
                    CompositeWildcardPatternGenerator.isCompositeWildcardPattern(pattern)
                        ? CompositeWildcardPatternState.getMaxBitMultiplier(pattern)
                        : WildcardPatternState.getMaxBitMultiplier(pattern)));
        }
    }

    @Inject(method = "getMaxBitDivider", at = @At("HEAD"), cancellable = true)
    private static void wildcardpattern$getMaxBitDivider(
        ICraftingPatternDetails details,
        CallbackInfoReturnable<Integer> cir) {
        ItemStack pattern = details == null ? null : details.getPattern();
        if (WildcardPatternGenerator.isWildcardPattern(pattern)) {
            cir.setReturnValue(
                Integer.valueOf(
                    CompositeWildcardPatternGenerator.isCompositeWildcardPattern(pattern)
                        ? CompositeWildcardPatternState.getMaxBitDivider(pattern)
                        : WildcardPatternState.getMaxBitDivider(pattern)));
        }
    }
}
