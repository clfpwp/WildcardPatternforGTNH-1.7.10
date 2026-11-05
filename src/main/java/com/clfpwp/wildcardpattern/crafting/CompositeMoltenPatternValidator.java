package com.clfpwp.wildcardpattern.crafting;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator.GeneratedPattern;

import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

/** On-demand solidifier/extractor checks; never change the generated patterns. */
public final class CompositeMoltenPatternValidator {

    private static final String REASON = "gui.composite_wildcardpattern.molten_reason.";

    private CompositeMoltenPatternValidator() {}

    public static Report validate(List<GeneratedPattern> patterns) {
        return validate(patterns, () -> capture(patterns));
    }

    /** One request reads one snapshot; the supplier seam also tests that UI checks remain on demand. */
    public static Report validate(List<GeneratedPattern> patterns, Supplier<Snapshot> recipes) {
        if (patterns == null || patterns.isEmpty()) return new Report(Collections.emptyList());
        try {
            return validate(patterns, recipes.get());
        } catch (RuntimeException | LinkageError e) {
            return validate(patterns, new Snapshot(Collections.emptyList(), Collections.singletonList(REASON + "recipes_unavailable")));
        }
    }

    public static Report validate(List<GeneratedPattern> patterns, Snapshot recipes) {
        List<ValidationRow> rows = new ArrayList<>();
        for (GeneratedPattern pattern : patterns) rows.add(check(pattern, recipes));
        rows.sort(Comparator.comparingInt(value -> statusOrder(value.status)));
        return new Report(rows);
    }

    private static int statusOrder(Status status) {
        return status == Status.UNMATCHED ? 0 : status == Status.UNSUPPORTED ? 1 : 2;
    }

    private static Snapshot capture(List<GeneratedPattern> patterns) {
        List<RecipeData> recipes = new ArrayList<>();
        List<String> diagnostics = new ArrayList<>();
        boolean solidifying = false;
        boolean extracting = false;
        for (GeneratedPattern pattern : patterns) {
            if (pattern == null) continue;
            if (FixedFluidSupport.isFluid(pattern.outputStack)) extracting = true;
            else solidifying = true;
        }
        try {
            if (solidifying) {
                for (GTRecipe recipe : new ArrayList<>(RecipeMaps.fluidSolidifierRecipes.getAllRecipes())) {
                    try { recipes.add(RecipeData.fromRecipe(recipe)); }
                    catch (RuntimeException | LinkageError e) { diagnostics.add(REASON + "recipes_unavailable"); }
                }
            }
            if (extracting) {
                for (GTRecipe recipe : new ArrayList<>(RecipeMaps.fluidExtractionRecipes.getAllRecipes())) {
                    try { recipes.add(RecipeData.fromExtractionRecipe(recipe)); }
                    catch (RuntimeException | LinkageError e) { diagnostics.add(REASON + "recipes_unavailable"); }
                }
            }
        } catch (RuntimeException | LinkageError e) {
            diagnostics.add(REASON + "recipes_unavailable");
        }
        return new Snapshot(recipes, diagnostics);
    }

