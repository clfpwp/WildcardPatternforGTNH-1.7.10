package com.clfpwp.wildcardpattern.gui;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;
import com.clfpwp.wildcardpattern.compat.MoltenMaterialSupport.MaterialFluid;
import com.clfpwp.wildcardpattern.crafting.CompositeFluidPatternDetails;
import com.clfpwp.wildcardpattern.crafting.CompositeMoltenRecipeExpander;
import com.clfpwp.wildcardpattern.crafting.CompositeRecipeExclusions;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator.GeneratedPattern;
import com.clfpwp.wildcardpattern.crafting.WildcardPatternGenerator;
import com.clfpwp.wildcardpattern.item.CompositeMoltenInput;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;
import gregtech.api.enums.Materials;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;

/** Actual NBT, Forge fluid identities and AE details; fixture registries replace game startup only. */
class CompositeMoltenOutputBackendTest {

    @Test void versionTwoReadsWithoutMigrationAndKeepsGeneratedIdentity() throws Exception { probe("oldVersion"); }
    @Test void moltenOutputsRoundTripAndClearWithoutHiddenItemReferences() throws Exception { probe("stateRoundTrip"); }
    @Test void outputScalingPreservesRatiosUnitsAndOverflowGuards() throws Exception { probe("scaling"); }
    @Test void reverseMaterialExpansionUsesRegisteredItemsWithoutMachineRecipesOrOrePollution() throws Exception { probe("expansion"); }
    @Test void outputOnlyFluidPatternsExposeRealAeFluidsAtAllQuantityBoundaries() throws Exception { probe("details"); }
    @Test void displayAndBucketUnitsCannotChangeEncodedRecipeIdentityOrPayload() throws Exception { probe("identity"); }
    @Test void malformedOutputRulesAndDoubleMoltenTemplatesCannotFallBack() throws Exception { probe("invalid"); }
    @Test void exactExclusionsRefilterRawResultsWithoutChangingOrRescanningThem() throws Exception { probe("rawFiltering"); }

    private static void probe(String name) throws Exception { CompositeOreQueryTest.runProbe(Probe.class, name); }

    public static class Probe extends CompositeMoltenRecipeExpanderTest.Probe {

        static ItemStack outputTemplate(int amount, String unit) throws Exception {
            seed("ingotCopper", item(1, 1));
            Materials.Copper.mStandardMoltenFluid = copper;
            ItemStack template = template();
            CompositeWildcardPatternState.setWildcardInput(template, output("ingot*", 1));
            CompositeWildcardPatternState.setMoltenOutput(template, CompositeMoltenInput.of("moltenCopper", amount, unit));
            return template;
        }

        public static void oldVersion() throws Exception {
            seed("ingotCopper", item(1, 1));
            seed("plateCopper", item(2, 1));
            ItemStack old = template();
            CompositeWildcardPatternState.setWildcardInput(old, output("ingot*", 2));
            CompositeWildcardPatternState.setWildcardOutput(old, output("plate*", 3));
            old.getTagCompound().setInteger("CompositeConfigVersion", 2);
            NBTTagCompound before = (NBTTagCompound) old.getTagCompound().copy();
            assertTrue(CompositeWildcardPatternState.isCurrentConfiguration(old));
            CompositeWildcardPatternState.ensureInitialized(old);
            CompositeWildcardPatternState.exportConfig(old);
            List<ICraftingPatternDetails> oldDetails = CompositeWildcardPatternGenerator.generateAllDetails(old, null);
            assertEquals(1, oldDetails.size());
            assertEquals(before, old.getTagCompound());
            ItemStack current = old.copy();
            assertTrue(CompositeWildcardPatternState.upgradeConfiguration(current));
            assertEquals(3, current.getTagCompound().getInteger("CompositeConfigVersion"));
            List<ICraftingPatternDetails> currentDetails = CompositeWildcardPatternGenerator.generateAllDetails(current, null);
            assertEquals(WildcardPatternGenerator.getGeneratedPatternId(oldDetails.get(0).getPattern()),
                WildcardPatternGenerator.getGeneratedPatternId(currentDetails.get(0).getPattern()));
            ItemStack applied = old.copy();
            CompositeWildcardPatternState.applyConfig(applied, CompositeWildcardPatternState.exportConfig(old));
            assertEquals(3, applied.getTagCompound().getInteger("CompositeConfigVersion"));
            assertEquals(2, old.getTagCompound().getInteger("CompositeConfigVersion"));
        }

