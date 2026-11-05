package com.clfpwp.wildcardpattern.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;
import com.clfpwp.wildcardpattern.compat.MoltenMaterialSupport;
import com.clfpwp.wildcardpattern.crafting.WildcardPatternEntry;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator;
import com.clfpwp.wildcardpattern.item.CompositeMoltenInput;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidContainerItem;
import net.minecraftforge.oredict.OreDictionary;

class CompositeMoltenRuleEditingTest {

    @Test
    void invalidFluidTextKeepsThePreviousQuantityAndBlocksSaving() throws Exception {
        Object state = blankState();
        field(state, "moltenMode").setBoolean(state, true);
        Field input = field(state, "moltenInput");
        Field invalid = field(state, "invalidMoltenAmount");
        Method update = method(state, "updateMoltenAmount", String.class);
        Method build = method(state, "buildStack");
        input.set(state, CompositeMoltenInput.of("molten*", 144, "B"));
        update.invoke(state, "2147483.647");
        assertEquals(Integer.MAX_VALUE, ((CompositeMoltenInput) input.get(state)).getAmount());
        assertFalse(invalid.getBoolean(state));
        for (String text : Arrays.asList("", "0", "-1", "1k", "NaN", "0.0001", "2147483.648")) {
            update.invoke(state, text);
            assertTrue(invalid.getBoolean(state), text);
            assertEquals(Integer.MAX_VALUE, ((CompositeMoltenInput) input.get(state)).getAmount());
            // The save path must return before touching the player when an edited amount is invalid.
            assertNull(build.invoke(state), text);
        }
        update.invoke(state, "0.144");
        assertFalse(invalid.getBoolean(state));
        assertEquals(144, ((CompositeMoltenInput) input.get(state)).getAmount());
        input.set(state, ((CompositeMoltenInput) input.get(state)).withUnit("mB"));
        update.invoke(state, "1.1");
        assertTrue(invalid.getBoolean(state));
        assertNull(build.invoke(state));
        update.invoke(state, "2147483647");
        assertFalse(invalid.getBoolean(state));
        assertEquals(Integer.MAX_VALUE, ((CompositeMoltenInput) input.get(state)).getAmount());
    }

