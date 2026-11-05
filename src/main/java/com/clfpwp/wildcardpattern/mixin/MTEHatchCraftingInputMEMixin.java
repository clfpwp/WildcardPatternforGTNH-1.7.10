package com.clfpwp.wildcardpattern.mixin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.crafting.ICraftingProviderHelper;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEFluidStack;
import appeng.util.inv.MEInventoryCrafting;
import com.glodblock.github.common.item.ItemFluidDrop;
import com.glodblock.github.common.item.ItemFluidPacket;
import com.clfpwp.wildcardpattern.crafting.WildcardPatternGenerator;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator;
import com.clfpwp.wildcardpattern.crafting.CompositeRecipeExclusions;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;
import gregtech.api.enums.GTValues;
import gregtech.api.objects.GTDualInputPattern;
import gregtech.api.util.GTUtility;
import gregtech.common.tileentities.machines.MTEHatchCraftingInputME;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraftforge.common.util.Constants.NBT;
import net.minecraftforge.fluids.FluidStack;

@Mixin(value = MTEHatchCraftingInputME.class, remap = false)
public abstract class MTEHatchCraftingInputMEMixin {

    @Shadow
    private MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME>[] internalInventory;

    @Shadow
    private Map<ICraftingPatternDetails, MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME>>
        patternDetailsPatternSlotMap;

    @Shadow
    private boolean justHadNewItems;

    @Shadow
    @Final
    private boolean supportFluids;

    @Shadow
    public abstract IInventory getPatterns();

    @Shadow
    public abstract boolean isActive();

    @Inject(method = "provideCrafting", at = @At("HEAD"), cancellable = true)
    private void wildcardpattern$provideExpandedPatterns(ICraftingProviderHelper craftingTracker, CallbackInfo ci) {
        if (!hasWildcardPattern()) {
            return;
        }

        ci.cancel();
        if (!isActive()) {
            return;
        }

        this.patternDetailsPatternSlotMap.values().removeIf(s -> s instanceof WildcardPatternSlot);

        IInventory patterns = getPatterns();
        World world = getWorld();
        for (int index = 0; index < this.internalInventory.length && index < patterns.getSizeInventory(); index++) {
            MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> slot = getOrCreateWildcardSlot(index);
            if (slot == null) {
                continue;
            }

            ItemStack stack = patterns.getStackInSlot(index);
            if (WildcardPatternGenerator.isWildcardPattern(stack)) {
                List<ICraftingPatternDetails> detailsList = getExpandedDetails(slot, stack, world);
                for (ICraftingPatternDetails details : detailsList) {
                    this.patternDetailsPatternSlotMap.put(details, slot);
                    craftingTracker.addCraftingOption((ICraftingProvider) (Object) this, details);
                }
                continue;
            }

            ICraftingPatternDetails details = slot.getPatternDetails();
            if (details != null) {
                craftingTracker.addCraftingOption((ICraftingProvider) (Object) this, details);
            }
        }
    }

    @Inject(method = "pushPattern", at = @At("HEAD"), cancellable = true)
    private void wildcardpattern$pushExpandedPattern(ICraftingPatternDetails patternDetails, InventoryCrafting table,
        org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
        if (patternDetails == null || isUnsupportedCompositePattern(patternDetails.getPattern())) {
            cir.setReturnValue(false);
            return;
        }

        boolean hasWildcardPattern = hasWildcardPattern();
        boolean isWildcardRequest = isWildcardPatternDetails(patternDetails);
        MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> slot = this.patternDetailsPatternSlotMap.get(patternDetails);
        if (slot != null && !isCurrentInternalSlot(slot)) {
            MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> detachedSlot = slot;
            this.patternDetailsPatternSlotMap.values()
                .removeIf(s -> s == detachedSlot);
            slot = null;
        }

        if (slot == null && (hasWildcardPattern || isWildcardRequest)) {
            slot = findWildcardPatternSlot(patternDetails);
            if (slot != null) {
                this.patternDetailsPatternSlotMap.put(patternDetails, slot);
            }
        }
        if (slot == null) {
            cir.setReturnValue(false);
            return;
        }
        if (isUnsupportedCompositeSlot(slot)) {
            cir.setReturnValue(false);
            return;
        }
        if (!hasWildcardPattern && !isWildcardRequest) {
            return;
        }
        MTEHatchCraftingInputME hatch = (MTEHatchCraftingInputME) (Object) this;
        if (!hatch.isActive() || !hatch.getBaseMetaTileEntity().isAllowedToWork()) {
            cir.setReturnValue(false);
            return;
        }
        if (hasUnsupportedFluidInput(table)) {
            cir.setReturnValue(false);
            return;
        }

        if (!(table instanceof MEInventoryCrafting meTable)) {
            cir.setReturnValue(false);
            return;
        }

        if (slot instanceof WildcardPatternSlot wildcardSlot && !wildcardSlot.canAcceptPattern(patternDetails)) {
            cir.setReturnValue(false);
            return;
        }

        if (!slot.insertItemsAndFluids(meTable)) {
            cir.setReturnValue(false);
            return;
        }

        if (slot instanceof WildcardPatternSlot wildcardSlot) {
            String previousActiveId = wildcardSlot.getActiveGeneratedPatternId();
            wildcardSlot.setActivePatternDetails(patternDetails);
            if (!previousActiveId.equals(wildcardSlot.getActiveGeneratedPatternId())) {
                removeInventoryRecipeCache(slot);
            }
        }

        this.justHadNewItems = true;
        cir.setReturnValue(true);
    }