    private static ValidationRow check(GeneratedPattern pattern, Snapshot snapshot) {
        if (pattern == null || pattern.outputStack == null || pattern.outputStack.getItem() == null
            || pattern.outputStack.stackSize <= 0 || pattern.inputStacks.isEmpty()) {
            return row(pattern, Status.UNSUPPORTED, "invalid_input");
        }
        if (FixedFluidSupport.isFluid(pattern.outputStack)) return checkExtraction(pattern, snapshot);
        FluidStack inputFluid = null;
        long fluidAmount = 0;
        List<ItemStack> itemInputs = new ArrayList<>();
        for (ItemStack input : pattern.inputStacks) {
            if (input == null || input.getItem() == null || input.stackSize <= 0) return row(pattern, Status.UNSUPPORTED, "invalid_input");
            if (FixedFluidSupport.isFluid(input)) {
                FluidStack fluid = FixedFluidSupport.getFluid(input);
                if (fluid == null || fluid.amount <= 0) return row(pattern, Status.UNSUPPORTED, "invalid_input");
                if (fluid.tag != null) return row(pattern, Status.UNSUPPORTED, "tagged_fluid");
                if (inputFluid != null && !inputFluid.isFluidEqual(fluid)) return row(pattern, Status.UNSUPPORTED, "multiple_fluids");
                inputFluid = fluid;
                fluidAmount += fluid.amount;
            } else itemInputs.add(input);
        }
        if (inputFluid == null) return row(pattern, Status.UNSUPPORTED, "invalid_input");
        if (fluidAmount > Integer.MAX_VALUE || !FixedFluidSupport.areValidInputs(pattern.inputStacks)) {
            return row(pattern, Status.UNSUPPORTED, "invalid_fixed");
        }

        Set<String> unknown = new LinkedHashSet<>(snapshot.diagnostics);
        Set<String> mismatches = new LinkedHashSet<>();
        List<RecipeData> candidates = snapshot.byFluid.get(inputFluid.getFluid());
        if (candidates != null) {
            for (RecipeData recipe : candidates) {
                if (!recipe.enabled || !containsItem(recipe.outputs, pattern.outputStack)) continue;
                if (recipe.unsupportedReason != null) {
                    unknown.add(REASON + recipe.unsupportedReason);
                    continue;
                }
                FluidStack requiredFluid = recipe.fluidInputs.get(0);
                ItemStack output = recipe.outputs.get(0);
                if (fluidAmount % requiredFluid.amount != 0
                    || (fluidAmount / requiredFluid.amount) * output.stackSize != pattern.outputStack.stackSize) {
                    mismatches.add(REASON + "ratio");
                    continue;
                }
                if (!matchesFixedInputs(itemInputs, recipe.consumedInputs, (int) (fluidAmount / requiredFluid.amount))) {
                    if (possiblyEquivalentInputs(itemInputs, recipe.consumedInputs, (int) (fluidAmount / requiredFluid.amount))) {
                        unknown.add(REASON + "input_compatibility");
                    } else mismatches.add(REASON + "fixed_inputs");
                    continue;
                }
                return new ValidationRow(pattern, Status.MATCHED, recipe.machineTools, Collections.emptyList());
            }
        }
        if (!unknown.isEmpty()) return new ValidationRow(pattern, Status.UNSUPPORTED, Collections.emptyList(), new ArrayList<>(unknown));
        if (mismatches.isEmpty()) mismatches.add(REASON + "no_recipe");
        return new ValidationRow(pattern, Status.UNMATCHED, Collections.emptyList(), new ArrayList<>(mismatches));
    }

    private static ValidationRow checkExtraction(GeneratedPattern pattern, Snapshot snapshot) {
        FluidStack output = FixedFluidSupport.getFluid(pattern.outputStack);
        if (output == null || output.amount <= 0) return row(pattern, Status.UNSUPPORTED, "invalid_output");
        if (output.tag != null) return row(pattern, Status.UNSUPPORTED, "tagged_fluid");
        if (!FixedFluidSupport.areValidInputs(pattern.inputStacks)) return row(pattern, Status.UNSUPPORTED, "invalid_fixed");
        List<ItemStack> items = new ArrayList<>();
        List<FluidStack> fluids = new ArrayList<>();
        for (ItemStack input : pattern.inputStacks) {
            if (input == null || input.getItem() == null || input.stackSize <= 0) return row(pattern, Status.UNSUPPORTED, "invalid_input");
            if (FixedFluidSupport.isFluid(input)) {
                FluidStack fluid = FixedFluidSupport.getFluid(input);
                if (fluid == null || fluid.tag != null) return row(pattern, Status.UNSUPPORTED, "tagged_fluid");
                fluids.add(fluid);
            } else items.add(input);
        }
        if (items.isEmpty()) return row(pattern, Status.UNSUPPORTED, "unsupported_recipe");
        Set<String> unknown = new LinkedHashSet<>(snapshot.diagnostics);
        Set<String> mismatches = new LinkedHashSet<>();
        List<RecipeData> candidates = snapshot.byOutputFluid.get(output.getFluid());
        if (candidates != null) {
            for (RecipeData recipe : candidates) {
                if (!recipe.enabled) continue;
                if (recipe.unsupportedReason != null) {
                    unknown.add(REASON + recipe.unsupportedReason);
                    continue;
                }
                FluidStack required = recipe.fluidOutputs.get(0);
                if (!required.isFluidEqual(output)) continue;
                if (output.amount % required.amount != 0) {
                    mismatches.add(REASON + "ratio");
                    continue;
                }
                int batches = output.amount / required.amount;
                if (!matchesFixedInputs(items, recipe.consumedInputs, batches)
                    || !matchesFluidInputs(fluids, recipe.fluidInputs, batches)) {
                    if (matchesFluidInputs(fluids, recipe.fluidInputs, batches)
                        && possiblyEquivalentInputs(items, recipe.consumedInputs, batches)) {
                        unknown.add(REASON + "input_compatibility");
                    } else mismatches.add(REASON + "fixed_inputs");
                    continue;
                }
                return new ValidationRow(pattern, Status.MATCHED, recipe.machineTools, Collections.emptyList());
            }
        }
        if (!unknown.isEmpty()) return new ValidationRow(pattern, Status.UNSUPPORTED, Collections.emptyList(), new ArrayList<>(unknown));
        if (mismatches.isEmpty()) mismatches.add(REASON + "no_recipe");
        return new ValidationRow(pattern, Status.UNMATCHED, Collections.emptyList(), new ArrayList<>(mismatches));
    }