    @Test
    void moltenDropsSetTheRuleWithoutReplacingTheConfiguredQuantity() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "drops");
    }

    @Test
    void inputDropsSelectMoltenWithoutChangingItsQuantityAndRejectOtherFluids() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "autoInput");
    }

    @Test
    void onlyCompositeInputDragFieldsPreserveTheSourceCount() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "dragFields");
    }

    @Test
    void dedupeOffersRegisteredVariantsAndCanRepairAnInvalidPreference() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "dedupe");
    }

    @Test
    void displayUnitsDoNotInvalidateGenerationButAmountsAndFiltersDo() {
        NBTTagCompound config = new NBTTagCompound();
        config.setTag("CompositeMoltenInput", CompositeMoltenInput.of("molten*", 144, "mB").toNbt());
        NBTTagCompound fixed = new NBTTagCompound();
        fixed.setLong("Cnt", 1000);
        fixed.setString("FluidUnit", "mB");
        NBTTagList inputs = new NBTTagList();
        inputs.appendTag(fixed);
        config.setTag("CompositeWildcardFixedInputs", inputs);
        NBTTagCompound before = (NBTTagCompound) config.copy();
        NBTTagCompound key = CompositeWildcardPatternWindow.normalizedGenerationConfig(config);
        assertEquals("mB", config.getCompoundTag("CompositeMoltenInput").getString("Unit"));
        config.getCompoundTag("CompositeMoltenInput").setString("Unit", "B");
        fixed.setString("FluidUnit", "B");
        config.setInteger("CompositeWildcardExpandedPatternCount", 100);
        assertEquals(key, CompositeWildcardPatternWindow.normalizedGenerationConfig(config));
        assertEquals("mB", before.getCompoundTag("CompositeMoltenInput").getString("Unit"));
        fixed.setLong("Cnt", 2000);
        assertFalse(key.equals(CompositeWildcardPatternWindow.normalizedGenerationConfig(config)));
        fixed.setLong("Cnt", 1000);
        config.setString("WildcardGlobalExcludeMaterials", "Iron");
        assertFalse(key.equals(CompositeWildcardPatternWindow.normalizedGenerationConfig(config)));
    }

    @Test
    void changingConfigurationMakesAnInFlightCheckStaleAndCancelsItsQueue() throws Exception {
        Object state = blankState();
        field(state, "validationRows").set(state, new ArrayList<>());
        NBTTagCompound original = new NBTTagCompound();
        original.setLong("Amount", 144);
        field(state, "observedConfiguration").set(state, original);
        field(state, "validationRunning").setBoolean(state, true);
        field(state, "pendingValidation").set(state, new ArrayList<>());
        Method observe = method(state, "observeConfiguration", NBTTagCompound.class);
        observe.invoke(state, original.copy());
        assertTrue(field(state, "validationRunning").getBoolean(state));
        NBTTagCompound changed = (NBTTagCompound) original.copy();
        changed.setLong("Amount", 288);
        observe.invoke(state, changed);
        assertTrue(field(state, "validationStale").getBoolean(state));
        assertFalse(field(state, "validationRunning").getBoolean(state));
        assertNull(field(state, "pendingValidation").get(state));
        field(state, "legacyConfiguration").setBoolean(state, true);
        assertNull(method(state, "buildStack").invoke(state));
    }

    @Test
    void unchangedConfigurationReusesTheWindowGenerationResult() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "cachedGeneration");
    }

    private static Object blankState() throws Exception {
        Class<?> type = Class.forName(CompositeWildcardPatternWindow.class.getName() + "$WindowState");
        Class<?> factoryType = Class.forName("sun.reflect.ReflectionFactory");
        Object factory = factoryType.getMethod("getReflectionFactory").invoke(null);
        Constructor<?> constructor = (Constructor<?>) factoryType.getMethod(
            "newConstructorForSerialization", Class.class, Constructor.class)
            .invoke(factory, type, Object.class.getDeclaredConstructor());
        constructor.setAccessible(true);
        return constructor.newInstance();
    }

    private static Field field(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static Method method(Object target, String name, Class<?>... parameters) throws Exception {
        Method method = target.getClass().getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }

    public static class Probe {
        private static Fluid molten;
        private static Fluid ordinary;
        private static int containerReads;

        public static void initialize() throws Exception {
            CompositeFixedFluidTest.Probe.initialize();
            Field water = CompositeFixedFluidTest.Probe.class.getDeclaredField("water");
            Field acid = CompositeFixedFluidTest.Probe.class.getDeclaredField("acid");
            water.setAccessible(true);
            acid.setAccessible(true);
            molten = (Fluid) water.get(null);
            ordinary = (Fluid) acid.get(null);
        }

        public static void drops() {
            MoltenMaterialSupport.Snapshot registry = new MoltenMaterialSupport.Snapshot(
                Collections.singletonList(new MoltenMaterialSupport.MaterialFluid("Iron", molten)), Collections.emptyList());
            CompositeMoltenInput previous = CompositeMoltenInput.of("moltenCopper", 288, "B");
            ItemStack container = new ItemStack(new MoltenContainer(), 16);
            CompositeMoltenInput next = CompositeWildcardRuleEditing.fromDroppedMoltenStack(
                previous, container, fluid -> registry.contains(fluid.getFluid()));
            assertEquals("molten*", next.getMatcher());
            assertEquals(288, next.getAmount());
            assertEquals("B", next.getUnit());
            assertEquals(16, container.stackSize);
            ItemStack drop = FixedFluidSupport.newDrop(new FluidStack(molten, 8000));
            assertEquals(288, CompositeWildcardRuleEditing.fromDroppedMoltenStack(
                previous, drop, fluid -> registry.contains(fluid.getFluid())).getAmount());
            for (ItemStack rejected : Arrays.asList(null,
                FixedFluidSupport.newDrop(new FluidStack(ordinary, 1000)), taggedDrop())) {
                assertThrows(IllegalArgumentException.class, () -> CompositeWildcardRuleEditing.fromDroppedMoltenStack(
                    previous, rejected, fluid -> registry.contains(fluid.getFluid())));
                assertEquals("moltenCopper", previous.getMatcher());
                assertEquals(288, previous.getAmount());
            }
        }

        public static void autoInput() throws Exception {
            MoltenMaterialSupport.Snapshot registry = new MoltenMaterialSupport.Snapshot(
                Collections.singletonList(new MoltenMaterialSupport.MaterialFluid("Iron", molten)), Collections.emptyList());
            for (CompositeMoltenInput previous : Arrays.asList(
                CompositeMoltenInput.empty(), CompositeMoltenInput.of("moltenCopper", 288, "B"))) {
                NBTTagCompound before = previous.toNbt();
                for (boolean moltenMode : new boolean[] { false, true }) {
                    containerReads = 0;
                    int[] recognitions = { 0 };
                    ItemStack container = new ItemStack(new MoltenContainer(), 16);
                    CompositeWildcardRuleEditing.InputDrop selected = CompositeWildcardRuleEditing.fromDroppedInput(
                        previous, moltenMode, container, fluid -> {
                            recognitions[0]++;
                            return registry.contains(fluid.getFluid());
                        });
                    assertTrue(selected.isMolten());
                    assertNull(selected.itemInput);
                    assertEquals("molten*", selected.moltenInput.getMatcher());
                    assertEquals(previous.getAmount(), selected.moltenInput.getAmount());
                    assertEquals(previous.getUnit(), selected.moltenInput.getUnit());
                    assertEquals(1, containerReads, "Decode the filled container only once");
                    assertEquals(1, recognitions[0], "Capture material identity only once");
                    assertEquals(16, container.stackSize);
                }
                for (ItemStack rejected : Arrays.asList(
                    FixedFluidSupport.newDrop(new FluidStack(ordinary, 1000)), taggedDrop())) {
                    assertThrows(IllegalArgumentException.class, () -> CompositeWildcardRuleEditing.fromDroppedInput(
                        previous, false, rejected, fluid -> registry.contains(fluid.getFluid())));
                }
                assertEquals(before, previous.toNbt());
            }
            Item plain = new Item().setUnlocalizedName("molten_gui_plain_item");
            Method register = Item.itemRegistry.getClass().getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
            register.setAccessible(true);
            register.invoke(Item.itemRegistry, 31011, "molten_gui_test:plain", plain);
            ItemStack source = new ItemStack(plain, 64);
            CompositeWildcardRuleEditing.InputDrop item = CompositeWildcardRuleEditing.fromDroppedInput(
                CompositeMoltenInput.empty(), false, source, fluid -> { throw new AssertionError("Items have no molten identity"); });
            assertFalse(item.isMolten());
            assertNull(item.moltenInput);
            assertEquals(1, item.itemInput.getAmountLong());
            assertEquals(64, source.stackSize);
            CompositeWildcardRuleEditing.InputDrop replacingFluid = CompositeWildcardRuleEditing.fromDroppedInput(
                CompositeMoltenInput.empty(), true, source, fluid -> true);
            assertFalse(replacingFluid.isMolten(), "A regular item can replace a fluid inside Ore mode");
            assertNull(replacingFluid.moltenInput);
            assertEquals(1, replacingFluid.itemInput.getAmountLong());
            assertEquals(64, source.stackSize);
            assertThrows(IllegalArgumentException.class, () -> CompositeWildcardRuleEditing.fromDroppedMoltenStack(
                CompositeMoltenInput.empty(), source, fluid -> true));
        }

        public static void dragFields() {
            List<ItemStack> received = new ArrayList<>();
            ItemStack drop = FixedFluidSupport.newDrop(new FluidStack(molten, 8000));
            WildcardEntryDropTextField ordinary = new WildcardEntryDropTextField(received::add);
            WildcardEntryDropTextField compositeInput = new WildcardEntryDropTextField(received::add, false);
            assertTrue(ordinary.handleDragAndDrop(drop, 0));
            assertTrue(compositeInput.handleDragAndDrop(drop, 0));
            assertEquals(1, received.get(0).stackSize);
            assertEquals(8000, received.get(1).stackSize);
            assertEquals(8000, drop.stackSize);
            assertTrue(received.get(0) != drop);
            assertTrue(received.get(1) != drop);
            assertFalse(compositeInput.handleDragAndDrop(null, 0));
        }

        @SuppressWarnings("unchecked")
        public static void dedupe() throws Exception {
            Item item = new Item();
            Method register = Item.itemRegistry.getClass().getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
            register.setAccessible(true);
            register.invoke(Item.itemRegistry, 31010, "molten_gui_test:plate", item);
            Field delegateName = item.delegate.getClass().getDeclaredField("name");
            delegateName.setAccessible(true);
            delegateName.set(item.delegate, "molten_gui_test:plate");
            ItemStack actual = new ItemStack(item, 1, 0);
            ItemStack alternateRecipe = new ItemStack(item, 1, 1);
            ItemStack oreOnly = new ItemStack(item, 1, 2);
            seedOre("plateIron", actual, alternateRecipe, oreOnly);
            Object state = blankState();
            field(state, "moltenMode").setBoolean(state, true);
            NBTTagCompound output = new NBTTagCompound();
            output.setBoolean("Mode", true);
            output.setString("Matcher", "plate*");
            output.setLong("Amount", 1);
            field(state, "outputEntry").set(state, WildcardPatternEntry.fromNbt(output));
            Map<String, List<ItemStack>> actualOptions = new LinkedHashMap<>();
            actualOptions.put("Iron", Arrays.asList(actual, alternateRecipe, oreOnly));
            field(state, "moltenOutputOptions").set(state, actualOptions);
            field(state, "moltenDedupeOptions").set(state, new LinkedHashMap<>());
            Map<String, ItemStack> preferred = new LinkedHashMap<>();
            preferred.put("plateIron", new ItemStack(item, 1, 3));
            field(state, "preferredOreStacks").set(state, preferred);
            List<Object> rows = new ArrayList<>();
            Method collect = method(state, "collectDedupeRow", List.class, String.class, Map.class);
            collect.invoke(state, rows, "Iron", Collections.emptyMap());
            assertEquals(1, rows.size());
            assertFalse(field(rows.get(0), "inputDuplicate").getBoolean(rows.get(0)));
            assertTrue(field(rows.get(0), "outputDuplicate").getBoolean(rows.get(0)));
            List<ItemStack> offered = (List<ItemStack>) method(state, "getDedupeOptions", String.class).invoke(state, "plateIron");
            assertEquals(3, offered.size());
            assertEquals(0, offered.get(0).getItemDamage());
            assertEquals(1, offered.get(1).getItemDamage());
            assertEquals(2, offered.get(2).getItemDamage());
            rows.clear();
            actualOptions.put("Iron", Collections.singletonList(actual));
            collect.invoke(state, rows, "Iron", Collections.emptyMap());
            assertEquals(1, rows.size(), "A sole real output must remain selectable to repair an invalid preference");
            assertEquals(1, ((List<?>) method(state, "getDedupeOptions", String.class).invoke(state, "plateIron")).size());
        }

        public static void cachedGeneration() throws Exception {
            Item item = new Item();
            Method register = Item.itemRegistry.getClass().getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
            register.setAccessible(true);
            register.invoke(Item.itemRegistry, 31012, "molten_gui_test:cached", item);
            ItemStack template = new ItemStack(item);
            CompositeWildcardPatternState.resetConfiguration(template);
            CompositeWildcardPatternGenerator.markAsCompositeWildcard(template);
            CompositeWildcardPatternState.setMoltenInput(template, CompositeMoltenInput.of("molten*", 144, "mB"));
            NBTTagCompound key = CompositeWildcardPatternWindow.normalizedGenerationConfig(
                CompositeWildcardPatternState.exportConfig(template));
            Object state = blankState();
            field(state, "moltenMode").setBoolean(state, true);
            field(state, "observedConfiguration").set(state, key.copy());
            field(state, "cachedConfiguration").set(state, key);
            List<CompositeWildcardPatternGenerator.GeneratedPattern> cached = new ArrayList<>();
            field(state, "cachedPatterns").set(state, cached);
            field(state, "cachedRawPatterns").set(state, cached);
            field(state, "cachedDiagnostics").set(state, Collections.singletonList("cached diagnostic"));
            field(state, "cachedOutputOptions").set(state, Collections.emptyMap());
            field(state, "previewDiagnostics").set(state, new ArrayList<>());
            field(state, "moltenOutputOptions").set(state, new LinkedHashMap<>());
            field(state, "moltenDedupeOptions").set(state, new LinkedHashMap<>());
            Method generate = method(state, "generatePreview", ItemStack.class);
            assertSame(cached, generate.invoke(state, template));
            assertSame(cached, generate.invoke(state, template));
            CompositeWildcardPatternState.setMoltenInput(template, CompositeMoltenInput.of("molten*", 144, "B"));
            assertSame(cached, generate.invoke(state, template));
            assertEquals(Collections.singletonList("cached diagnostic"), field(state, "previewDiagnostics").get(state));
        }

        @SuppressWarnings("unchecked")
        private static void seedOre(String name, ItemStack... stacks) throws Exception {
            CompositeOreQueryTest.Probe.seed(name, stacks);
            // Keep Forge's real reverse lookup intact while skipping its FML registration event.
            Field reverse = OreDictionary.class.getDeclaredField("stackToId");
            reverse.setAccessible(true);
            Map<Integer, List<Integer>> idsByStack = (Map<Integer, List<Integer>>) reverse.get(null);
            int oreId = OreDictionary.getOreID(name);
            for (ItemStack stack : stacks) {
                int hash = Item.getIdFromItem(stack.getItem());
                if (stack.getItemDamage() != OreDictionary.WILDCARD_VALUE) hash |= (stack.getItemDamage() + 1) << 16;
                List<Integer> ids = idsByStack.computeIfAbsent(hash, ignored -> new ArrayList<>());
                if (!ids.contains(oreId)) ids.add(oreId);
            }
        }

        private static ItemStack taggedDrop() {
            FluidStack fluid = new FluidStack(molten, 144);
            fluid.tag = new NBTTagCompound();
            fluid.tag.setString("variant", "unsafe_to_strip");
            return FixedFluidSupport.newDrop(fluid);
        }

        public static class MoltenContainer extends Item implements IFluidContainerItem {
            @Override public FluidStack getFluid(ItemStack stack) {
                containerReads++;
                return new FluidStack(molten, 1000);
            }
            @Override public int getCapacity(ItemStack stack) { return 1000; }
            @Override public int fill(ItemStack stack, FluidStack fluid, boolean perform) { throw new AssertionError("No filling"); }
            @Override public FluidStack drain(ItemStack stack, int amount, boolean perform) { throw new AssertionError("No draining"); }
        }
    }
}
