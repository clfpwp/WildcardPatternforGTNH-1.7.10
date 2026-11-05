package com.clfpwp.wildcardpattern.crafting;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator.GeneratedPattern;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.Constants.NBT;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

/** Exact processing inputs/outputs, independent of material aliases and the legacy generated ID. */
public final class CompositeRecipeExclusions {
    public static final String KEY = "CompositeRecipeExclusions";
    public static final int MAX_ENTRIES = 1024;
    public static final int MAX_COMPRESSED_BYTES = 24 * 1024;
    private static final int VERSION = 1;

    private CompositeRecipeExclusions() {}

    public static NBTTagCompound keyFor(GeneratedPattern pattern) {
        return pattern == null ? null : keyFor(pattern.inputStacks, pattern.outputStack);
    }

    /** The generator stores the wildcard first; the actual processing list sends fixed inputs first. */
    public static NBTTagCompound keyFor(List<ItemStack> inputs, ItemStack output) {
        if (inputs == null || inputs.isEmpty()) return null;
        List<ItemStack> ordered = new ArrayList<>(inputs);
        Collections.rotate(ordered, -1);
        return keyForOrdered(ordered, output);
    }

    private static NBTTagCompound keyForOrdered(List<ItemStack> inputs, ItemStack output) {
        if (inputs == null || inputs.isEmpty() || inputs.size() > CompositeWildcardPatternState.MAX_FIXED_INPUTS + 1) return null;
        NBTTagCompound result = new NBTTagCompound();
        NBTTagList encodedInputs = new NBTTagList();
        for (ItemStack input : inputs) {
            NBTTagCompound ingredient = ingredient(input);
            if (ingredient == null) return null;
            encodedInputs.appendTag(ingredient);
        }
        NBTTagCompound encodedOutput = ingredient(output);
        if (encodedOutput == null) return null;
        result.setTag("Inputs", encodedInputs);
        result.setTag("Output", encodedOutput);
        return result;
    }

    public static NBTTagCompound keyForEncoded(ItemStack pattern) {
        NBTTagCompound tag = pattern == null ? null : pattern.getTagCompound();
        if (tag == null || !tag.hasKey("in", NBT.TAG_LIST) || !tag.hasKey("out", NBT.TAG_LIST)) return null;
        NBTTagList inputs = (NBTTagList) tag.getTag("in");
        NBTTagList outputs = (NBTTagList) tag.getTag("out");
        if (inputs.tagCount() < 1 || inputs.tagCount() > CompositeWildcardPatternState.MAX_FIXED_INPUTS + 1
            || inputs.func_150303_d() != NBT.TAG_COMPOUND || outputs.tagCount() != 1
            || outputs.func_150303_d() != NBT.TAG_COMPOUND) return null;
        List<ItemStack> actualInputs = new ArrayList<>();
        for (int i = 0; i < inputs.tagCount(); i++) {
            ItemStack input = decode(inputs.getCompoundTagAt(i));
            if (input == null) return null;
            actualInputs.add(input);
        }
        return keyForOrdered(actualInputs, decode(outputs.getCompoundTagAt(0)));
    }