    private static boolean matchesFluidInputs(List<FluidStack> provided, List<FluidStack> required, int batches) {
        if (batches <= 0) return false;
        long[] remaining = new long[provided.size()];
        for (int i = 0; i < provided.size(); i++) remaining[i] = provided.get(i).amount;
        for (FluidStack ingredient : required) {
            long needed = (long) ingredient.amount * batches;
            for (int i = 0; i < provided.size() && needed > 0; i++) {
                if (!ingredient.isFluidEqual(provided.get(i))) continue;
                long used = Math.min(remaining[i], needed);
                remaining[i] -= used;
                needed -= used;
            }
            if (needed != 0) return false;
        }
        for (long count : remaining) if (count != 0) return false;
        return true;
    }

    private static ValidationRow row(GeneratedPattern pattern, Status status, String reason) {
        return new ValidationRow(pattern, status, Collections.emptyList(), Collections.singletonList(REASON + reason));
    }

    private static boolean containsItem(List<ItemStack> items, ItemStack output) {
        for (ItemStack item : items) {
            if (item.getItem() == output.getItem() && item.getItemDamage() == output.getItemDamage()
                && ItemStack.areItemStackTagsEqual(item, output)) return true;
        }
        return false;
    }

    private static boolean matchesFixedInputs(List<ItemStack> provided, List<ItemStack> required, int batches) {
        return matchItemInputs(provided, required, batches, false);
    }

    // GT can unify ore variants or ignore NBT. Without the full recipe matcher, report uncertainty.
    private static boolean possiblyEquivalentInputs(List<ItemStack> provided, List<ItemStack> required, int batches) {
        return matchItemInputs(provided, required, batches, true);
    }

    private static boolean matchItemInputs(List<ItemStack> provided, List<ItemStack> required, int batches, boolean loose) {
        if (batches <= 0) return false;
        long[] remaining = new long[provided.size()];
        for (int i = 0; i < provided.size(); i++) remaining[i] = provided.get(i).stackSize;
        List<ItemStack> ordered = new ArrayList<>(required);
        ordered.sort(Comparator.comparingInt(item -> item.getItemDamage() == OreDictionary.WILDCARD_VALUE ? 1 : 0));
        for (ItemStack ingredient : ordered) {
            long needed = (long) ingredient.stackSize * batches;
            for (int i = 0; i < provided.size() && needed > 0; i++) {
                ItemStack actual = provided.get(i);
                boolean sameItem = ingredient.getItem() == actual.getItem()
                    && (ingredient.getItemDamage() == OreDictionary.WILDCARD_VALUE || ingredient.getItemDamage() == actual.getItemDamage());
                if (loose ? !sameItem && !shareOreName(ingredient, actual)
                    : !sameItem || !ItemStack.areItemStackTagsEqual(ingredient, actual)) continue;
                long used = Math.min(remaining[i], needed);
                remaining[i] -= used;
                needed -= used;
            }
            if (needed != 0) return false;
        }
        for (long count : remaining) if (count != 0) return false;
        return true;
    }

