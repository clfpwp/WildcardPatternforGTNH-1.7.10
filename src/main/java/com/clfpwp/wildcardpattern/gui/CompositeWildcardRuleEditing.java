package com.clfpwp.wildcardpattern.gui;

import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;
import com.clfpwp.wildcardpattern.compat.MoltenMaterialSupport;
import com.clfpwp.wildcardpattern.crafting.WildcardPatternEntry;
import com.clfpwp.wildcardpattern.item.CompositeMoltenInput;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;

final class CompositeWildcardRuleEditing {

    private CompositeWildcardRuleEditing() {}

    static WildcardPatternEntry fromDroppedStack(ItemStack stack) {
        ItemStack single = stack == null ? null : stack.copy();
        if (single != null) single.stackSize = 1;
        return toOreDict(WildcardPatternEntry.fromStack(single));
    }

    static WildcardPatternEntry toOreDict(WildcardPatternEntry entry) {
        if (!entry.canOreDict()) {
            return emptyEntry(entry, true);
        }
        entry.convertToOreDict();
        return entry;
    }

    static WildcardPatternEntry updateMatcher(WildcardPatternEntry entry, String value) {
        if (value == null || value.trim().isEmpty()) {
            return emptyEntry(entry, entry.isOreDict());
        }
        if (!entry.isOreDict() && entry.isEmpty() && WildcardPatternEntry.looksLikeOreDictPattern(value)) {
            entry = emptyEntry(entry, true);
        }
        entry.setMatcher(value);
        return entry;
    }

    /** Reserved composite ore-rule prefix; it is not registered in OreDictionary. */
    static boolean isMoltenMatcher(String value) {
        String matcher = value == null ? "" : value.trim();
        return matcher.regionMatches(true, 0, "molten", 0, "molten".length());
    }

    static CompositeMoltenInput fromDroppedMoltenStack(CompositeMoltenInput previous, ItemStack stack) {
        return fromDroppedMoltenStack(previous, stack, MoltenMaterialSupport::isMolten);
    }

    static CompositeMoltenInput fromDroppedMoltenStack(
        CompositeMoltenInput previous,
        ItemStack stack,
        java.util.function.Predicate<FluidStack> isMolten) {
        InputDrop dropped = fromDroppedInput(previous, true, stack, isMolten);
        if (!dropped.isMolten()) throw new IllegalArgumentException("Drop a recognized, untagged molten material");
        return dropped.moltenInput;
    }

    static InputDrop fromDroppedInput(CompositeMoltenInput previous, boolean moltenMode, ItemStack stack) {
        return fromDroppedInput(previous, moltenMode, stack, MoltenMaterialSupport::isMolten);
    }

    static InputDrop fromDroppedInput(
        CompositeMoltenInput previous,
        boolean moltenMode,
        ItemStack stack,
        java.util.function.Predicate<FluidStack> isMolten) {
        ItemStack decoded = FixedFluidSupport.fromDroppedStack(stack);
        FluidStack fluid = FixedFluidSupport.getFluid(decoded);
        if (fluid != null) {
            if (fluid.tag != null || !isMolten.test(fluid)) {
                throw new IllegalArgumentException("Drop a recognized, untagged molten material");
            }
            return new InputDrop(previous.withMatcher("molten*"), null, decoded);
        }
        if (decoded == null) {
            throw new IllegalArgumentException("Drop a recognized, untagged molten material");
        }
        return new InputDrop(null, fromDroppedStack(decoded), decoded);
    }

    static final class InputDrop {
        final CompositeMoltenInput moltenInput;
        final WildcardPatternEntry itemInput;
        final ItemStack representativeStack;

        private InputDrop(CompositeMoltenInput moltenInput, WildcardPatternEntry itemInput, ItemStack representativeStack) {
            this.moltenInput = moltenInput;
            this.itemInput = itemInput;
            this.representativeStack = representativeStack == null ? null : representativeStack.copy();
        }

        boolean isMolten() {
            return this.moltenInput != null;
        }
    }

    static WildcardPatternEntry emptyEntry(WildcardPatternEntry previous, boolean oreDictMode) {
        // Omit Stack and Display so loading an empty rule cannot restore the dragged item's name.
        NBTTagCompound tag = new NBTTagCompound();
        tag.setBoolean("Mode", oreDictMode);
        tag.setLong("Amount", previous.getAmountLong());
        tag.setString("Matcher", "");
        return WildcardPatternEntry.fromNbt(tag);
    }
}
