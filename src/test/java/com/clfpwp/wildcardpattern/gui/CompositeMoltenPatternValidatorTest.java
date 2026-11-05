package com.clfpwp.wildcardpattern.gui;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;

import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;
import com.clfpwp.wildcardpattern.crafting.CompositeMoltenPatternValidator;
import com.clfpwp.wildcardpattern.crafting.CompositeMoltenPatternValidator.RecipeData;
import com.clfpwp.wildcardpattern.crafting.CompositeMoltenPatternValidator.Report;
import com.clfpwp.wildcardpattern.crafting.CompositeMoltenPatternValidator.Snapshot;
import com.clfpwp.wildcardpattern.crafting.CompositeMoltenPatternValidator.Status;
import com.clfpwp.wildcardpattern.crafting.CompositeMoltenPatternValidator.ValidationRow;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator.GeneratedPattern;
import com.clfpwp.wildcardpattern.item.WildcardPatternConfig;

import gregtech.api.util.GTRecipe;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

/** The recipe data comes from actual GTRecipe instances. Only full-pack discovery is injected. */
class CompositeMoltenPatternValidatorTest {

    @Test void realRecipesReportFixedConsumablesAndNonConsumedToolsWithoutChangingPatterns() throws Exception { probe("matchingAndTools"); }
    @Test void arbitraryDefaultsRemainGeneratedWhenSolidifierAmountsOrConsumablesDoNotMatch() throws Exception { probe("mismatches"); }
    @Test void unsupportedStructuresAndUnavailableDataAreNotReportedAsDefiniteFailures() throws Exception { probe("unsupportedRecipes"); }
    @Test void selectedVariantsAndRecipeSnapshotsAreComparedExactly() throws Exception { probe("variantsAndSnapshots"); }
    @Test void onlyExplicitChecksRequestOneRecipeSnapshot() throws Exception { probe("onDemand"); }
    @Test void extractorChecksActualFluidOutputAndAllConsumableRatios() throws Exception { probe("extraction"); }
    @Test void failuresAndUnknownsComeBeforeMatchesWithoutReorderingTheirPeers() throws Exception { probe("failureOrdering"); }

    private static void probe(String name) throws Exception { CompositeOreQueryTest.runProbe(Probe.class, name); }

    public static class Probe extends CompositeMoltenRecipeExpanderTest.Probe {

        private static GeneratedPattern generated(String material, List<ItemStack> inputs, ItemStack output) throws Exception {
            java.lang.reflect.Constructor<GeneratedPattern> constructor = GeneratedPattern.class.getDeclaredConstructor(
                String.class, List.class, ItemStack.class);
            constructor.setAccessible(true);
            return constructor.newInstance(material, inputs, output);
        }

        private static GTRecipe recipe(Fluid fluid, int amount, ItemStack output, ItemStack... ingredients) {
            return new GTRecipe(false, ingredients, new ItemStack[] { output }, null,
                null, null, null, null, new FluidStack[] { new FluidStack(fluid, amount) }, new FluidStack[0], 20, 8, 0);
        }

        private static Snapshot snapshot(GTRecipe... recipes) {
            List<RecipeData> data = new ArrayList<>();
            for (GTRecipe recipe : recipes) data.add(RecipeData.fromRecipe(recipe));
            return new Snapshot(data, Collections.emptyList());
        }

        private static List<GeneratedPattern> patterns(int amount, int count, List<ItemStack> fixed) {
            List<GeneratedPattern> generated = expand(template(), amount, "ingot*", count, fixed).patterns;
            assertEquals(1, generated.size(), "machine validation must never filter default expansion");
            return generated;
        }

        private static ValidationRow check(List<GeneratedPattern> patterns, Snapshot snapshot) {
            Report report = CompositeMoltenPatternValidator.validate(patterns, snapshot);
            assertEquals(patterns.size(), report.rows.size());
            return report.rows.get(0);
        }

        private static List<NBTTagCompound> contents(GeneratedPattern pattern) {
            List<NBTTagCompound> contents = new ArrayList<>();
            for (ItemStack input : pattern.inputStacks) contents.add(input.writeToNBT(new NBTTagCompound()));
            contents.add(pattern.outputStack.writeToNBT(new NBTTagCompound()));
            return contents;
        }

        public static void matchingAndTools() throws Exception {
            seed("ingotCopper", item(1, 1));
            GTRecipe recipe = recipe(copper, 144, item(1, 1), item(80, 0), item(20, 2));
            List<GeneratedPattern> patterns = patterns(288, 2, Collections.singletonList(item(20, 4)));
            GeneratedPattern pattern = patterns.get(0);
            List<NBTTagCompound> before = contents(pattern);
            ValidationRow row = check(patterns, snapshot(recipe));
            assertEquals(Status.MATCHED, row.status);
            assertSame(pattern, row.pattern);
            assertTrue(pattern.machineTools.isEmpty(), "only the report knows the machine's tools");
            assertEquals(1, row.machineTools.size());
            assertEquals(80, row.machineTools.get(0).getItemDamage());
            assertEquals(1, row.machineTools.get(0).stackSize);
            assertEquals(0, recipe.mInputs[0].stackSize);
            assertEquals(before, contents(pattern));
            assertThrows(UnsupportedOperationException.class, () -> row.machineTools.add(item(0, 1)));
            List<ItemStack> split = Arrays.asList(item(20, 1), item(20, 3), FixedFluidSupport.newDrop(new FluidStack(copper, 72)));
            assertEquals(Status.MATCHED, check(patterns(216, 2, split), snapshot(recipe)).status);
        }

