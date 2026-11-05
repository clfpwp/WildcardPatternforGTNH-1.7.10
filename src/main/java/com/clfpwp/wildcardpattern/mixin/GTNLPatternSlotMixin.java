package com.clfpwp.wildcardpattern.mixin;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import com.clfpwp.wildcardpattern.compat.gtnl.GTNLPatternCacheBridge;
import com.clfpwp.wildcardpattern.compat.gtnl.GTNLPatternCompat;
import com.clfpwp.wildcardpattern.compat.gtnl.GTNLPatternSlotBridge;
import com.clfpwp.wildcardpattern.compat.gtnl.GTNLPatternSlotState;
import com.clfpwp.wildcardpattern.crafting.WildcardPatternGenerator;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator;
import com.clfpwp.wildcardpattern.crafting.CompositeRecipeExclusions;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;
import gregtech.api.enums.GTValues;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.objects.GTDualInputPattern;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;

@Pseudo
@Mixin(targets = GTNLPatternCompat.SLOT_TARGET, remap = false)
public abstract class GTNLPatternSlotMixin implements GTNLPatternSlotBridge {

    @Unique
    private static final String WILDCARDPATTERN_BLOCKED_ACTIVE_KEY = "WildcardCompositeActiveBlocked";
    @Unique
    private static final String WILDCARDPATTERN_ACTIVE_RECIPE_KEY = "WildcardActiveRecipeKey";

    @Shadow
    @Final
    public ItemStack pattern;

    @Shadow
    @Final
    @Mutable
    public ICraftingPatternDetails patternDetails;

    @Shadow
    @Final
    public IMetaTileEntity parentMTE;

    @Shadow
    @Final
    public List<ItemStack> itemInventory;

    @Shadow
    @Final
    public List<FluidStack> fluidInventory;

    @Shadow
    public abstract boolean isEmpty();

    @Shadow
    public abstract boolean insertItemsAndFluids(InventoryCrafting table);

    @Unique
    private ICraftingPatternDetails wildcardpattern$representative;

    @Unique
    private GTNLPatternSlotState<ICraftingPatternDetails> wildcardpattern$state;

    @Unique
    private boolean wildcardpattern$blockedActive;
    @Unique
    private NBTTagCompound wildcardpattern$activeRecipeKey;
    @Unique
    private CompositeRecipeExclusions.Index wildcardpattern$exclusions;
    @Unique
    private Set<NBTTagCompound> wildcardpattern$allowedKeys = Collections.emptySet();