        public static void stateRoundTrip() throws Exception {
            for (int amount : new int[] { 1, 127, 128, 255, 256, 257, 2_100_000_000, Integer.MAX_VALUE }) {
                ItemStack template = outputTemplate(amount, "B");
                CompositeMoltenInput fluid = CompositeWildcardPatternState.getMoltenOutput(template).withDisplayStack(item(4, 64));
                CompositeWildcardPatternState.setMoltenOutput(template, fluid);
                assertTrue(CompositeWildcardPatternState.getWildcardOutput(template).isEmpty());
                NBTTagCompound saved = CompositeWildcardPatternState.exportConfig(template);
                assertEquals(3, saved.getInteger("CompositeConfigVersion"));
                assertEquals(amount, saved.getCompoundTag("CompositeMoltenOutput").getLong("Amount"));
                ItemStack received = template();
                CompositeWildcardPatternState.applyConfig(received, saved);
                ItemStack restored = ItemStack.loadItemStackFromNBT(received.writeToNBT(new NBTTagCompound()));
                assertTrue(CompositeWildcardPatternState.hasMoltenOutput(restored));
                assertEquals(amount, CompositeWildcardPatternState.getMoltenOutput(restored).getAmount());
                assertEquals("B", CompositeWildcardPatternState.getMoltenOutput(restored).getUnit());
                assertEquals(1, CompositeWildcardPatternState.getMoltenOutput(restored).getDisplayStack().stackSize);
                CompositeWildcardPatternState.setWildcardOutput(restored, output("plate*", 2));
                assertFalse(CompositeWildcardPatternState.hasMoltenOutput(restored));
                assertFalse(CompositeWildcardPatternState.exportConfig(restored).hasKey("CompositeMoltenOutput"));
            }
            ItemStack old = template();
            old.getTagCompound().setInteger("CompositeConfigVersion", 2);
            CompositeWildcardPatternState.setMoltenOutput(old, CompositeMoltenInput.of("molten*", 144, "mB"));
            assertEquals(3, old.getTagCompound().getInteger("CompositeConfigVersion"));
            CompositeWildcardPatternState.clearMoltenOutput(old);
            assertFalse(CompositeWildcardPatternState.hasMoltenOutput(old));
        }

        public static void scaling() throws Exception {
            ItemStack template = outputTemplate(288, "B");
            CompositeWildcardPatternState.setWildcardInput(template, output("ingot*", 2));
            CompositeWildcardPatternState.setFixedInputs(template, Collections.singletonList(item(20, 8)));
            CompositeWildcardPatternState.applyBitModification(template, 1);
            assertEquals(576, CompositeWildcardPatternState.getMoltenOutput(template).getAmount());
            assertEquals("B", CompositeWildcardPatternState.getMoltenOutput(template).getUnit());
            assertEquals(4, CompositeWildcardPatternState.getWildcardInput(template).getAmountLong());
            assertEquals(16, CompositeWildcardPatternState.getFixedInputs(template).get(0).stackSize);
            CompositeWildcardPatternState.applyBitModification(template, -1);
            assertEquals(288, CompositeWildcardPatternState.getMoltenOutput(template).getAmount());
            assertEquals(2, CompositeWildcardPatternState.getWildcardInput(template).getAmountLong());
            ItemStack boundary = outputTemplate(Integer.MAX_VALUE, "mB");
            NBTTagCompound before = (NBTTagCompound) boundary.getTagCompound().copy();
            CompositeWildcardPatternState.applyBitModification(boundary, 1);
            assertEquals(before, boundary.getTagCompound());
            assertEquals(0, CompositeWildcardPatternState.getMaxBitMultiplier(boundary));
        }