        public static void mismatches() throws Exception {
            seed("ingotCopper", item(1, 1));
            Snapshot recipes = snapshot(recipe(copper, 144, item(1, 1), item(80, 0), item(20, 2)));
            assertEquals(Status.UNMATCHED, check(patterns(287, 2, Collections.singletonList(item(20, 4))), recipes).status);
            assertEquals(Status.UNMATCHED, check(patterns(288, 1, Collections.singletonList(item(20, 4))), recipes).status);
            assertEquals(Status.UNMATCHED, check(patterns(288, 2, Collections.emptyList()), recipes).status);
            assertEquals(Status.UNMATCHED, check(patterns(288, 2, Arrays.asList(item(20, 4), item(80, 1))), recipes).status);
            assertEquals(Status.UNMATCHED, check(patterns(144, 1, Collections.emptyList()), snapshot()).status);
            ValidationRow multipleFluids = check(patterns(216, 2,
                Arrays.asList(item(20, 4), FixedFluidSupport.newDrop(new FluidStack(water, 72)))), recipes);
            assertEquals(Status.UNSUPPORTED, multipleFluids.status);
            assertTrue(multipleFluids.diagnostics.get(0).endsWith("multiple_fluids"));
        }

        public static void unsupportedRecipes() throws Exception {
            seed("ingotCopper", item(1, 1));
            List<GeneratedPattern> patterns = patterns(144, 1, Collections.emptyList());
            assertEquals(Status.MATCHED, check(patterns, snapshot(recipe(copper, 144, item(1, 1), item(80, 0)))).status);
            for (int variant = 0; variant < 12; variant++) {
                GTRecipe recipe = recipe(copper, 144, item(1, 1), item(80, 0));
                switch (variant) {
                    case 0: recipe.mEnabled = false; break;
                    case 1: recipe.mFakeRecipe = true; break;
                    case 2: recipe.mOutputChances = new int[] { 5000 }; break;
                    case 3: recipe.mInputChances = new int[] { 5000 }; break;
                    case 4: recipe.mFluidInputChances = new int[] { 5000 }; break;
                    case 5: recipe.mOutputs = new ItemStack[] { item(1, 1), item(2, 1) }; break;
                    case 6: recipe.mFluidOutputs = new FluidStack[] { new FluidStack(water, 1) }; break;
                    case 7: recipe.mSpecialValue = 1; break;
                    case 8: recipe.mNeedsEmptyOutput = true; break;
                    case 9: recipe.mSpecialItems = item(3, 1); break;
                    case 10: recipe.mAltFluidInputs = new FluidStack[][] { { new FluidStack(water, 144) } }; break;
                    default: recipe.mFluidInputs = new FluidStack[] { new FluidStack(copper, 144), new FluidStack(water, 1) };
                }
                ValidationRow row = check(patterns, snapshot(recipe));
                assertEquals(variant < 2 ? Status.UNMATCHED : Status.UNSUPPORTED, row.status, "variant " + variant);
                assertFalse(row.diagnostics.isEmpty());
            }
            GTRecipe tagged = recipe(copper, 144, item(1, 1));
            tagged.mFluidInputs[0].tag = new NBTTagCompound();
            tagged.mFluidInputs[0].tag.setString("grade", "special");
            assertEquals(Status.UNSUPPORTED, check(patterns, snapshot(tagged)).status);
            Snapshot unavailable = new Snapshot(Collections.emptyList(), Collections.singletonList("gui.composite_wildcardpattern.molten_reason.recipes_unavailable"));
            assertEquals(Status.UNSUPPORTED, check(patterns, unavailable).status);
        }

        public static void variantsAndSnapshots() throws Exception {
            ItemStack first = item(1, 1);
            first.setTagCompound(new NBTTagCompound());
            first.getTagCompound().setString("variant", "original");
            seed("ingotCopper", first.copy(), item(2, 1));
            GTRecipe actual = recipe(copper, 144, first);
            Snapshot copied = snapshot(actual);
            actual.mOutputs[0].getTagCompound().setString("variant", "later mutation");
            assertEquals(Status.MATCHED, check(patterns(144, 1, Collections.emptyList()), copied).status);
            ItemStack template = template();
            WildcardPatternConfig.setPreferredOreStack(template, "ingotCopper", item(2, 1));
            List<GeneratedPattern> preferred = expand(template, 144, "ingot*", 1, Collections.emptyList()).patterns;
            assertEquals(2, preferred.get(0).outputStack.getItemDamage());
            assertEquals(Status.UNMATCHED, check(preferred, copied).status);
            assertEquals(Status.MATCHED, check(preferred, snapshot(recipe(copper, 144, item(2, 1)))).status);
            assertEquals(2, preferred.get(0).outputStack.getItemDamage());
            assertEquals(2, WildcardPatternConfig.getPreferredOreStack(template, "ingotCopper").getItemDamage());
        }