    @Inject(
        method = "<init>(Lnet/minecraft/item/ItemStack;Lnet/minecraft/nbt/NBTTagCompound;"
            + "Lgregtech/api/interfaces/metatileentity/IMetaTileEntity;I)V",
        at = @At("RETURN"),
        require = 0)
    private void wildcardpattern$initialize(
        ItemStack pattern,
        NBTTagCompound saved,
        IMetaTileEntity parent,
        int index,
        CallbackInfo ci) {
        this.wildcardpattern$representative = this.patternDetails;
        if (!wildcardpattern$isWildcard()) {
            return;
        }
        this.wildcardpattern$state =
            new GTNLPatternSlotState<>(this.wildcardpattern$representative, GTNLPatternCompat::generatedId);
        this.wildcardpattern$blockedActive = saved != null && saved.hasKey(WILDCARDPATTERN_BLOCKED_ACTIVE_KEY)
            && (!saved.hasKey(WILDCARDPATTERN_BLOCKED_ACTIVE_KEY, 1)
                || saved.getBoolean(WILDCARDPATTERN_BLOCKED_ACTIVE_KEY));
        if (saved != null && saved.hasKey(WILDCARDPATTERN_ACTIVE_RECIPE_KEY)) {
            if (!saved.hasKey(WILDCARDPATTERN_ACTIVE_RECIPE_KEY, 10)
                || !CompositeRecipeExclusions.isValidKey(saved.getCompoundTag(WILDCARDPATTERN_ACTIVE_RECIPE_KEY))) {
                this.wildcardpattern$blockedActive = wildcardpattern$hasBufferedInputs();
            } else this.wildcardpattern$activeRecipeKey = (NBTTagCompound) saved.getCompoundTag(WILDCARDPATTERN_ACTIVE_RECIPE_KEY).copy();
        } else if (CompositeWildcardPatternGenerator.isCompositeWildcardPattern(this.pattern)
            && wildcardpattern$exclusions().hasExclusions() && wildcardpattern$hasBufferedInputs()) {
            this.wildcardpattern$blockedActive = true;
        }
        if (wildcardpattern$hasUnsupportedConfiguration()) {
            wildcardpattern$discardCachedDetails();
            return;
        }
        wildcardpattern$refreshDetails(parent.getBaseMetaTileEntity().getWorld());
        String savedId = saved == null ? "" : saved.getString(GTNLPatternCompat.ACTIVE_PATTERN_ID_KEY);
        ItemStack[] bufferedItems = wildcardpattern$getBufferedItemInputs();
        FluidStack[] bufferedFluids = wildcardpattern$getBufferedFluidInputs();
        long previousRevision = this.wildcardpattern$state.getRevision();
        this.wildcardpattern$state.recover(
            savedId,
            wildcardpattern$hasBufferedInputs(),
            details -> GTNLPatternCompat.inputsMatch(details, bufferedItems, bufferedFluids));
        wildcardpattern$applyActiveDetail();
        wildcardpattern$invalidateIfChanged(previousRevision);
    }

    @Inject(method = "getPatternDetails", at = @At("HEAD"), cancellable = true, require = 0)
    private void wildcardpattern$resetDetailWhenEmpty(CallbackInfoReturnable<ICraftingPatternDetails> cir) {
        if (wildcardpattern$hasUnsupportedConfiguration()) {
            wildcardpattern$discardCachedDetails();
            cir.setReturnValue(null);
            return;
        }
        wildcardpattern$syncActiveDetail();
    }

    @Inject(method = "isEmpty", at = @At("HEAD"), require = 0)
    private void wildcardpattern$syncBeforeEmptyCheck(CallbackInfoReturnable<Boolean> cir) {
        wildcardpattern$syncActiveDetail();
    }

    @Inject(method = "getPatternInputs", at = @At("HEAD"), cancellable = true, require = 0)
    private void wildcardpattern$guardAmbiguousInputs(CallbackInfoReturnable<GTDualInputPattern> cir) {
        wildcardpattern$syncActiveDetail();
        if (!wildcardpattern$hasUnsupportedConfiguration() && (this.wildcardpattern$state == null
            || !this.wildcardpattern$state.shouldBlockProcessing(wildcardpattern$hasBufferedInputs(), !isEmpty()))) {
            return;
        }
        GTDualInputPattern empty = new GTDualInputPattern();
        empty.inputItems = GTValues.emptyItemStackArray;
        empty.inputFluid = GTValues.emptyFluidStackArray;
        cir.setReturnValue(empty);
    }