        public static void expansion() throws Exception {
            ItemStack template = outputTemplate(777, "mB");
            CompositeWildcardPatternState.setWildcardInput(template, output("ingot*", 13));
            List<ItemStack> fixed = Arrays.asList(item(20, 7), FixedFluidSupport.newDrop(new FluidStack(water, 1000)));
            CompositeWildcardPatternState.setFixedInputs(template, fixed);
            Set<String> before = names();
            List<GeneratedPattern> raw = CompositeWildcardPatternGenerator.generateRawPreviewPatterns(template);
            assertEquals(1, raw.size());
            GeneratedPattern pattern = raw.get(0);
            assertEquals(13, pattern.inputStack.stackSize);
            assertEquals(7, pattern.inputStacks.get(1).stackSize);
            assertEquals(1000, pattern.inputStacks.get(2).stackSize);
            assertTrue(FixedFluidSupport.isFluid(pattern.outputStack));
            assertSame(copper, FixedFluidSupport.getFluid(pattern.outputStack).getFluid());
            assertEquals(777, pattern.outputStack.stackSize);
            assertTrue(pattern.machineTools.isEmpty());
            assertTrue(CompositeWildcardPatternGenerator.generateRawMoltenPreview(template).outputOptions.isEmpty());
            assertEquals(before, names());
            ItemStack encoded = encode(template, pattern);
            assertEquals(20, encoded.getTagCompound().getTagList("in", 10).getCompoundTagAt(0).getShort("Damage"));
            assertEquals(1, encoded.getTagCompound().getTagList("in", 10).getCompoundTagAt(2).getShort("Damage"));
            assertInstanceOf(IAEFluidStack.class,
                CompositeWildcardPatternGenerator.createDetailForCurrentStack(encoded, null).getAEOutputs()[0]);
            assertTrue(CompositeMoltenRecipeExpander.expandOutput(template, output("gearGt*", 1),
                CompositeMoltenInput.of("molten*", 144, "mB"), Collections.emptyList(),
                materials(new MaterialFluid("Copper", copper))).patterns.isEmpty());
        }

        public static void details() throws Exception {
            for (int amount : new int[] { 1, 127, 128, 255, 256, 257, 2_100_000_000, Integer.MAX_VALUE }) {
                ItemStack template = outputTemplate(amount, "mB");
                List<ICraftingPatternDetails> expanded = CompositeWildcardPatternGenerator.generateAllDetails(template, null);
                assertEquals(1, expanded.size());
                ICraftingPatternDetails detail = expanded.get(0);
                assertInstanceOf(CompositeFluidPatternDetails.class, detail);
                assertInstanceOf(IAEItemStack.class, detail.getAEInputs()[0]);
                assertInstanceOf(IAEFluidStack.class, detail.getAEOutputs()[0]);
                assertInstanceOf(IAEFluidStack.class, detail.getCondensedAEOutputs()[0]);
                assertEquals(amount, detail.getAEOutputs()[0].getStackSize());
                assertEquals(amount, detail.getCondensedAEOutputs()[0].getStackSize());
                assertSame(copper, ((IAEFluidStack) detail.getAEOutputs()[0]).getFluidStack().getFluid());
                assertTrue(FixedFluidSupport.isFluid(detail.getOutputs()[0].getItemStack()));
                assertEquals(amount, detail.getPattern().getTagCompound().getTagList("out", 10).getCompoundTagAt(0).getLong("Cnt"));
                ItemStack restored = ItemStack.loadItemStackFromNBT(detail.getPattern().writeToNBT(new NBTTagCompound()));
                ICraftingPatternDetails afterReload = CompositeWildcardPatternGenerator.createDetailForCurrentStack(restored, null);
                assertNotNull(afterReload);
                assertInstanceOf(IAEFluidStack.class, afterReload.getAEOutputs()[0]);
                assertEquals(amount, afterReload.getAEOutputs()[0].getStackSize());
            }
            // The same fluid on each side must not be added together when checking integer bounds.
            ItemStack template = outputTemplate(144, "mB");
            CompositeWildcardPatternState.setFixedInputs(template,
                Collections.singletonList(FixedFluidSupport.newDrop(new FluidStack(copper, Integer.MAX_VALUE))));
            assertEquals(1, CompositeWildcardPatternGenerator.generateAllDetails(template, null).size());
        }

        public static void identity() throws Exception {
            ItemStack millibuckets = outputTemplate(144, "mB");
            ItemStack buckets = millibuckets.copy();
            CompositeWildcardPatternState.setMoltenOutput(buckets,
                CompositeWildcardPatternState.getMoltenOutput(buckets).withUnit("B").withDisplayStack(item(7, 1)));
            ItemStack a = CompositeWildcardPatternGenerator.generateAllDetails(millibuckets, null).get(0).getPattern();
            ItemStack b = CompositeWildcardPatternGenerator.generateAllDetails(buckets, null).get(0).getPattern();
            assertEquals(a.getTagCompound(), b.getTagCompound());
            assertEquals(WildcardPatternGenerator.getGeneratedPatternId(a), WildcardPatternGenerator.getGeneratedPatternId(b));
            assertFalse(a.getTagCompound().getCompoundTag("CompositeMoltenOutput").hasKey("Display"));
            assertEquals("mB", a.getTagCompound().getCompoundTag("CompositeMoltenOutput").getString("Unit"));
        }