        public static void onDemand() throws Exception {
            seed("ingotCopper", item(1, 1));
            AtomicInteger requests = new AtomicInteger();
            Snapshot recipes = snapshot(recipe(copper, 144, item(1, 1)));
            Supplier<Snapshot> source = () -> { requests.incrementAndGet(); return recipes; };
            ItemStack template = template();
            List<GeneratedPattern> patterns = expand(template, 144, "ingot*", 1, Collections.emptyList()).patterns;
            ItemStack encoded = encode(template, patterns.get(0));
            assertNotNull(CompositeWildcardPatternGenerator.createDetailForCurrentStack(encoded, null));
            assertEquals(0, requests.get());
            NBTTagCompound before = (NBTTagCompound) encoded.getTagCompound().copy();
            assertEquals(Status.MATCHED, CompositeMoltenPatternValidator.validate(patterns, source).rows.get(0).status);
            assertEquals(1, requests.get());
            assertEquals(before, encoded.getTagCompound());
            assertTrue(CompositeMoltenPatternValidator.validate(Collections.emptyList(), source).rows.isEmpty());
            assertEquals(1, requests.get());
            Report unavailable = CompositeMoltenPatternValidator.validate(patterns, () -> { throw new IllegalStateException("not loaded"); });
            assertEquals(Status.UNSUPPORTED, unavailable.rows.get(0).status);
        }

        public static void extraction() throws Exception {
            GTRecipe recipe = new GTRecipe(false, new ItemStack[] { item(1, 1), item(20, 2), item(80, 0) },
                new ItemStack[0], null, null, null, null, null, new FluidStack[0],
                new FluidStack[] { new FluidStack(copper, 144) }, 20, 8, 0);
            Snapshot data = new Snapshot(Collections.singletonList(RecipeData.fromExtractionRecipe(recipe)), Collections.emptyList());
            GeneratedPattern actual = generated("Copper", Arrays.asList(item(1, 2), item(20, 4)),
                FixedFluidSupport.newDrop(new FluidStack(copper, 288)));
            List<NBTTagCompound> before = contents(actual);
            ValidationRow match = check(Collections.singletonList(actual), data);
            assertEquals(Status.MATCHED, match.status);
            assertEquals(80, match.machineTools.get(0).getItemDamage());
            assertEquals(before, contents(actual));
            GeneratedPattern ratio = generated("Copper", actual.inputStacks,
                FixedFluidSupport.newDrop(new FluidStack(copper, 287)));
            assertEquals(Status.UNMATCHED, check(Collections.singletonList(ratio), data).status);
            GeneratedPattern missing = generated("Copper", Collections.singletonList(item(1, 2)), actual.outputStack);
            assertEquals(Status.UNMATCHED, check(Collections.singletonList(missing), data).status);
            ItemStack withExtraNbt = item(1, 2);
            withExtraNbt.setTagCompound(new NBTTagCompound());
            withExtraNbt.getTagCompound().setString("extra", "may be ignored by GT");
            assertEquals(Status.UNSUPPORTED, check(Collections.singletonList(generated("Copper",
                Arrays.asList(withExtraNbt, item(20, 4)), actual.outputStack)), data).status);
            seed("ingotCopper", item(1, 1), item(2, 1));
            assertEquals(Status.UNSUPPORTED, check(Collections.singletonList(generated("Copper",
                Arrays.asList(item(2, 2), item(20, 4)), actual.outputStack)), data).status);
            recipe.mFluidOutputs[0].amount = 1;
            assertEquals(Status.MATCHED, check(Collections.singletonList(actual), data).status, "snapshot owns its fluid data");
            recipe.mFluidOutputs[0].tag = new NBTTagCompound();
            recipe.mFluidOutputs[0].tag.setString("special", "grade");
            assertEquals(Status.UNSUPPORTED, check(Collections.singletonList(actual),
                new Snapshot(Collections.singletonList(RecipeData.fromExtractionRecipe(recipe)), Collections.emptyList())).status);
        }

        public static void failureOrdering() throws Exception {
            seed("ingotCopper", item(1, 1));
            GeneratedPattern match = patterns(144, 1, Collections.emptyList()).get(0);
            GeneratedPattern firstFailure = generated("failure-a", match.inputStacks, item(2, 1));
            GeneratedPattern unknown = generated("unknown", Collections.singletonList(item(1, 1)), item(1, 1));
            GeneratedPattern secondFailure = generated("failure-b", match.inputStacks, item(3, 1));
            Report report = CompositeMoltenPatternValidator.validate(Arrays.asList(match, firstFailure, unknown, secondFailure),
                snapshot(recipe(copper, 144, item(1, 1))));
            assertSame(firstFailure, report.rows.get(0).pattern);
            assertSame(secondFailure, report.rows.get(1).pattern);
            assertEquals(Status.UNSUPPORTED, report.rows.get(2).status);
            assertSame(match, report.rows.get(3).pattern);
        }
    }
}