    @Inject(method = "onPatternChange", at = @At("RETURN"))
    private void wildcardpattern$registerExpandedPatternMap(int index, ItemStack newItem, CallbackInfo ci) {
        registerExpandedPatterns(index, newItem);
    }

    @Inject(method = "loadNBTData", at = @At("RETURN"))
    private void wildcardpattern$registerLoadedExpandedPatternMap(NBTTagCompound tag, CallbackInfo ci) {
        IInventory patterns = getPatterns();
        Map<Integer, NBTTagCompound> activePatternTags = readSavedActivePatternTags(tag);
        boolean hasItems = false;
        for (int index = 0; index < this.internalInventory.length && index < patterns.getSizeInventory(); index++) {
            registerExpandedPatterns(index, patterns.getStackInSlot(index), activePatternTags.get(Integer.valueOf(index)));
            MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> slot = this.internalInventory[index];
            if (slot != null && (slot.getItemInputs().length > 0 || slot.getFluidInputs().length > 0)) {
                hasItems = true;
            }
        }
        if (hasItems) {
            this.justHadNewItems = true;
        }
    }

    private static boolean isWildcardPatternDetails(ICraftingPatternDetails patternDetails) {
        ItemStack pattern = patternDetails == null ? null : patternDetails.getPattern();
        return WildcardPatternGenerator.isWildcardPattern(pattern) || WildcardPatternGenerator.isGeneratedPattern(pattern);
    }

    private static boolean isUnsupportedCompositePattern(ItemStack pattern) {
        return CompositeWildcardPatternGenerator.isCompositeWildcardPattern(pattern)
            && !CompositeWildcardPatternState.isCurrentConfiguration(pattern);
    }

    private boolean isUnsupportedCompositeSlot(MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> slot) {
        IInventory patterns = getPatterns();
        for (int i = 0; i < this.internalInventory.length && i < patterns.getSizeInventory(); i++) {
            if (this.internalInventory[i] == slot) return isUnsupportedCompositePattern(patterns.getStackInSlot(i));
        }
        return false;
    }

    private boolean hasUnsupportedFluidInput(InventoryCrafting table) {
        if (this.supportFluids || table == null) {
            return false;
        }
        for (int index = 0; index < table.getSizeInventory(); index++) {
            if (table instanceof MEInventoryCrafting meTable && meTable.getAEStackInSlot(index) instanceof IAEFluidStack) {
                return true;
            }
            ItemStack itemStack = table.getStackInSlot(index);
            if (itemStack != null && itemStack.getItem() instanceof ItemFluidPacket) {
                return true;
            }
        }
        return false;
    }

    private boolean hasWildcardPattern() {
        IInventory patterns = getPatterns();
        for (int index = 0; index < this.internalInventory.length && index < patterns.getSizeInventory(); index++) {
            if (WildcardPatternGenerator.isWildcardPattern(patterns.getStackInSlot(index))) {
                return true;
            }
        }
        return false;
    }

    private void registerExpandedPatterns(int index, ItemStack stack) {
        registerExpandedPatterns(index, stack, null);
    }

    private void registerExpandedPatterns(int index, ItemStack stack, NBTTagCompound savedActivePatternTag) {
        if (index < 0 || index >= this.internalInventory.length) {
            return;
        }

        removeDetachedWildcardMappings();

        if (!WildcardPatternGenerator.isWildcardPattern(stack)) {
            return;
        }

        MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> targetSlot = this.internalInventory[index];
        if (targetSlot != null) {
            this.patternDetailsPatternSlotMap.values().removeIf(s -> s == targetSlot);
        }

        MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> slot = getOrCreateWildcardSlot(index);
        if (slot == null) {
            return;
        }

        if (slot != targetSlot) {
            this.patternDetailsPatternSlotMap.values().removeIf(s -> s == slot);
        }
        if (CompositeWildcardPatternGenerator.isCompositeWildcardPattern(stack)) removeInventoryRecipeCache(slot);

        List<ICraftingPatternDetails> detailsList = getExpandedDetails(slot, stack, getWorld());
        if (slot instanceof WildcardPatternSlot wildcardSlot) {
            wildcardSlot.restoreActivePatternDetails(savedActivePatternTag, detailsList);
        }
        for (ICraftingPatternDetails details : detailsList) {
            this.patternDetailsPatternSlotMap.put(details, slot);
        }
    }