    /**
     * Reconstructs only a display model for a stored exclusion, without expanding rules or
     * consulting any recipe/ore table. A missing registry entry returns null; callers must
     * retain the original key so that an unavailable result can still be restored.
     */
    public static GeneratedPattern patternForKey(NBTTagCompound key) {
        if (!isValidKey(key)) return null;
        try {
            NBTTagList inputs = key.getTagList("Inputs", NBT.TAG_COMPOUND);
            List<ItemStack> decoded = new ArrayList<>();
            for (int i = 0; i < inputs.tagCount(); i++) {
                ItemStack ingredient = ingredientForKey(inputs.getCompoundTagAt(i));
                if (ingredient == null) return null;
                decoded.add(ingredient);
            }
            ItemStack output = ingredientForKey(key.getCompoundTag("Output"));
            if (output == null) return null;
            // Exclusion keys use the sent processing order; GeneratedPattern uses wildcard first.
            Collections.rotate(decoded, 1);
            return new GeneratedPattern("", decoded, output);
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    private static ItemStack ingredientForKey(NBTTagCompound ingredient) {
        String name = ingredient.getString("Name");
        int amount = (int) ingredient.getLong("Amount");
        NBTTagCompound ownTag = ingredient.hasKey("Tag", NBT.TAG_COMPOUND)
            ? (NBTTagCompound) ingredient.getCompoundTag("Tag").copy() : null;
        if ("fluid".equals(ingredient.getString("Kind"))) {
            Fluid fluid = FluidRegistry.getFluid(name);
            if (fluid == null) return null;
            FluidStack stack = new FluidStack(fluid, amount);
            stack.tag = ownTag;
            return FixedFluidSupport.newDrop(stack);
        }
        Object registered = Item.itemRegistry.getObject(name);
        if (!(registered instanceof Item) || !name.equals(Item.itemRegistry.getNameForObject(registered))) return null;
        ItemStack stack = new ItemStack((Item) registered, amount, ingredient.getInteger("Damage"));
        stack.setTagCompound(ownTag);
        return stack;
    }

    private static ItemStack decode(NBTTagCompound encoded) {
        long amount;
        if (encoded.hasKey("Cnt")) {
            if (!encoded.hasKey("Cnt", NBT.TAG_LONG)) return null;
            amount = encoded.getLong("Cnt");
        } else if (encoded.hasKey("Count", NBT.TAG_INT)) amount = encoded.getInteger("Count");
        else if (encoded.hasKey("Count", NBT.TAG_BYTE)) amount = encoded.getByte("Count");
        else return null;
        if (amount <= 0 || amount > Integer.MAX_VALUE) return null;
        ItemStack result = ItemStack.loadItemStackFromNBT(encoded);
        if (result != null) result.stackSize = (int) amount;
        return result;
    }

    private static NBTTagCompound ingredient(ItemStack stack) {
        if (stack == null || stack.getItem() == null || stack.stackSize <= 0) return null;
        NBTTagCompound result = new NBTTagCompound();
        NBTTagCompound ownTag;
        if (FixedFluidSupport.isFluid(stack)) {
            FluidStack fluid = FixedFluidSupport.getFluid(stack);
            if (fluid == null || fluid.amount <= 0 || fluid.getFluid() == null) return null;
            result.setString("Kind", "fluid");
            result.setString("Name", fluid.getFluid().getName());
            result.setLong("Amount", fluid.amount);
            ownTag = fluid.tag;
        } else {
            String name = (String) Item.itemRegistry.getNameForObject(stack.getItem());
            if (name == null || name.isEmpty()) return null;
            result.setString("Kind", "item");
            result.setString("Name", name);
            result.setInteger("Damage", stack.getItemDamage());
            result.setLong("Amount", stack.stackSize);
            ownTag = stack.getTagCompound();
        }
        if (ownTag != null) result.setTag("Tag", ownTag.copy());
        return result;
    }

    /** Structural checks only: gzip work belongs to explicit write/network boundaries. */
    public static boolean validConfiguration(NBTTagCompound configuration) {
        if (configuration == null || !configuration.hasKey(KEY)) return true;
        if (!configuration.hasKey(KEY, NBT.TAG_COMPOUND)) return false;
        NBTTagCompound field = configuration.getCompoundTag(KEY);
        if (!onlyKeys(field, "Version", "Entries") || !field.hasKey("Version", NBT.TAG_INT)
            || field.getInteger("Version") != VERSION || !field.hasKey("Entries", NBT.TAG_LIST)) return false;
        NBTTagList entries = (NBTTagList) field.getTag("Entries");
        if (entries.tagCount() > MAX_ENTRIES || entries.tagCount() > 0 && entries.func_150303_d() != NBT.TAG_COMPOUND) return false;
        for (int i = 0; i < entries.tagCount(); i++) if (!isValidKey(entries.getCompoundTagAt(i))) return false;
        return true;
    }

    public static boolean isValidKey(NBTTagCompound key) {
        if (key == null || !onlyKeys(key, "Inputs", "Output") || !key.hasKey("Inputs", NBT.TAG_LIST)
            || !key.hasKey("Output", NBT.TAG_COMPOUND)) return false;
        NBTTagList inputs = (NBTTagList) key.getTag("Inputs");
        if (inputs.tagCount() < 1 || inputs.tagCount() > CompositeWildcardPatternState.MAX_FIXED_INPUTS + 1
            || inputs.func_150303_d() != NBT.TAG_COMPOUND) return false;
        for (int i = 0; i < inputs.tagCount(); i++) if (!validIngredient(inputs.getCompoundTagAt(i))) return false;
        return validIngredient(key.getCompoundTag("Output"));
    }

    private static boolean validIngredient(NBTTagCompound ingredient) {
        if (!ingredient.hasKey("Kind", NBT.TAG_STRING) || !ingredient.hasKey("Name", NBT.TAG_STRING)
            || ingredient.getString("Name").isEmpty() || ingredient.getString("Name").length() > 256
            || !ingredient.hasKey("Amount", NBT.TAG_LONG) || ingredient.getLong("Amount") <= 0
            || ingredient.getLong("Amount") > Integer.MAX_VALUE
            || ingredient.hasKey("Tag") && !ingredient.hasKey("Tag", NBT.TAG_COMPOUND)) return false;
        if ("item".equals(ingredient.getString("Kind"))) {
            return ingredient.hasKey("Damage", NBT.TAG_INT) && onlyKeys(ingredient, "Kind", "Name", "Damage", "Amount", "Tag");
        }
        return "fluid".equals(ingredient.getString("Kind")) && onlyKeys(ingredient, "Kind", "Name", "Amount", "Tag");
    }

    private static boolean onlyKeys(NBTTagCompound compound, String... allowed) {
        for (Object key : compound.func_150296_c()) {
            boolean found = false;
            for (String name : allowed) if (name.equals(key)) { found = true; break; }
            if (!found) return false;
        }
        return true;
    }

    public static List<NBTTagCompound> read(ItemStack template) {
        NBTTagCompound configuration = template == null ? null : template.getTagCompound();
        if (!validConfiguration(configuration)) throw new IllegalArgumentException("invalid_exclusion");
        List<NBTTagCompound> result = new ArrayList<>();
        if (configuration == null || !configuration.hasKey(KEY)) return result;
        NBTTagList entries = configuration.getCompoundTag(KEY).getTagList("Entries", NBT.TAG_COMPOUND);
        for (int i = 0; i < entries.tagCount(); i++) result.add((NBTTagCompound) entries.getCompoundTagAt(i).copy());
        return result;
    }

    /** Explicit, atomic draft edit. Emptying the list never downgrades an already upgraded template. */
    public static void set(ItemStack template, List<NBTTagCompound> entries) {
        if (template == null) throw new IllegalArgumentException("invalid_exclusion");
        if (entries != null && entries.size() > MAX_ENTRIES) throw new IllegalArgumentException("too_many_exclusions");
        Set<NBTTagCompound> unique = new LinkedHashSet<>();
        if (entries != null) for (NBTTagCompound entry : entries) {
            if (!isValidKey(entry)) throw new IllegalArgumentException("invalid_exclusion");
            unique.add((NBTTagCompound) entry.copy());
        }
        NBTTagCompound field = new NBTTagCompound();
        field.setInteger("Version", VERSION);
        NBTTagList list = new NBTTagList();
        for (NBTTagCompound entry : unique) list.appendTag(entry);
        field.setTag("Entries", list);
        NBTTagCompound wrapper = new NBTTagCompound();
        if (!unique.isEmpty()) wrapper.setTag(KEY, field);
        if (!validateSize(wrapper)) throw new IllegalArgumentException("exclusions_too_large");
        if (!CompositeWildcardPatternState.upgradeConfiguration(template)) throw new IllegalArgumentException("invalid_exclusion");
        if (unique.isEmpty()) template.getTagCompound().removeTag(KEY);
        else template.getTagCompound().setTag(KEY, field);
    }

    public static boolean validateSize(NBTTagCompound configuration) {
        if (!validConfiguration(configuration)) return false;
        if (configuration == null || !configuration.hasKey(KEY)) return true;
        NBTTagCompound wrapper = new NBTTagCompound();
        wrapper.setTag(KEY, configuration.getTag(KEY));
        try { return CompressedStreamTools.compress(wrapper).length <= MAX_COMPRESSED_BYTES; }
        catch (IOException | RuntimeException e) { return false; }
    }

    public static Index compile(ItemStack template) {
        if (template == null || !validConfiguration(template.getTagCompound())) return new Index(false, Collections.emptyList());
        return new Index(true, read(template));
    }

    public static boolean isExcluded(ItemStack template, GeneratedPattern pattern) {
        return !compile(template).allowsKey(keyFor(pattern));
    }

    public static boolean isExcluded(ItemStack template, ItemStack encodedPattern) {
        return !compile(template).allows(encodedPattern);
    }

    public static boolean isAllowed(ItemStack template, ItemStack encodedPattern) {
        return compile(template).allows(encodedPattern);
    }

    public static List<GeneratedPattern> filter(ItemStack template, List<GeneratedPattern> patterns) {
        if (patterns == null || patterns.isEmpty()) return Collections.emptyList();
        Index exclusions = compile(template);
        if (exclusions.valid && !exclusions.hasExclusions()) return patterns;
        List<GeneratedPattern> result = new ArrayList<>();
        for (GeneratedPattern pattern : patterns) if (exclusions.allowsKey(keyFor(pattern))) result.add(pattern);
        return result;
    }

    public static boolean exactMatches(ItemStack left, ItemStack right) {
        NBTTagCompound key = keyForEncoded(left);
        return key != null && key.equals(keyForEncoded(right));
    }

    public static boolean containsExact(Collection<? extends ICraftingPatternDetails> details,
        ItemStack requested) {
        NBTTagCompound key = keyForEncoded(requested);
        if (key == null || details == null) return false;
        for (ICraftingPatternDetails detail : details) {
            if (detail != null && key.equals(keyForEncoded(detail.getPattern()))) return true;
        }
        return false;
    }

    /** Compiled once per configuration/cache rebuild; compound equality resolves hash collisions. */
    public static final class Index {
        private final boolean valid;
        private final Set<NBTTagCompound> keys;

        private Index(boolean valid, Collection<NBTTagCompound> keys) {
            this.valid = valid;
            this.keys = new HashSet<>(keys);
        }

        public boolean hasExclusions() { return !this.keys.isEmpty(); }
        public boolean allows(ItemStack encoded) { return allowsKey(keyForEncoded(encoded)); }
        public boolean allowsKey(NBTTagCompound key) { return this.valid && key != null && !this.keys.contains(key); }
    }
}
