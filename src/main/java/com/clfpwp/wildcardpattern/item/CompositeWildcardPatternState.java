package com.clfpwp.wildcardpattern.item;

import java.util.ArrayList;
import java.util.List;

import com.clfpwp.wildcardpattern.crafting.WildcardPatternEntry;
import com.clfpwp.wildcardpattern.crafting.CompositeRecipeExclusions;
import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.Constants.NBT;

public final class CompositeWildcardPatternState {

    private static final String KEY_CONFIG_VERSION = "CompositeConfigVersion";
    private static final int CONFIG_VERSION = 3;
    private static final int PREVIOUS_CONFIG_VERSION = 2;
    private static final String KEY_WILDCARD_INPUT = "CompositeWildcardInput";
    private static final String KEY_MOLTEN_INPUT = "CompositeMoltenInput";
    private static final String KEY_MOLTEN_OUTPUT = "CompositeMoltenOutput";
    private static final String KEY_WILDCARD_OUTPUT = "CompositeWildcardOutput";
    private static final String KEY_FIXED_INPUTS = "CompositeWildcardFixedInputs";
    private static final String KEY_FIXED_INPUT_COUNT = "Cnt";
    private static final String KEY_FLUID_INPUT = "FluidInput";
    private static final String KEY_FLUID_UNIT = "FluidUnit";
    private static final String KEY_EXPANDED_PATTERN_COUNT = "CompositeWildcardExpandedPatternCount";
    private static final String KEY_SELECTED_MATERIAL = "WildcardSelectedMaterial";
    private static final String KEY_GENERATED_PATTERN_ID = "WildcardGeneratedPatternId";
    public static final int MAX_FIXED_INPUTS = 4;

    private CompositeWildcardPatternState() {}