        public static void invalid() throws Exception {
            for (String matcher : Arrays.asList("", "*", "**", "?", "*?*")) {
                ItemStack invalid = outputTemplate(144, "mB");
                CompositeWildcardPatternState.setMoltenOutput(invalid, CompositeMoltenInput.of(matcher, 144, "mB"));
                assertTrue(CompositeWildcardPatternGenerator.generatePreviewPatterns(invalid).isEmpty());
            }
            for (Object amount : Arrays.asList(0L, -1L, 2_147_483_648L, "144", 144)) {
                ItemStack invalid = outputTemplate(144, "mB");
                NBTTagCompound rule = invalid.getTagCompound().getCompoundTag("CompositeMoltenOutput");
                if (amount instanceof Long value) rule.setLong("Amount", value);
                else if (amount instanceof Integer value) rule.setInteger("Amount", value);
                else rule.setString("Amount", (String) amount);
                assertTrue(CompositeWildcardPatternGenerator.generatePreviewPatterns(invalid).isEmpty());
            }
            ItemStack unknownRule = outputTemplate(144, "mB");
            unknownRule.getTagCompound().getCompoundTag("CompositeMoltenOutput").setInteger("Version", 2);
            assertTrue(CompositeWildcardPatternGenerator.generatePreviewPatterns(unknownRule).isEmpty());
            ItemStack wrongType = outputTemplate(144, "mB");
            wrongType.getTagCompound().setString("CompositeMoltenOutput", "moltenCopper");
            assertFalse(CompositeWildcardPatternState.isCurrentConfiguration(wrongType));
            ItemStack both = outputTemplate(144, "mB");
            CompositeWildcardPatternState.setMoltenInput(both, CompositeMoltenInput.of("moltenCopper", 144, "mB"));
            assertTrue(CompositeWildcardPatternGenerator.generatePreviewPatterns(both).isEmpty());
            assertEquals(0, CompositeWildcardPatternState.getMaxBitMultiplier(both));
            assertTrue(CompositeWildcardPatternGenerator.generateRawMoltenPreview(both).diagnostics.stream()
                .anyMatch(value -> value.endsWith("both_fluids")));
            ItemStack mixedVersion = outputTemplate(144, "mB");
            mixedVersion.getTagCompound().setInteger("CompositeConfigVersion", 2);
            assertFalse(CompositeWildcardPatternState.isCurrentConfiguration(mixedVersion));
            ItemStack valid = CompositeWildcardPatternGenerator.generateAllDetails(outputTemplate(144, "mB"), null).get(0).getPattern();
            ItemStack tagged = valid.copy();
            NBTTagCompound own = new NBTTagCompound();
            own.setString("variant", "unsupported output fluid NBT");
            tagged.getTagCompound().getTagList("out", 10).getCompoundTagAt(0).getCompoundTag("tag").setTag("FluidTag", own);
            assertNull(CompositeWildcardPatternGenerator.createDetailForCurrentStack(tagged, null));
            for (long amount : new long[] { 0, -1, 2_147_483_648L }) {
                ItemStack invalid = valid.copy();
                invalid.getTagCompound().getTagList("out", 10).getCompoundTagAt(0).setLong("Cnt", amount);
                assertNull(CompositeWildcardPatternGenerator.createDetailForCurrentStack(invalid, null));
            }
        }

        public static void rawFiltering() throws Exception {
            ItemStack template = outputTemplate(144, "mB");
            List<GeneratedPattern> raw = CompositeWildcardPatternGenerator.generateRawPreviewPatterns(template);
            assertEquals(1, raw.size());
            CompositeRecipeExclusions.set(template, Collections.singletonList(CompositeRecipeExclusions.keyFor(raw.get(0))));
            assertTrue(CompositeWildcardPatternGenerator.filterPreviewPatterns(template, raw).isEmpty());
            assertEquals(1, raw.size());
            assertEquals(1, CompositeWildcardPatternGenerator.generateRawPreviewPatterns(template).size());
            assertTrue(CompositeWildcardPatternGenerator.generatePreviewPatterns(template).isEmpty());
            assertEquals(1, CompositeWildcardPatternGenerator.generateRawMoltenPreview(template).patterns.size());
            assertTrue(CompositeWildcardPatternGenerator.generateMoltenPreview(template).patterns.isEmpty());
            assertTrue(CompositeWildcardPatternGenerator.generateAllDetails(template, null).isEmpty());
            CompositeRecipeExclusions.set(template, Collections.emptyList());
            assertEquals(1, CompositeWildcardPatternGenerator.filterPreviewPatterns(template, raw).size());
        }
    }
}