    private static boolean shareOreName(ItemStack first, ItemStack second) {
        int[] left = OreDictionary.getOreIDs(first);
        int[] right = OreDictionary.getOreIDs(second);
        for (int a : left) for (int b : right) if (a == b) return true;
        return false;
    }

    private static List<ItemStack> copyItems(List<ItemStack> items) {
        List<ItemStack> copies = new ArrayList<>();
        for (ItemStack item : items) if (item != null) copies.add(item.copy());
        return Collections.unmodifiableList(copies);
    }

    private static List<FluidStack> copyFluids(List<FluidStack> fluids) {
        List<FluidStack> copies = new ArrayList<>();
        for (FluidStack fluid : fluids) if (fluid != null) copies.add(fluid.copy());
        return Collections.unmodifiableList(copies);
    }

    public enum Status { MATCHED, UNMATCHED, UNSUPPORTED }

    public static final class Report {
        public final List<ValidationRow> rows;

        private Report(List<ValidationRow> rows) {
            this.rows = Collections.unmodifiableList(new ArrayList<>(rows));
        }
    }

    public static final class ValidationRow {
        public final GeneratedPattern pattern;
        public final Status status;
        public final List<ItemStack> machineTools;
        public final List<String> diagnostics;

        private ValidationRow(GeneratedPattern pattern, Status status, List<ItemStack> machineTools, List<String> diagnostics) {
            this.pattern = pattern;
            this.status = status;
            this.machineTools = copyItems(machineTools);
            this.diagnostics = Collections.unmodifiableList(new ArrayList<>(new LinkedHashSet<>(diagnostics)));
        }
    }

    /** Snapshot is injectable without initializing a machine map and indexes all known recipe fluids once. */
    public static final class Snapshot {
        private final Map<Fluid, List<RecipeData>> byFluid = new IdentityHashMap<>();
        private final Map<Fluid, List<RecipeData>> byOutputFluid = new IdentityHashMap<>();
        private final List<String> diagnostics;

        public Snapshot(List<RecipeData> recipes, List<String> diagnostics) {
            for (RecipeData recipe : recipes) {
                Set<Fluid> indexed = Collections.newSetFromMap(new IdentityHashMap<>());
                for (Fluid fluid : recipe.indexFluids) {
                    if (fluid != null && indexed.add(fluid)) {
                        Map<Fluid, List<RecipeData>> target = recipe.extraction ? byOutputFluid : byFluid;
                        target.computeIfAbsent(fluid, ignored -> new ArrayList<>()).add(recipe);
                    }
                }
            }
            this.diagnostics = Collections.unmodifiableList(new ArrayList<>(new LinkedHashSet<>(diagnostics)));
        }
    }

    public static final class RecipeData {
        private final List<FluidStack> fluidInputs;
        private final List<FluidStack> fluidOutputs;
        private final List<ItemStack> outputs;
        private final List<ItemStack> consumedInputs;
        private final List<ItemStack> machineTools;
        private final List<Fluid> indexFluids;
        private final boolean enabled;
        private final String unsupportedReason;
        private final boolean extraction;