    private void removeDetachedWildcardMappings() {
        this.patternDetailsPatternSlotMap.values()
            .removeIf(s -> s instanceof WildcardPatternSlot && !isCurrentInternalSlot(s));
    }

    private boolean isCurrentInternalSlot(MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> slot) {
        for (MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> current : this.internalInventory) {
            if (current == slot) {
                return true;
            }
        }
        return false;
    }

    private static Map<Integer, NBTTagCompound> readSavedActivePatternTags(NBTTagCompound source) {
        Map<Integer, NBTTagCompound> result = new HashMap<>();
        if (source == null || !source.hasKey("internalInventory", NBT.TAG_LIST)) {
            return result;
        }
        NBTTagList inventory = source.getTagList("internalInventory", NBT.TAG_COMPOUND);
        for (int index = 0; index < inventory.tagCount(); index++) {
            NBTTagCompound slotWrapper = inventory.getCompoundTagAt(index);
            int patternSlot = slotWrapper.getInteger("patternSlot");
            NBTTagCompound slotTag = slotWrapper.getCompoundTag("patternSlotNBT");
            if (slotTag.hasKey(WildcardPatternSlot.KEY_ACTIVE_PATTERN, NBT.TAG_COMPOUND)
                || slotTag.hasKey(WildcardPatternSlot.KEY_ACTIVE_PATTERN_ID)) {
                result.put(Integer.valueOf(patternSlot), slotTag);
            }
        }
        return result;
    }

    private void removeInventoryRecipeCache(MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> slot) {
        Iterable<?> processingLogics = getProcessingLogics();
        if (processingLogics == null) {
            return;
        }
        for (Object processingLogic : processingLogics) {
            invokeRemoveInventoryRecipeCache(processingLogic, slot);
        }
    }

    private Iterable<?> getProcessingLogics() {
        Field field = findField(((Object) this).getClass(), "processingLogics");
        if (field == null) {
            return null;
        }
        try {
            field.setAccessible(true);
            Object value = field.get(this);
            if (value instanceof Iterable<?> iterable) {
                return iterable;
            }
        } catch (IllegalAccessException | SecurityException ignored) {
            // GTNH 2.9 removed this field; cache clearing is best-effort for older GT versions.
        }
        return null;
    }