    @Inject(method = "writeToNBT", at = @At("RETURN"), cancellable = true, require = 0)
    private void wildcardpattern$saveActiveId(
        NBTTagCompound target,
        CallbackInfoReturnable<NBTTagCompound> cir) {
        if (wildcardpattern$hasUnsupportedConfiguration()) {
            wildcardpattern$discardCachedDetails();
        }
        NBTTagCompound written = cir.getReturnValue();
        if (this.wildcardpattern$blockedActive && wildcardpattern$hasBufferedInputs()) {
            written.setBoolean(WILDCARDPATTERN_BLOCKED_ACTIVE_KEY, true);
        } else {
            written.removeTag(WILDCARDPATTERN_BLOCKED_ACTIVE_KEY);
        }
        if (this.wildcardpattern$state == null) {
            return;
        }
        if (wildcardpattern$hasBufferedInputs() && this.wildcardpattern$activeRecipeKey != null) {
            written.setTag(WILDCARDPATTERN_ACTIVE_RECIPE_KEY, this.wildcardpattern$activeRecipeKey.copy());
        } else written.removeTag(WILDCARDPATTERN_ACTIVE_RECIPE_KEY);
        String activeId = this.wildcardpattern$state.getPersistentId(wildcardpattern$hasBufferedInputs());
        if (activeId.isEmpty()) {
            written.removeTag(GTNLPatternCompat.ACTIVE_PATTERN_ID_KEY);
        } else {
            written.setString(GTNLPatternCompat.ACTIVE_PATTERN_ID_KEY, activeId);
        }
        cir.setReturnValue(written);
    }

    @Override
    public boolean wildcardpattern$isOperational() {
        return !wildcardpattern$isWildcard() || this.wildcardpattern$state != null;
    }

    @Override
    public boolean wildcardpattern$isWildcard() {
        return WildcardPatternGenerator.isWildcardPattern(this.pattern);
    }

    @Override
    public List<ICraftingPatternDetails> wildcardpattern$getRegistrationDetails(World world) {
        if (wildcardpattern$hasUnsupportedConfiguration()) {
            wildcardpattern$discardCachedDetails();
            return Collections.emptyList();
        }
        if (!wildcardpattern$isWildcard()) {
            return this.patternDetails == null
                ? Collections.emptyList()
                : Collections.singletonList(this.patternDetails);
        }
        wildcardpattern$refreshDetails(world);
        return this.wildcardpattern$state == null
            ? Collections.emptyList()
            : this.wildcardpattern$state.getExpandedDetails();
    }

    @Override
    public boolean wildcardpattern$owns(ICraftingPatternDetails details, World world) {
        if (wildcardpattern$hasUnsupportedConfiguration() || wildcardpattern$isUnsupportedDetail(details)) return false;
        String requestedId = GTNLPatternCompat.generatedId(details);
        return this.wildcardpattern$state != null && this.wildcardpattern$state.containsId(requestedId)
            && wildcardpattern$isAllowedRequest(details);
    }

    @Override
    public GTNLPatternSlotState.Snapshot<ICraftingPatternDetails> wildcardpattern$beginActivation(
        ICraftingPatternDetails details) {
        if (wildcardpattern$hasUnsupportedConfiguration() || wildcardpattern$isUnsupportedDetail(details)
            || this.wildcardpattern$state == null || !wildcardpattern$isAllowedRequest(details)) {
            return null;
        }
        long previousRevision = this.wildcardpattern$state.getRevision();
        boolean bufferedInputs = wildcardpattern$hasBufferedInputs();
        if (bufferedInputs && this.wildcardpattern$state.getActiveId().isEmpty()) {
            ItemStack[] bufferedItems = wildcardpattern$getBufferedItemInputs();
            FluidStack[] bufferedFluids = wildcardpattern$getBufferedFluidInputs();
            this.wildcardpattern$state.recover(
                "",
                true,
                candidate -> GTNLPatternCompat.inputsMatch(candidate, bufferedItems, bufferedFluids));
        }
        GTNLPatternSlotState.Snapshot<ICraftingPatternDetails> before = this.wildcardpattern$state.snapshot();
        if (!this.wildcardpattern$state.activate(details, bufferedInputs)) {
            wildcardpattern$invalidateIfChanged(previousRevision);
            return null;
        }
        // The slot is still empty until pushPattern inserts the table.
        this.patternDetails = this.wildcardpattern$state.current(true);
        if (CompositeWildcardPatternGenerator.isCompositeWildcardPattern(this.pattern)) {
            this.wildcardpattern$activeRecipeKey = CompositeRecipeExclusions.keyForEncoded(details.getPattern());
        }
        wildcardpattern$invalidateIfChanged(previousRevision);
        return before;
    }

