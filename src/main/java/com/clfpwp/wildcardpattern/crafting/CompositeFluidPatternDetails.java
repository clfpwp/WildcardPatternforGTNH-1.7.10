package com.clfpwp.wildcardpattern.crafting;

import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import com.glodblock.github.common.item.ItemFluidDrop;
import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

/** Preserve fluid-drop compatibility arrays for GT while exposing real fluid inputs and outputs to AE2. */
public final class CompositeFluidPatternDetails extends WildcardPatternDetails {

    private final IAEStack<?>[] aeInputs;
    private final IAEStack<?>[] condensedAeInputs;
    private final IAEStack<?>[] aeOutputs;
    private final IAEStack<?>[] condensedAeOutputs;

    public CompositeFluidPatternDetails(ItemStack stack, World world) {
        super(stack, world);
        this.aeInputs = convert(getInputs());
        this.condensedAeInputs = convert(getCondensedInputs());
        this.aeOutputs = convert(getOutputs());
        this.condensedAeOutputs = convert(getCondensedOutputs());
    }

    private static IAEStack<?>[] convert(IAEItemStack[] inputs) {
        IAEStack<?>[] result = new IAEStack<?>[inputs.length];
        for (int i = 0; i < inputs.length; i++) {
            IAEItemStack input = inputs[i];
            if (input == null) continue;
            if (FixedFluidSupport.isFluid(input.getItemStack())) {
                IAEFluidStack fluid = ItemFluidDrop.getAeFluidStack(input);
                if (fluid == null || fluid.getStackSize() <= 0 || fluid.getStackSize() > Integer.MAX_VALUE) {
                    throw new IllegalArgumentException("Invalid pattern fluid");
                }
                if (!java.util.Objects.equals(FixedFluidSupport.getFluid(input.getItemStack()).tag, fluid.getFluidStack().tag)) {
                    throw new IllegalArgumentException("Target AE2 does not preserve fluid NBT");
                }
                result[i] = fluid;
            } else {
                result[i] = input;
            }
        }
        return result;
    }

    @Override
    public IAEStack<?>[] getAEInputs() { return this.aeInputs; }

    @Override
    public IAEStack<?>[] getCondensedAEInputs() { return this.condensedAeInputs; }

    @Override
    public IAEStack<?>[] getAEOutputs() { return this.aeOutputs; }

    @Override
    public IAEStack<?>[] getCondensedAEOutputs() { return this.condensedAeOutputs; }

    @Override
    public boolean isValidItemForSlot(int index, IAEStack<?> input, World world) {
        if (index < 0 || index >= this.aeInputs.length || input == null) return false;
        IAEStack<?> expected = this.aeInputs[index];
        if (expected instanceof IAEFluidStack fluid && input instanceof IAEFluidStack supplied) {
            return fluid.getFluidStack().isFluidEqual(supplied.getFluidStack());
        }
        return input instanceof IAEItemStack item && super.isValidItemForSlot(index, item.getItemStack(), world);
    }
}