    private static Field findField(Class<?> type, String name) {
        Class<?> current = type;
        while (current != null) {
            try {
                return current.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        return null;
    }

    private static void invokeRemoveInventoryRecipeCache(
        Object processingLogic,
        MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> slot) {
        if (processingLogic == null) {
            return;
        }
        for (Method method : processingLogic.getClass()
            .getMethods()) {
            if (!"removeInventoryRecipeCache".equals(method.getName()) || method.getParameterTypes().length != 1) {
                continue;
            }
            if (!method.getParameterTypes()[0].isInstance(slot)) {
                continue;
            }
            try {
                method.invoke(processingLogic, slot);
            } catch (ReflectiveOperationException | SecurityException ignored) {
                // Optional compatibility path only; stale cache is less dangerous than crashing the hatch.
            }
            return;
        }
    }

    private MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> findWildcardPatternSlot(
        ICraftingPatternDetails patternDetails) {
        ItemStack requestedPattern = patternDetails.getPattern();
        if (requestedPattern == null) {
            return null;
        }

        World world = getWorld();
        IInventory patterns = getPatterns();
        for (int index = 0; index < this.internalInventory.length && index < patterns.getSizeInventory(); index++) {
            MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> slot = this.internalInventory[index];
            ItemStack stack = patterns.getStackInSlot(index);
            if (slot == null || !WildcardPatternGenerator.isWildcardPattern(stack)) {
                continue;
            }

            for (ICraftingPatternDetails generated : getExpandedDetails(slot, stack, world)) {
                if (arePatternDetailsEqual(generated, patternDetails)) {
                    return slot;
                }
            }
        }
        return null;
    }

    private MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> getOrCreateWildcardSlot(int index) {
        if (index < 0 || index >= this.internalInventory.length) {
            return null;
        }

        MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> slot = this.internalInventory[index];
        IInventory patterns = getPatterns();
        if (patterns == null || index >= patterns.getSizeInventory()) {
            return slot;
        }

        ItemStack stack = patterns.getStackInSlot(index);
        if (!WildcardPatternGenerator.isWildcardPattern(stack) || slot instanceof WildcardPatternSlot) {
            return slot;
        }

        WildcardPatternSlot wrapped = new WildcardPatternSlot((MTEHatchCraftingInputME) (Object) this, stack, slot);
        this.internalInventory[index] = wrapped;
        return wrapped;
    }

    private static List<ICraftingPatternDetails> getExpandedDetails(
        MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> slot,
        ItemStack stack,
        World world) {
        if (slot instanceof WildcardPatternSlot wildcardSlot) {
            return wildcardSlot.getExpandedDetails(stack, world);
        }
        return WildcardPatternGenerator.generateAllDetails(stack, world);
    }

    private static boolean arePatternDetailsEqual(ICraftingPatternDetails left, ICraftingPatternDetails right) {
        if (left == right) {
            return true;
        }
        if (left == null || right == null) {
            return false;
        }
        ItemStack leftPattern = left.getPattern();
        ItemStack rightPattern = right.getPattern();
        if (leftPattern == rightPattern) {
            return true;
        }
        if (leftPattern == null || rightPattern == null) {
            return false;
        }
        if (leftPattern.getItem() != rightPattern.getItem() || leftPattern.getItemDamage() != rightPattern.getItemDamage()) {
            return false;
        }
        if (CompositeWildcardPatternGenerator.isCompositeWildcardPattern(leftPattern)
            || CompositeWildcardPatternGenerator.isCompositeWildcardPattern(rightPattern)) {
            return CompositeRecipeExclusions.exactMatches(leftPattern, rightPattern);
        }
        String leftId = WildcardPatternGenerator.getGeneratedPatternId(leftPattern);
        String rightId = WildcardPatternGenerator.getGeneratedPatternId(rightPattern);
        if (!leftId.isEmpty() || !rightId.isEmpty()) {
            return leftId.equals(rightId);
        }
        NBTTagCompound leftTag = leftPattern.getTagCompound();
        NBTTagCompound rightTag = rightPattern.getTagCompound();
        if (leftTag == rightTag) {
            return true;
        }
        if (leftTag == null || rightTag == null) {
            return false;
        }
        return leftTag.equals(rightTag);
    }

    private World getWorld() {
        return ((MTEHatchCraftingInputME) (Object) this).getBaseMetaTileEntity()
            .getWorld();
    }

    private static final class WildcardPatternSlot extends MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> {

        private static final String KEY_ACTIVE_PATTERN = "WildcardActivePattern";
        private static final String KEY_ACTIVE_PATTERN_ID = "WildcardActivePatternId";

        private ICraftingPatternDetails activePatternDetails;
        private ItemStack activePatternStack;
        private String activeGeneratedPatternId = "";
        private String cachedSignature;
        private List<ICraftingPatternDetails> cachedExpandedDetails = java.util.Collections.emptyList();
        private CompositeRecipeExclusions.Index cachedExclusions;
        private Set<NBTTagCompound> cachedAllowedCompositeKeys = java.util.Collections.emptySet();
        private boolean excludedActiveBlocked;
        private static final String KEY_EXCLUDED_ACTIVE_BLOCKED = "WildcardExcludedActiveBlocked";

        private WildcardPatternSlot(
            MTEHatchCraftingInputME parent,
            ItemStack pattern,
            MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> originalSlot) {
            super(pattern, parent);
            if (originalSlot != null) {
                for (ItemStack itemStack : originalSlot.getItemInputs()) {
                    if (itemStack != null) {
                        this.itemInventory.add(itemStack.copy());
                    }
                }
                for (FluidStack fluidStack : originalSlot.getFluidInputs()) {
                    if (fluidStack != null) {
                        this.fluidInventory.add(fluidStack.copy());
                    }
                }
            }
        }

        private void setActivePatternDetails(ICraftingPatternDetails activePatternDetails) {
            this.activePatternDetails = activePatternDetails;
            setActivePatternStack(activePatternDetails == null ? null : activePatternDetails.getPattern());
        }

        private void setActivePatternStack(ItemStack activePattern) {
            this.activePatternStack = activePattern == null ? null : activePattern.copy();
            this.activeGeneratedPatternId = WildcardPatternGenerator.getGeneratedPatternId(activePattern);
        }

        private String getActiveGeneratedPatternId() {
            return this.activeGeneratedPatternId;
        }

        private List<ICraftingPatternDetails> getExpandedDetails(ItemStack patternStack, World world) {
            if (isUnsupportedCompositePattern(patternStack)) {
                this.cachedSignature = null;
                this.cachedExpandedDetails = java.util.Collections.emptyList();
                return this.cachedExpandedDetails;
            }
            String signature = getPatternSignature(patternStack);
            if (!signature.equals(this.cachedSignature)) {
                this.cachedSignature = signature;
                this.cachedExpandedDetails = WildcardPatternGenerator.generateAllDetails(patternStack, world);
                this.cachedExclusions = CompositeRecipeExclusions.compile(patternStack);
                Set<NBTTagCompound> allowed = new HashSet<>();
                if (CompositeWildcardPatternGenerator.isCompositeWildcardPattern(patternStack)) {
                    for (ICraftingPatternDetails details : this.cachedExpandedDetails) {
                        NBTTagCompound key = details == null ? null : CompositeRecipeExclusions.keyForEncoded(details.getPattern());
                        if (key != null && this.cachedExclusions.allowsKey(key)) allowed.add(key);
                    }
                }
                this.cachedAllowedCompositeKeys = allowed;
            }
            return this.cachedExpandedDetails;
        }

        private CompositeRecipeExclusions.Index exclusions() {
            if (this.cachedExclusions == null) this.cachedExclusions = CompositeRecipeExclusions.compile(this.pattern);
            return this.cachedExclusions;
        }

        private boolean isExcludedPattern(ItemStack patternStack) {
            return CompositeWildcardPatternGenerator.isCompositeWildcardPattern(this.pattern)
                && !exclusions().allows(patternStack);
        }

        private boolean hasExcludedActivePattern() {
            if (this.excludedActiveBlocked) return hasStoredInputs();
            if (this.activePatternStack != null && isExcludedPattern(this.activePatternStack)) {
                this.excludedActiveBlocked = hasStoredInputs();
                return this.excludedActiveBlocked;
            }
            return false;
        }

        private boolean canAcceptPattern(ICraftingPatternDetails patternDetails) {
            releaseObsoleteActivePatternWhenEmpty();
            if (isUnsupportedCompositePattern(this.pattern)
                || patternDetails != null && isUnsupportedCompositePattern(patternDetails.getPattern())
                || isUnsupportedCompositePattern(this.activePatternStack)) return false;
            if (hasExcludedActivePattern()) return false;
            if (patternDetails != null && CompositeWildcardPatternGenerator.isCompositeWildcardPattern(this.pattern)) {
                ItemStack requested = patternDetails.getPattern();
                if (isExcludedPattern(requested)) return false;
                if (this.cachedSignature == null) getCachedOrGeneratedDetails();
                NBTTagCompound key = CompositeRecipeExclusions.keyForEncoded(requested);
                if (key == null || !this.cachedAllowedCompositeKeys.contains(key)) return false;
            }
            if (patternDetails == null || isEmpty()) {
                return true;
            }
            String requestedId = WildcardPatternGenerator.getGeneratedPatternId(patternDetails.getPattern());
            if (requestedId.isEmpty()) {
                return false;
            }
            if (this.activeGeneratedPatternId.isEmpty()) {
                ICraftingPatternDetails recovered = recoverActiveDetails(getCachedOrGeneratedDetails());
                if (CompositeWildcardPatternGenerator.isCompositeWildcardPattern(this.pattern)) {
                    return recovered != null && CompositeRecipeExclusions.exactMatches(
                        patternDetails.getPattern(), recovered.getPattern());
                }
                return requestedId.equals(WildcardPatternGenerator.getGeneratedPatternId(
                    recovered == null ? null : recovered.getPattern()));
            }
            if (CompositeWildcardPatternGenerator.isCompositeWildcardPattern(this.pattern)) {
                return CompositeRecipeExclusions.exactMatches(patternDetails.getPattern(), this.activePatternStack);
            }
            return requestedId.equals(this.activeGeneratedPatternId);
        }

        private void restoreActivePatternDetails(
            NBTTagCompound savedActivePatternTag,
            List<ICraftingPatternDetails> detailsList) {
            if (isUnsupportedCompositePattern(this.pattern) || this.activePatternDetails != null || !hasStoredInputs()) {
                return;
            }
            if (savedActivePatternTag != null && savedActivePatternTag.hasKey(KEY_EXCLUDED_ACTIVE_BLOCKED)) {
                this.excludedActiveBlocked = !savedActivePatternTag.hasKey(KEY_EXCLUDED_ACTIVE_BLOCKED, NBT.TAG_BYTE)
                    || savedActivePatternTag.getBoolean(KEY_EXCLUDED_ACTIVE_BLOCKED);
            }
            String savedId = savedActivePatternTag == null ? "" : savedActivePatternTag.getString(KEY_ACTIVE_PATTERN_ID);
            ItemStack savedActivePattern = null;
            if (savedActivePatternTag != null && savedActivePatternTag.hasKey(KEY_ACTIVE_PATTERN, NBT.TAG_COMPOUND)) {
                savedActivePattern = ItemStack.loadItemStackFromNBT(savedActivePatternTag.getCompoundTag(KEY_ACTIVE_PATTERN));
                if (this.excludedActiveBlocked || isExcludedPattern(savedActivePattern)) {
                    this.excludedActiveBlocked = true;
                    setActivePatternStack(savedActivePattern);
                    return;
                }
                if (isUnsupportedCompositePattern(savedActivePattern)) {
                    // Keep the obsolete active marker quarantined so a later cache lookup cannot
                    // infer a different recipe from its already-buffered real inputs.
                    setActivePatternStack(savedActivePattern);
                    return;
                }
                if (savedId.isEmpty()) {
                    savedId = WildcardPatternGenerator.getGeneratedPatternId(savedActivePattern);
                }
            }
            if (this.excludedActiveBlocked) return;
            if (savedActivePattern == null && CompositeWildcardPatternGenerator.isCompositeWildcardPattern(this.pattern)
                && exclusions().hasExclusions()) {
                // With no exact active recipe, buffered inputs must not be reinterpreted as
                // another allowed output after a result was removed from this template.
                this.excludedActiveBlocked = true;
                return;
            }

            ICraftingPatternDetails restored = findMatchingPatternDetails(savedId, detailsList);
            if (restored != null && savedActivePattern != null
                && CompositeWildcardPatternGenerator.isCompositeWildcardPattern(this.pattern)
                && !CompositeRecipeExclusions.exactMatches(restored.getPattern(), savedActivePattern)) restored = null;
            if (restored == null) {
                restored = findMatchingPatternDetails(savedActivePattern, detailsList);
            }
            if (restored == null && savedActivePattern != null) {
                ICraftingPatternDetails savedDetails = createDetailsFromPattern(savedActivePattern);
                if (savedDetails != null && inputsMatchSlot(savedDetails)) {
                    restored = savedDetails;
                }
            }
            if (restored == null) {
                restored = recoverActiveDetails(detailsList);
            }
            setActivePatternDetails(restored);
        }

        @Override
        public ICraftingPatternDetails getPatternDetails() {
            releaseObsoleteActivePatternWhenEmpty();
            if (hasExcludedActivePattern()) return null;
            if (isUnsupportedCompositePattern(this.pattern) || isUnsupportedCompositePattern(this.activePatternStack)) {
                this.cachedSignature = null;
                this.cachedExpandedDetails = java.util.Collections.emptyList();
                return null;
            }
            if (this.activePatternDetails != null) {
                if (!hasStoredInputs()) {
                    setActivePatternDetails(null);
                    return super.getPatternDetails();
                }
                return this.activePatternDetails;
            }
            if (hasStoredInputs()) {
                if (this.activePatternStack != null) {
                    ICraftingPatternDetails savedDetails = createDetailsFromPattern(this.activePatternStack);
                    if (savedDetails != null && inputsMatchSlot(savedDetails)) {
                        setActivePatternDetails(savedDetails);
                        return this.activePatternDetails;
                    }
                }
                setActivePatternDetails(recoverActiveDetails(getCachedOrGeneratedDetails()));
                return this.activePatternDetails;
            }
            return super.getPatternDetails();
        }

        @Override
        public NBTTagCompound writeToNBT(NBTTagCompound nbt) {
            releaseObsoleteActivePatternWhenEmpty();
            boolean hasInputs = hasStoredInputs();
            NBTTagCompound written = super.writeToNBT(nbt);
            if (hasExcludedActivePattern()) written.setBoolean(KEY_EXCLUDED_ACTIVE_BLOCKED, true);
            else written.removeTag(KEY_EXCLUDED_ACTIVE_BLOCKED);
            if (hasInputs && this.activePatternDetails == null
                && !isUnsupportedCompositePattern(this.pattern)
                && !isUnsupportedCompositePattern(this.activePatternStack) && !this.excludedActiveBlocked) {
                setActivePatternDetails(recoverActiveDetails(getCachedOrGeneratedDetails()));
            }
            ItemStack activePattern = this.activePatternStack;
            if (hasInputs && activePattern != null
                && (!this.activeGeneratedPatternId.isEmpty() || isUnsupportedCompositePattern(activePattern))) {
                NBTTagCompound activeTag = new NBTTagCompound();
                activePattern.writeToNBT(activeTag);
                written.setTag(KEY_ACTIVE_PATTERN, activeTag);
                if (this.activeGeneratedPatternId.isEmpty()) written.removeTag(KEY_ACTIVE_PATTERN_ID);
                else written.setString(KEY_ACTIVE_PATTERN_ID, this.activeGeneratedPatternId);
            } else {
                written.removeTag(KEY_ACTIVE_PATTERN);
                written.removeTag(KEY_ACTIVE_PATTERN_ID);
            }
            return written;
        }

        private void releaseObsoleteActivePatternWhenEmpty() {
            if ((isUnsupportedCompositePattern(this.activePatternStack) || this.excludedActiveBlocked) && !hasStoredInputs()) {
                this.excludedActiveBlocked = false;
                setActivePatternDetails(null);
            }
        }

        private List<ICraftingPatternDetails> getCachedOrGeneratedDetails() {
            if (isUnsupportedCompositePattern(this.pattern)) {
                this.cachedSignature = null;
                this.cachedExpandedDetails = java.util.Collections.emptyList();
                return this.cachedExpandedDetails;
            }
            if (this.pattern == null) {
                return this.cachedExpandedDetails;
            }
            World world = this.parentMTE.getBaseMetaTileEntity().getWorld();
            if (world == null) {
                return this.cachedExpandedDetails;
            }
            return getExpandedDetails(this.pattern, world);
        }

        private ICraftingPatternDetails recoverActiveDetails(List<ICraftingPatternDetails> detailsList) {
            if (isUnsupportedCompositePattern(this.pattern) || this.excludedActiveBlocked || detailsList == null || detailsList.isEmpty()) {
                return null;
            }
            if (this.activePatternStack == null && CompositeWildcardPatternGenerator.isCompositeWildcardPattern(this.pattern)
                && exclusions().hasExclusions() && hasStoredInputs()) {
                this.excludedActiveBlocked = true;
                return null;
            }
            ICraftingPatternDetails recovered = null;
            for (ICraftingPatternDetails details : detailsList) {
                if (details == null || isUnsupportedCompositePattern(details.getPattern()) || isExcludedPattern(details.getPattern())) continue;
                if (!inputsMatchSlot(details)) {
                    continue;
                }
                if (recovered != null && !arePatternStacksEqual(recovered.getPattern(), details.getPattern())) {
                    return null;
                }
                recovered = details;
            }
            return recovered;
        }

        private ICraftingPatternDetails createDetailsFromPattern(ItemStack patternStack) {
            if (patternStack == null || isUnsupportedCompositePattern(this.pattern)
                || isUnsupportedCompositePattern(patternStack) || this.excludedActiveBlocked || isExcludedPattern(patternStack)) {
                return null;
            }
            World world = this.parentMTE.getBaseMetaTileEntity().getWorld();
            return WildcardPatternGenerator.createDetailForCurrentStack(patternStack.copy(), world);
        }

        private boolean inputsMatchSlot(ICraftingPatternDetails details) {
            IAEItemStack[] inputs = details == null ? null : details.getInputs();
            if (inputs == null) {
                return false;
            }
            boolean sawInput = false;
            for (IAEItemStack input : inputs) {
                if (input == null) {
                    continue;
                }
                ItemStack inputStack = input.getItemStack();
                if (inputStack == null) {
                    continue;
                }
                sawInput = true;
                if (inputStack.getItem() instanceof ItemFluidDrop) {
                    FluidStack fluidStack = ItemFluidDrop.getFluidStack(inputStack);
                    if (fluidStack == null || countStoredFluid(fluidStack) < getRequiredFluidAmount(fluidStack, inputs)) {
                        return false;
                    }
                    continue;
                }
                if (countStoredItems(inputStack) < getRequiredItemAmount(inputStack, inputs)) {
                    return false;
                }
            }
            return sawInput && storedItemsCoveredByPattern(inputs) && storedFluidsCoveredByPattern(inputs);
        }

        private long getRequiredItemAmount(ItemStack expected, IAEItemStack[] inputs) {
            long required = 0L;
            for (IAEItemStack input : inputs) {
                if (input == null) {
                    continue;
                }
                ItemStack inputStack = input.getItemStack();
                if (inputStack == null || inputStack.getItem() instanceof ItemFluidDrop
                    || !GTUtility.areStacksEqual(inputStack, expected)) {
                    continue;
                }
                required += Math.max(Math.max(1L, input.getStackSize()), inputStack.stackSize);
            }
            return required;
        }

        private long getRequiredFluidAmount(FluidStack expected, IAEItemStack[] inputs) {
            long required = 0L;
            for (IAEItemStack input : inputs) {
                if (input == null) {
                    continue;
                }
                ItemStack inputStack = input.getItemStack();
                if (inputStack == null || !(inputStack.getItem() instanceof ItemFluidDrop)) {
                    continue;
                }
                FluidStack fluidStack = ItemFluidDrop.getFluidStack(inputStack);
                if (fluidStack != null && GTUtility.areFluidsEqual(fluidStack, expected)) {
                    required += Math.max(1L, fluidStack.amount);
                }
            }
            return required;
        }

        private long countStoredItems(ItemStack expected) {
            long count = 0L;
            for (ItemStack stored : this.itemInventory) {
                if (stored != null && stored.stackSize > 0 && GTUtility.areStacksEqual(stored, expected)) {
                    count += stored.stackSize;
                }
            }
            return count;
        }

        private long countStoredFluid(FluidStack expected) {
            long amount = 0L;
            for (FluidStack stored : this.fluidInventory) {
                if (stored != null && stored.amount > 0 && GTUtility.areFluidsEqual(stored, expected)) {
                    amount += stored.amount;
                }
            }
            return amount;
        }

        private boolean storedItemsCoveredByPattern(IAEItemStack[] inputs) {
            for (ItemStack stored : this.itemInventory) {
                if (stored != null && stored.stackSize > 0 && !patternHasItemInput(stored, inputs)) {
                    return false;
                }
            }
            return true;
        }

        private boolean storedFluidsCoveredByPattern(IAEItemStack[] inputs) {
            for (FluidStack stored : this.fluidInventory) {
                if (stored != null && stored.amount > 0 && !patternHasFluidInput(stored, inputs)) {
                    return false;
                }
            }
            return true;
        }

        private boolean patternHasItemInput(ItemStack stored, IAEItemStack[] inputs) {
            for (IAEItemStack input : inputs) {
                if (input == null) {
                    continue;
                }
                ItemStack inputStack = input.getItemStack();
                if (inputStack != null && !(inputStack.getItem() instanceof ItemFluidDrop)
                    && GTUtility.areStacksEqual(stored, inputStack)) {
                    return true;
                }
            }
            return false;
        }

        private boolean patternHasFluidInput(FluidStack stored, IAEItemStack[] inputs) {
            for (IAEItemStack input : inputs) {
                if (input == null) {
                    continue;
                }
                ItemStack inputStack = input.getItemStack();
                if (inputStack == null || !(inputStack.getItem() instanceof ItemFluidDrop)) {
                    continue;
                }
                FluidStack fluidStack = ItemFluidDrop.getFluidStack(inputStack);
                if (fluidStack != null && GTUtility.areFluidsEqual(stored, fluidStack)) {
                    return true;
                }
            }
            return false;
        }

        private boolean hasStoredInputs() {
            return !isEmpty();
        }

        private static ICraftingPatternDetails findMatchingPatternDetails(
            String savedId,
            List<ICraftingPatternDetails> detailsList) {
            if (savedId == null || savedId.isEmpty() || detailsList == null || detailsList.isEmpty()) {
                return null;
            }
            for (ICraftingPatternDetails details : detailsList) {
                if (details != null && savedId.equals(WildcardPatternGenerator.getGeneratedPatternId(details.getPattern()))) {
                    return details;
                }
            }
            return null;
        }

        private static ICraftingPatternDetails findMatchingPatternDetails(
            ItemStack savedActivePattern,
            List<ICraftingPatternDetails> detailsList) {
            if (savedActivePattern == null || detailsList == null || detailsList.isEmpty()) {
                return null;
            }
            for (ICraftingPatternDetails details : detailsList) {
                if (details != null && arePatternStacksEqual(savedActivePattern, details.getPattern())) {
                    return details;
                }
            }
            return null;
        }

        private static boolean arePatternStacksEqual(ItemStack left, ItemStack right) {
            if (left == right) {
                return true;
            }
            if (left == null || right == null) {
                return false;
            }
            if (left.getItem() != right.getItem() || left.getItemDamage() != right.getItemDamage()) {
                return false;
            }
            if (CompositeWildcardPatternGenerator.isCompositeWildcardPattern(left)
                || CompositeWildcardPatternGenerator.isCompositeWildcardPattern(right)) {
                return CompositeRecipeExclusions.exactMatches(left, right);
            }
            String leftId = WildcardPatternGenerator.getGeneratedPatternId(left);
            String rightId = WildcardPatternGenerator.getGeneratedPatternId(right);
            if (!leftId.isEmpty() || !rightId.isEmpty()) {
                return leftId.equals(rightId);
            }
            NBTTagCompound leftTag = left.getTagCompound();
            NBTTagCompound rightTag = right.getTagCompound();
            if (leftTag == rightTag) {
                return true;
            }
            return leftTag != null && leftTag.equals(rightTag);
        }

        @Override
        public GTDualInputPattern getPatternInputs() {
            ICraftingPatternDetails details = getPatternDetails();
            GTDualInputPattern dualInputs = new GTDualInputPattern();
            if (details == null) {
                dualInputs.inputItems = GTValues.emptyItemStackArray;
                dualInputs.inputFluid = GTValues.emptyFluidStackArray;
                return dualInputs;
            }
            ItemStack[] inputItems = this.parentMTE.getSharedItems();
            FluidStack[] inputFluids = GTValues.emptyFluidStackArray;

            for (IAEItemStack singleInput : details.getInputs()) {
                if (singleInput == null) {
                    continue;
                }
                ItemStack singleInputItemStack = singleInput.getItemStack();
                if (singleInputItemStack.getItem() instanceof ItemFluidDrop) {
                    FluidStack fluidStack = ItemFluidDrop.getFluidStack(singleInputItemStack);
                    if (fluidStack != null) {
                        inputFluids = org.apache.commons.lang3.ArrayUtils.addAll(inputFluids, fluidStack);
                    }
                } else {
                    inputItems = org.apache.commons.lang3.ArrayUtils.addAll(inputItems, singleInputItemStack);
                }
            }

            dualInputs.inputItems = inputItems;
            dualInputs.inputFluid = inputFluids;
            return dualInputs;
        }

        private static String getPatternSignature(ItemStack stack) {
            if (stack == null) {
                return "";
            }
            NBTTagCompound tag = stack.getTagCompound();
            return stack.getItemDamage() + ":" + (tag == null ? "" : tag.toString());
        }
    }
}