    @Override
    public void wildcardpattern$rollbackActivation(
        GTNLPatternSlotState.Snapshot<ICraftingPatternDetails> snapshot) {
        if (this.wildcardpattern$state != null && snapshot != null) {
            long previousRevision = this.wildcardpattern$state.getRevision();
            this.wildcardpattern$state.restore(snapshot);
            ICraftingPatternDetails active = this.wildcardpattern$state.getActiveDetail();
            this.wildcardpattern$activeRecipeKey = active == null ? null
                : CompositeRecipeExclusions.keyForEncoded(active.getPattern());
            wildcardpattern$applyActiveDetail();
            wildcardpattern$invalidateIfChanged(previousRevision);
        }
    }

    @Override
    public boolean wildcardpattern$insert(InventoryCrafting table) {
        return !wildcardpattern$hasUnsupportedConfiguration() && table != null && insertItemsAndFluids(table);
    }

    @Unique
    private void wildcardpattern$refreshDetails(World world) {
        if (wildcardpattern$hasUnsupportedConfiguration()) {
            wildcardpattern$discardCachedDetails();
            return;
        }
        if (this.wildcardpattern$state == null) {
            return;
        }
        long previousRevision = this.wildcardpattern$state.getRevision();
        this.wildcardpattern$exclusions = CompositeRecipeExclusions.compile(this.pattern);
        this.wildcardpattern$state.replaceExpandedDetails(GTNLPatternCompat.expand(this.pattern, world));
        Set<NBTTagCompound> keys = new HashSet<>();
        if (CompositeWildcardPatternGenerator.isCompositeWildcardPattern(this.pattern)) {
            for (ICraftingPatternDetails detail : this.wildcardpattern$state.getExpandedDetails()) {
                NBTTagCompound key = CompositeRecipeExclusions.keyForEncoded(detail.getPattern());
                if (key != null && this.wildcardpattern$exclusions.allowsKey(key)) keys.add(key);
            }
        }
        this.wildcardpattern$allowedKeys = keys;
        wildcardpattern$applyActiveDetail();
        wildcardpattern$invalidateIfChanged(previousRevision);
    }

    @Unique
    private void wildcardpattern$syncActiveDetail() {
        if (wildcardpattern$hasUnsupportedConfiguration()) {
            wildcardpattern$discardCachedDetails();
            return;
        }
        if (this.wildcardpattern$state == null) {
            return;
        }
        long previousRevision = this.wildcardpattern$state.getRevision();
        wildcardpattern$applyActiveDetail();
        wildcardpattern$invalidateIfChanged(previousRevision);
    }

    @Unique
    private void wildcardpattern$applyActiveDetail() {
        if (wildcardpattern$hasUnsupportedConfiguration()) {
            this.patternDetails = null;
            return;
        }
        ICraftingPatternDetails current = this.wildcardpattern$state.current(wildcardpattern$hasBufferedInputs());
        if (!wildcardpattern$hasBufferedInputs()) this.wildcardpattern$activeRecipeKey = null;
        else if (current != null && CompositeWildcardPatternGenerator.isCompositeWildcardPattern(this.pattern)) {
            NBTTagCompound key = CompositeRecipeExclusions.keyForEncoded(current.getPattern());
            if (this.wildcardpattern$activeRecipeKey != null && !this.wildcardpattern$activeRecipeKey.equals(key)) {
                this.wildcardpattern$blockedActive = true;
                this.wildcardpattern$state.block();
                this.patternDetails = null;
                return;
            }
            this.wildcardpattern$activeRecipeKey = key;
        }
        this.patternDetails = current == null ? this.wildcardpattern$representative : current;
    }