    public static void ensureInitialized(ItemStack stack) {
        if (stack == null) return;
        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null || !hasConfigurationData(tag)) {
            resetConfiguration(stack);
            return;
        }
        // Reading an older or malformed configuration must never migrate or truncate it.
        if (!isCurrentConfiguration(stack)) return;
        if (tag.hasKey(KEY_MOLTEN_INPUT)) {
            // Older jars must see an empty rule, never an item substitute for this fluid input.
            tag.setTag(KEY_WILDCARD_INPUT, toEntryTag(null));
        }
        if (tag.hasKey(KEY_MOLTEN_OUTPUT)) tag.setTag(KEY_WILDCARD_OUTPUT, toEntryTag(null));
        cleanupLegacyPatternSlots(tag);
    }

    /** Strict, read-only schema check; the previous four-slot format remains readable without migration. */
    public static boolean isCurrentConfiguration(ItemStack stack) {
        return stack != null && isCurrentConfiguration(stack.getTagCompound());
    }

    private static boolean isCurrentConfiguration(NBTTagCompound tag) {
        if (tag == null || !tag.hasKey(KEY_CONFIG_VERSION, NBT.TAG_INT)
            || tag.getInteger(KEY_CONFIG_VERSION) != CONFIG_VERSION && tag.getInteger(KEY_CONFIG_VERSION) != PREVIOUS_CONFIG_VERSION
            || !tag.hasKey(KEY_WILDCARD_INPUT, NBT.TAG_COMPOUND)
            || !tag.hasKey(KEY_WILDCARD_OUTPUT, NBT.TAG_COMPOUND)
            || !tag.hasKey(KEY_FIXED_INPUTS, NBT.TAG_LIST)) return false;
        if (tag.getInteger(KEY_CONFIG_VERSION) == PREVIOUS_CONFIG_VERSION
            && (tag.hasKey(KEY_MOLTEN_OUTPUT) || tag.hasKey(CompositeRecipeExclusions.KEY))) return false;
        if (tag.hasKey(KEY_MOLTEN_OUTPUT) && !tag.hasKey(KEY_MOLTEN_OUTPUT, NBT.TAG_COMPOUND)
            || !CompositeRecipeExclusions.validConfiguration(tag)) return false;
        NBTTagList fixed = (NBTTagList) tag.getTag(KEY_FIXED_INPUTS);
        if (fixed.tagCount() > MAX_FIXED_INPUTS
            || fixed.tagCount() > 0 && fixed.func_150303_d() != NBT.TAG_COMPOUND) return false;
        for (int i = 0; i < fixed.tagCount(); i++) {
            NBTTagCompound entry = fixed.getCompoundTagAt(i);
            if (entry.hasNoTags()) continue;
            if (!(entry.hasKey("id", NBT.TAG_SHORT) || entry.hasKey("id", NBT.TAG_STRING))
                || !entry.hasKey("Damage", NBT.TAG_SHORT) || !entry.hasKey("Count", NBT.TAG_BYTE)
                || entry.hasKey("tag") && !entry.hasKey("tag", NBT.TAG_COMPOUND)
                || !entry.hasKey(KEY_FIXED_INPUT_COUNT, NBT.TAG_LONG)
                || entry.getLong(KEY_FIXED_INPUT_COUNT) <= 0
                || entry.getLong(KEY_FIXED_INPUT_COUNT) > Integer.MAX_VALUE
                || ItemStack.loadItemStackFromNBT(entry) == null
                || entry.hasKey(KEY_FLUID_INPUT) && !entry.hasKey(KEY_FLUID_INPUT, NBT.TAG_BYTE)
                || entry.hasKey(KEY_FLUID_UNIT) && (!entry.hasKey(KEY_FLUID_UNIT, NBT.TAG_STRING)
                    || !("B".equals(entry.getString(KEY_FLUID_UNIT)) || "mB".equals(entry.getString(KEY_FLUID_UNIT))))) {
                return false;
            }
        }
        return true;
    }

    /** Explicit editing operations may opt into the extended format; reads never call this method. */
    public static boolean upgradeConfiguration(ItemStack stack) {
        if (!isCurrentConfiguration(stack)) return false;
        stack.getTagCompound().setInteger(KEY_CONFIG_VERSION, CONFIG_VERSION);
        return true;
    }

    /** Start a blank extended configuration while retaining item identity and custom name. */
    public static void resetConfiguration(ItemStack stack) {
        if (stack == null) return;
        NBTTagCompound tag = getOrCreateTag(stack);
        for (String key : new ArrayList<String>(tag.func_150296_c())) {
            if (isConfigurationKey(key)) tag.removeTag(key);
        }
        tag.setInteger(KEY_CONFIG_VERSION, CONFIG_VERSION);
        tag.setTag(KEY_WILDCARD_INPUT, toEntryTag(null));
        tag.setTag(KEY_WILDCARD_OUTPUT, toEntryTag(null));
        NBTTagList fixed = new NBTTagList();
        for (int i = 0; i < MAX_FIXED_INPUTS; i++) fixed.appendTag(new NBTTagCompound());
        tag.setTag(KEY_FIXED_INPUTS, fixed);
    }

    private static boolean hasConfigurationData(NBTTagCompound tag) {
        for (Object value : tag.func_150296_c()) {
            if (isConfigurationKey((String) value)) return true;
        }
        return false;
    }

    private static boolean isConfigurationKey(String key) {
        return "in".equals(key) || "out".equals(key) || "crafting".equals(key)
            || "substitute".equals(key) || "beSubstitute".equals(key)
            || key.startsWith("Composite") && !"CompositeWildcardPattern".equals(key)
            || key.startsWith("Wildcard") && !"WildcardPattern".equals(key);
    }

    private static boolean prepareCurrentConfiguration(ItemStack stack) {
        ensureInitialized(stack);
        return isCurrentConfiguration(stack);
    }

    public static WildcardPatternEntry getWildcardInput(ItemStack stack) {
        if (!prepareCurrentConfiguration(stack)) return WildcardPatternEntry.fromStack(null);
        return WildcardPatternEntry.fromNbt(getOrCreateTag(stack).getCompoundTag(KEY_WILDCARD_INPUT));
    }

    public static void setWildcardInput(ItemStack stack, WildcardPatternEntry entry) {
        if (!prepareCurrentConfiguration(stack)) {
            return;
        }
        clearMoltenInput(stack);
        getOrCreateTag(stack).setTag(KEY_WILDCARD_INPUT, toEntryTag(entry));
    }

    public static boolean hasMoltenInput(ItemStack stack) {
        return isCurrentConfiguration(stack) && stack.getTagCompound().hasKey(KEY_MOLTEN_INPUT);
    }

    public static CompositeMoltenInput getMoltenInput(ItemStack stack) {
        if (!hasMoltenInput(stack)) return CompositeMoltenInput.empty();
        NBTTagCompound tag = stack.getTagCompound();
        return CompositeMoltenInput.fromNbt(tag.hasKey(KEY_MOLTEN_INPUT, NBT.TAG_COMPOUND)
            ? tag.getCompoundTag(KEY_MOLTEN_INPUT) : null);
    }

    public static void setMoltenInput(ItemStack stack, CompositeMoltenInput input) {
        if (!prepareCurrentConfiguration(stack)) return;
        NBTTagCompound tag = getOrCreateTag(stack);
        tag.setTag(KEY_MOLTEN_INPUT, (input == null ? CompositeMoltenInput.empty() : input).toNbt());
        tag.setTag(KEY_WILDCARD_INPUT, toEntryTag(null));
    }

    public static void clearMoltenInput(ItemStack stack) {
        if (prepareCurrentConfiguration(stack)) stack.getTagCompound().removeTag(KEY_MOLTEN_INPUT);
    }

    public static WildcardPatternEntry getWildcardOutput(ItemStack stack) {
        if (!prepareCurrentConfiguration(stack)) return WildcardPatternEntry.fromStack(null);
        return WildcardPatternEntry.fromNbt(getOrCreateTag(stack).getCompoundTag(KEY_WILDCARD_OUTPUT));
    }

    public static void setWildcardOutput(ItemStack stack, WildcardPatternEntry entry) {
        if (!prepareCurrentConfiguration(stack)) {
            return;
        }
        clearMoltenOutput(stack);
        getOrCreateTag(stack).setTag(KEY_WILDCARD_OUTPUT, toEntryTag(entry));
    }

    public static boolean hasMoltenOutput(ItemStack stack) {
        return isCurrentConfiguration(stack) && stack.getTagCompound().hasKey(KEY_MOLTEN_OUTPUT);
    }

    public static CompositeMoltenInput getMoltenOutput(ItemStack stack) {
        if (!hasMoltenOutput(stack)) return CompositeMoltenInput.empty();
        return CompositeMoltenInput.fromNbt(stack.getTagCompound().getCompoundTag(KEY_MOLTEN_OUTPUT));
    }

    public static void setMoltenOutput(ItemStack stack, CompositeMoltenInput output) {
        if (!prepareCurrentConfiguration(stack) || !upgradeConfiguration(stack)) return;
        NBTTagCompound tag = getOrCreateTag(stack);
        tag.setTag(KEY_MOLTEN_OUTPUT, (output == null ? CompositeMoltenInput.empty() : output).toNbt());
        tag.setTag(KEY_WILDCARD_OUTPUT, toEntryTag(null));
    }

    public static void clearMoltenOutput(ItemStack stack) {
        if (prepareCurrentConfiguration(stack)) stack.getTagCompound().removeTag(KEY_MOLTEN_OUTPUT);
    }

    public static List<ItemStack> getFixedInputs(ItemStack stack) {
        NBTTagList list = prepareCurrentConfiguration(stack)
            ? stack.getTagCompound().getTagList(KEY_FIXED_INPUTS, NBT.TAG_COMPOUND) : new NBTTagList();
        List<ItemStack> result = new ArrayList<>();
        for (int index = 0; index < list.tagCount() && result.size() < MAX_FIXED_INPUTS; index++) {
            NBTTagCompound fixedTag = list.getCompoundTagAt(index);
            ItemStack fixed = ItemStack.loadItemStackFromNBT(fixedTag);
            if (fixed != null && fixedTag.hasKey(KEY_FIXED_INPUT_COUNT)) {
                long count = fixedTag.getLong(KEY_FIXED_INPUT_COUNT);
                if (!fixedTag.hasKey(KEY_FIXED_INPUT_COUNT, NBT.TAG_LONG) || count <= 0 || count > Integer.MAX_VALUE) {
                    fixed = null;
                } else {
                    fixed.stackSize = (int) count;
                }
            }
            if (fixed != null && fixed.stackSize <= 0) {
                fixed = null;
            }
            result.add(fixed == null ? null : fixed.copy());
        }
        ensureFixedSize(result);
        return result;
    }

    public static void setFixedInputs(ItemStack stack, List<ItemStack> inputs) {
        if (inputs != null && inputs.size() > MAX_FIXED_INPUTS) {
            throw new IllegalArgumentException("Composite patterns support at most four fixed inputs");
        }
        if (!prepareCurrentConfiguration(stack)) {
            return;
        }
        List<String> units = getFixedInputUnits(stack);
        NBTTagList list = new NBTTagList();
        if (inputs != null) {
            for (int index = 0; index < inputs.size(); index++) {
                ItemStack fixed = inputs.get(index);
                if (fixed == null || fixed.getItem() == null || fixed.stackSize <= 0) {
                    list.appendTag(new NBTTagCompound());
                    continue;
                }
                ItemStack copy = fixed.copy();
                copy.stackSize = Math.max(1, copy.stackSize);
                NBTTagCompound tag = new NBTTagCompound();
                copy.writeToNBT(tag);
                // ItemStack's legacy Count field is a byte; keep the full configured amount separately.
                tag.setLong(KEY_FIXED_INPUT_COUNT, copy.stackSize);
                if (FixedFluidSupport.isFluid(copy)) {
                    tag.setBoolean(KEY_FLUID_INPUT, true);
                    tag.setString(KEY_FLUID_UNIT, units.get(index));
                }
                list.appendTag(tag);
            }
        }
        getOrCreateTag(stack).setTag(KEY_FIXED_INPUTS, list);
    }

    public static List<String> getFixedInputUnits(ItemStack stack) {
        List<String> units = new ArrayList<>();
        NBTTagList list = !isCurrentConfiguration(stack) ? new NBTTagList()
            : stack.getTagCompound().getTagList(KEY_FIXED_INPUTS, NBT.TAG_COMPOUND);
        for (int i = 0; i < MAX_FIXED_INPUTS; i++) {
            units.add(FixedFluidSupport.normalizeUnit(list.getCompoundTagAt(i).getString(KEY_FLUID_UNIT)));
        }
        return units;
    }

    public static void setFixedInputUnits(ItemStack stack, List<String> units) {
        if (!prepareCurrentConfiguration(stack) || units == null) return;
        NBTTagList list = getOrCreateTag(stack).getTagList(KEY_FIXED_INPUTS, NBT.TAG_COMPOUND);
        for (int i = 0; i < list.tagCount() && i < MAX_FIXED_INPUTS; i++) {
            NBTTagCompound entry = list.getCompoundTagAt(i);
            if (entry.getBoolean(KEY_FLUID_INPUT)) {
                entry.setString(KEY_FLUID_UNIT, FixedFluidSupport.normalizeUnit(i < units.size() ? units.get(i) : null));
            }
        }
    }

    public static boolean isInvalidFixedFluidSlot(ItemStack stack, int index) {
        if (!isCurrentConfiguration(stack) || index < 0 || index >= MAX_FIXED_INPUTS) return false;
        NBTTagCompound entry = stack.getTagCompound().getTagList(KEY_FIXED_INPUTS, NBT.TAG_COMPOUND).getCompoundTagAt(index);
        ItemStack item = ItemStack.loadItemStackFromNBT(entry);
        if (!entry.getBoolean(KEY_FLUID_INPUT) && !FixedFluidSupport.isFluid(item)) return false;
        if (!FixedFluidSupport.isFluid(item)) return true;
        if (entry.hasKey(KEY_FIXED_INPUT_COUNT)) {
            long amount = entry.getLong(KEY_FIXED_INPUT_COUNT);
            if (!entry.hasKey(KEY_FIXED_INPUT_COUNT, NBT.TAG_LONG) || amount <= 0 || amount > Integer.MAX_VALUE) return true;
            item.stackSize = (int) amount;
        }
        return FixedFluidSupport.getFluid(item) == null || item.stackSize <= 0;
    }

    public static boolean hasInvalidFixedFluidInputs(ItemStack stack) {
        if (!isCurrentConfiguration(stack)) return true;
        for (int i = 0; i < MAX_FIXED_INPUTS; i++) {
            if (isInvalidFixedFluidSlot(stack, i)) return true;
        }
        return false;
    }

    public static int getExpandedPatternCount(ItemStack stack) {
        if (!isCurrentConfiguration(stack)) return 0;
        NBTTagCompound tag = stack == null ? null : stack.getTagCompound();
        return tag == null || !tag.hasKey(KEY_EXPANDED_PATTERN_COUNT) ? 0 : Math.max(0, tag.getInteger(KEY_EXPANDED_PATTERN_COUNT));
    }

    public static void setExpandedPatternCount(ItemStack stack, int count) {
        if (!prepareCurrentConfiguration(stack)) {
            return;
        }
        getOrCreateTag(stack).setInteger(KEY_EXPANDED_PATTERN_COUNT, Math.max(0, count));
    }

    public static void applyBitModification(ItemStack stack, int bitMultiplier) {
        if (!prepareCurrentConfiguration(stack) || bitMultiplier == 0) {
            return;
        }
        int bits = (int) Math.min(30L, Math.abs((long) bitMultiplier));
        int factor = 1 << bits;
        boolean moltenMode = hasMoltenInput(stack);
        boolean moltenOutput = hasMoltenOutput(stack);
        if (moltenMode && moltenOutput) return;
        if (moltenMode || moltenOutput) {
            // Reject a partial/clamped scale: all recipe quantities must retain their ratio.
            CompositeMoltenInput fluid = moltenMode ? getMoltenInput(stack) : getMoltenOutput(stack);
            if (!fluid.isValid() || bits > getMaxBitModification(stack, bitMultiplier < 0)) return;
            fluid = fluid.withAmount(bitMultiplier < 0 ? fluid.getAmount() / factor : fluid.getAmount() * factor);
            if (moltenMode) setMoltenInput(stack, fluid);
            else setMoltenOutput(stack, fluid);
        }

        WildcardPatternEntry input = getWildcardInput(stack);
        WildcardPatternEntry output = getWildcardOutput(stack);
        applyFactor(input, factor, bitMultiplier < 0);
        applyFactor(output, factor, bitMultiplier < 0);
        if (!moltenMode) setWildcardInput(stack, input);
        if (!moltenOutput) setWildcardOutput(stack, output);

        List<ItemStack> fixedInputs = getFixedInputs(stack);
        for (ItemStack fixed : fixedInputs) {
            applyFactor(fixed, factor, bitMultiplier < 0);
        }
        setFixedInputs(stack, fixedInputs);
    }

    public static int getMaxBitMultiplier(ItemStack stack) {
        return getMaxBitModification(stack, false);
    }

    public static int getMaxBitDivider(ItemStack stack) {
        return getMaxBitModification(stack, true);
    }

    public static NBTTagCompound exportConfig(ItemStack stack) {
        ensureInitialized(stack);
        NBTTagCompound exported = new NBTTagCompound();
        if (!isCurrentConfiguration(stack)) return exported;
        NBTTagCompound source = getOrCreateTag(stack);
        copyIfPresent(source, exported, KEY_CONFIG_VERSION);
        exported.setTag(KEY_WILDCARD_INPUT, source.getCompoundTag(KEY_WILDCARD_INPUT).copy());
        exported.setTag(KEY_WILDCARD_OUTPUT, source.getCompoundTag(KEY_WILDCARD_OUTPUT).copy());
        exported.setTag(KEY_FIXED_INPUTS, source.getTagList(KEY_FIXED_INPUTS, NBT.TAG_COMPOUND).copy());
        copyIfPresent(source, exported, KEY_MOLTEN_INPUT);
        copyIfPresent(source, exported, KEY_MOLTEN_OUTPUT);
        copyIfPresent(source, exported, CompositeRecipeExclusions.KEY);
        copyIfPresent(source, exported, "WildcardGlobalExcludeMaterials");
        copyIfPresent(source, exported, "WildcardRuleIncludeMaterials");
        copyIfPresent(source, exported, "WildcardRuleExcludeMaterials");
        copyIfPresent(source, exported, "WildcardOreDictPreferences");
        copyIfPresent(source, exported, KEY_EXPANDED_PATTERN_COUNT);
        copyIfPresent(source, exported, KEY_SELECTED_MATERIAL);
        return exported;
    }

    public static void applyConfig(ItemStack stack, NBTTagCompound config) {
        if (stack == null || !isCurrentConfiguration(config) || !CompositeRecipeExclusions.validateSize(config)) {
            return;
        }
        config = (NBTTagCompound) config.copy();
        // A complete, validated new payload replaces the old configuration only on explicit apply.
        resetConfiguration(stack);
        NBTTagCompound tag = getOrCreateTag(stack);
        copyIfPresent(config, tag, KEY_WILDCARD_INPUT);
        tag.removeTag(KEY_MOLTEN_INPUT);
        copyIfPresent(config, tag, KEY_MOLTEN_INPUT);
        copyIfPresent(config, tag, KEY_MOLTEN_OUTPUT);
        copyIfPresent(config, tag, CompositeRecipeExclusions.KEY);
        copyIfPresent(config, tag, KEY_WILDCARD_OUTPUT);
        copyIfPresent(config, tag, KEY_FIXED_INPUTS);
        copyIfPresent(config, tag, "WildcardGlobalExcludeMaterials");
        copyIfPresent(config, tag, "WildcardRuleIncludeMaterials");
        copyIfPresent(config, tag, "WildcardRuleExcludeMaterials");
        copyIfPresent(config, tag, "WildcardOreDictPreferences");
        copyIfPresent(config, tag, KEY_EXPANDED_PATTERN_COUNT);
        copyIfPresent(config, tag, KEY_SELECTED_MATERIAL);
        ensureInitialized(stack);
    }

    private static void cleanupLegacyPatternSlots(NBTTagCompound tag) {
        if (tag.hasKey(KEY_GENERATED_PATTERN_ID)) {
            return;
        }
        tag.removeTag("in");
        tag.removeTag("out");
    }

    private static NBTTagCompound toEntryTag(WildcardPatternEntry entry) {
        return entry == null ? WildcardPatternEntry.fromStack(null).toNbt() : entry.toNbt();
    }

    private static void ensureFixedSize(List<ItemStack> inputs) {
        while (inputs.size() < MAX_FIXED_INPUTS) {
            inputs.add(null);
        }
    }

    private static void applyFactor(WildcardPatternEntry entry, int factor, boolean dividing) {
        if (entry == null || entry.isEmpty()) {
            return;
        }
        if (dividing) {
            entry.divideAmount(factor);
        } else {
            entry.multiplyAmount(factor);
        }
    }

    private static void applyFactor(ItemStack stack, int factor, boolean dividing) {
        if (stack == null || stack.getItem() == null || factor <= 1) {
            return;
        }
        if (dividing) {
            stack.stackSize = Math.max(1, stack.stackSize / factor);
        } else if (stack.stackSize > Integer.MAX_VALUE / factor) {
            stack.stackSize = Integer.MAX_VALUE;
        } else {
            stack.stackSize = Math.max(1, stack.stackSize * factor);
        }
    }

    private static int getMaxBitModification(ItemStack stack, boolean dividing) {
        if (!prepareCurrentConfiguration(stack)) return 0;
        int result = 30;
        boolean found = false;
        if (hasMoltenInput(stack) && hasMoltenOutput(stack)) return 0;
        if (hasMoltenInput(stack)) {
            CompositeMoltenInput molten = getMoltenInput(stack);
            if (!molten.isValid()) return 0;
            result = Math.min(result, getMaxBits(molten.getAmount(), dividing, Integer.MAX_VALUE));
            found = true;
        }
        if (hasMoltenOutput(stack)) {
            CompositeMoltenInput molten = getMoltenOutput(stack);
            if (!molten.isValid()) return 0;
            result = Math.min(result, getMaxBits(molten.getAmount(), dividing, Integer.MAX_VALUE));
            found = true;
        }
        WildcardPatternEntry input = getWildcardInput(stack);
        if (input != null && !input.isEmpty()) {
            result = Math.min(result, getMaxBits(input.getAmountLong(), dividing));
            found = true;
        }
        WildcardPatternEntry output = getWildcardOutput(stack);
        if (output != null && !output.isEmpty()) {
            result = Math.min(result, getMaxBits(output.getAmountLong(), dividing));
            found = true;
        }
        for (ItemStack fixed : getFixedInputs(stack)) {
            if (fixed != null && fixed.getItem() != null && fixed.stackSize > 0) {
                result = Math.min(result, getMaxBits(fixed.stackSize, dividing));
                found = true;
            }
        }
        return found ? result : 0;
    }

    private static int getMaxBits(long amount, boolean dividing) {
        return getMaxBits(amount, dividing, WildcardPatternEntry.MAX_AMOUNT);
    }

    private static int getMaxBits(long amount, boolean dividing, long maximum) {
        long value = Math.max(1L, amount);
        int bits = 0;
        if (dividing) {
            while ((value & 1) == 0) {
                value >>= 1;
                bits++;
            }
        } else {
            while (value > 0 && value <= maximum / 2L) {
                value <<= 1;
                bits++;
            }
        }
        return bits;
    }

    private static void copyIfPresent(NBTTagCompound source, NBTTagCompound target, String key) {
        if (source.hasKey(key)) {
            target.setTag(key, source.getTag(key).copy());
        }
    }

    private static NBTTagCompound getOrCreateTag(ItemStack stack) {
        if (stack.getTagCompound() == null) {
            stack.setTagCompound(new NBTTagCompound());
        }
        return stack.getTagCompound();
    }
}