        private RecipeData(List<FluidStack> fluidInputs, List<FluidStack> fluidOutputs, List<ItemStack> outputs, List<ItemStack> itemInputs,
            List<Fluid> indexFluids, boolean enabled, String unsupportedReason, boolean extraction) {
            this.fluidInputs = copyFluids(fluidInputs);
            this.fluidOutputs = copyFluids(fluidOutputs);
            this.extraction = extraction;
            this.outputs = copyItems(outputs);
            this.indexFluids = Collections.unmodifiableList(new ArrayList<>(indexFluids));
            this.enabled = enabled;
            boolean invalid = extraction ? this.fluidOutputs.size() != 1 || !this.outputs.isEmpty()
                : this.fluidInputs.size() != 1 || this.outputs.size() != 1 || !this.fluidOutputs.isEmpty();
            for (FluidStack fluid : this.fluidInputs) if (fluid.getFluid() == null || fluid.amount <= 0) invalid = true;
            for (FluidStack fluid : this.fluidOutputs) if (fluid.getFluid() == null || fluid.amount <= 0) invalid = true;
            for (ItemStack item : this.outputs) if (item.getItem() == null || item.stackSize <= 0) invalid = true;
            List<ItemStack> consumed = new ArrayList<>();
            List<ItemStack> tools = new ArrayList<>();
            for (ItemStack item : itemInputs) {
                if (item == null) continue;
                if (item.getItem() == null || item.stackSize < 0) { invalid = true; continue; }
                ItemStack copy = item.copy();
                if (copy.stackSize == 0) { copy.stackSize = 1; tools.add(copy); }
                else consumed.add(copy);
            }
            this.consumedInputs = copyItems(consumed);
            this.machineTools = copyItems(tools);
            this.unsupportedReason = invalid ? "unsupported_recipe" : unsupportedReason;
        }

        public static RecipeData fromRecipe(GTRecipe recipe) {
            return fromRecipe(recipe, false);
        }

        public static RecipeData fromExtractionRecipe(GTRecipe recipe) {
            return fromRecipe(recipe, true);
        }

        private static RecipeData fromRecipe(GTRecipe recipe, boolean extraction) {
            if (recipe == null) throw new IllegalArgumentException("Missing recipe");
            List<FluidStack> fluids = recipe.mFluidInputs == null ? Collections.emptyList() : Arrays.asList(recipe.mFluidInputs);
            List<ItemStack> outputs = recipe.mOutputs == null ? Collections.emptyList() : Arrays.asList(recipe.mOutputs);
            List<FluidStack> fluidOutputs = recipe.mFluidOutputs == null ? Collections.emptyList() : Arrays.asList(recipe.mFluidOutputs);
            List<Fluid> index = new ArrayList<>();
            boolean unsupported = recipe.mSpecialItems != null || recipe.mSpecialValue != 0 || recipe.mNeedsEmptyOutput;
            boolean tagged = false;
            for (FluidStack fluid : fluids) {
                if (fluid != null) { if (!extraction) index.add(fluid.getFluid()); tagged |= fluid.tag != null; }
            }
            for (FluidStack fluid : fluidOutputs) {
                if (fluid != null) { if (extraction) index.add(fluid.getFluid()); tagged |= fluid.tag != null; }
            }
            if (recipe.mAltFluidInputs != null) {
                for (FluidStack[] alternatives : recipe.mAltFluidInputs) {
                    if (alternatives == null || alternatives.length == 0) continue;
                    unsupported = true;
                    for (FluidStack fluid : alternatives) if (fluid != null && !extraction) index.add(fluid.getFluid());
                }
            }
            if (recipe.getMetadataStorage() != null && !recipe.getMetadataStorage().getEntries().isEmpty()) unsupported = true;
            if (recipe.mInputs != null) {
                for (int i = 0; i < recipe.mInputs.length; i++) if (recipe.getInputChance(i) != 10000) unsupported = true;
            }
            if (recipe.mFluidInputs != null) {
                for (int i = 0; i < recipe.mFluidInputs.length; i++) if (recipe.getFluidInputChance(i) != 10000) unsupported = true;
            }
            if (recipe.mOutputs != null) {
                for (int i = 0; i < recipe.mOutputs.length; i++) if (recipe.getOutputChance(i) != 10000) unsupported = true;
            }
            if (recipe.mFluidOutputs != null) {
                for (int i = 0; i < recipe.mFluidOutputs.length; i++) if (recipe.getFluidOutputChance(i) != 10000) unsupported = true;
            }
            return new RecipeData(fluids, fluidOutputs, outputs, recipe.mInputs == null ? Collections.emptyList() : Arrays.asList(recipe.mInputs),
                index, recipe.mEnabled && !recipe.mFakeRecipe,
                tagged ? "tagged_fluid" : unsupported ? "unsupported_recipe" : null, extraction);
        }
    }
}