    @Unique
    private boolean wildcardpattern$hasUnsupportedConfiguration() {
        if (!CompositeWildcardPatternGenerator.isCompositeWildcardPattern(this.pattern)) return false;
        if (this.wildcardpattern$blockedActive && !wildcardpattern$hasBufferedInputs()) {
            this.wildcardpattern$blockedActive = false;
            this.wildcardpattern$activeRecipeKey = null;
        }
        if (this.wildcardpattern$activeRecipeKey != null && wildcardpattern$hasBufferedInputs()
            && !wildcardpattern$exclusions().allowsKey(this.wildcardpattern$activeRecipeKey)) {
            this.wildcardpattern$blockedActive = true;
            if (this.wildcardpattern$state != null) {
                long previousRevision = this.wildcardpattern$state.getRevision();
                this.wildcardpattern$state.block();
                wildcardpattern$invalidateIfChanged(previousRevision);
            }
        }
        return this.wildcardpattern$blockedActive || !CompositeWildcardPatternState.isCurrentConfiguration(this.pattern);
    }

    @Unique
    private CompositeRecipeExclusions.Index wildcardpattern$exclusions() {
        if (this.wildcardpattern$exclusions == null) {
            this.wildcardpattern$exclusions = CompositeRecipeExclusions.compile(this.pattern);
        }
        return this.wildcardpattern$exclusions;
    }

    @Unique
    private boolean wildcardpattern$isAllowedRequest(ICraftingPatternDetails details) {
        if (!CompositeWildcardPatternGenerator.isCompositeWildcardPattern(this.pattern)) return true;
        NBTTagCompound key = details == null ? null : CompositeRecipeExclusions.keyForEncoded(details.getPattern());
        return key != null && wildcardpattern$exclusions().allowsKey(key) && this.wildcardpattern$allowedKeys.contains(key);
    }

    @Unique
    private static boolean wildcardpattern$isUnsupportedDetail(ICraftingPatternDetails details) {
        ItemStack stack = details == null ? null : details.getPattern();
        return CompositeWildcardPatternGenerator.isCompositeWildcardPattern(stack)
            && !CompositeWildcardPatternState.isCurrentConfiguration(stack);
    }

    @Unique
    private void wildcardpattern$discardCachedDetails() {
        // Invalidate recipes, never the actual item/fluid inventories already in the hatch.
        this.wildcardpattern$blockedActive = wildcardpattern$hasBufferedInputs();
        this.patternDetails = null;
        boolean discardRepresentative = this.wildcardpattern$representative != null;
        this.wildcardpattern$representative = null;
        if (this.wildcardpattern$state != null) {
            long previousRevision = this.wildcardpattern$state.getRevision();
            this.wildcardpattern$state.replaceExpandedDetails(Collections.emptyList());
            wildcardpattern$invalidateIfChanged(previousRevision);
            if (discardRepresentative) {
                this.wildcardpattern$state = new GTNLPatternSlotState<>(null, GTNLPatternCompat::generatedId);
            }
        }
    }

    @Unique
    private void wildcardpattern$invalidateIfChanged(long previousRevision) {
        if (this.wildcardpattern$state.getRevision() == previousRevision) {
            return;
        }
        if (this.parentMTE instanceof GTNLPatternCacheBridge cacheBridge) {
            cacheBridge.wildcardpattern$invalidatePatternSlot(this);
        }
    }

    @Unique
    private boolean wildcardpattern$hasBufferedInputs() {
        for (ItemStack stack : this.itemInventory) {
            if (stack != null && stack.stackSize > 0) {
                return true;
            }
        }
        for (FluidStack stack : this.fluidInventory) {
            if (stack != null && stack.amount > 0) {
                return true;
            }
        }
        return false;
    }

    @Unique
    private ItemStack[] wildcardpattern$getBufferedItemInputs() {
        return this.itemInventory.toArray(new ItemStack[this.itemInventory.size()]);
    }

    @Unique
    private FluidStack[] wildcardpattern$getBufferedFluidInputs() {
        return this.fluidInventory.toArray(new FluidStack[this.fluidInventory.size()]);
    }
}
