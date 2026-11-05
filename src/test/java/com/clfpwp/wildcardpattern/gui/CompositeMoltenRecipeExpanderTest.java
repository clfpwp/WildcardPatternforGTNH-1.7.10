package com.clfpwp.wildcardpattern.gui;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEFluidStack;
import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;
import com.clfpwp.wildcardpattern.compat.MoltenMaterialSupport;
import com.clfpwp.wildcardpattern.compat.MoltenMaterialSupport.MaterialFluid;
import com.clfpwp.wildcardpattern.crafting.CompositeMoltenRecipeExpander;
import com.clfpwp.wildcardpattern.crafting.CompositeMoltenRecipeExpander.Result;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator.GeneratedPattern;
import com.clfpwp.wildcardpattern.crafting.WildcardPatternEntry;
import com.clfpwp.wildcardpattern.item.CompositeMoltenInput;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;
import com.clfpwp.wildcardpattern.item.WildcardPatternConfig;

import gregtech.api.enums.Materials;
import gtPlusPlus.core.material.Material;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

/** Real Forge items/NBT/queries; only game startup and registration events are replaced by registry fixtures. */
class CompositeMoltenRecipeExpanderTest {

    @Test void defaultsDoNotLinkMachineRecipeMapsOrTheOptionalChecker() throws Exception {
        for (Class<?> type : Arrays.asList(CompositeMoltenRecipeExpander.class, CompositeWildcardPatternGenerator.class, MoltenMaterialSupport.class)) {
            try (InputStream stream = type.getResourceAsStream("/" + type.getName().replace('.', '/') + ".class")) {
                ClassNode node = new ClassNode();
                new ClassReader(stream).accept(node, 0);
                for (MethodNode method : node.methods) {
                    for (AbstractInsnNode instruction : method.instructions.toArray()) {
                        String owner = instruction instanceof FieldInsnNode field ? field.owner
                            : instruction instanceof MethodInsnNode call ? call.owner : "";
                        assertFalse(owner.contains("RecipeMaps") || owner.contains("CompositeMoltenPatternValidator"), type.getName() + "." + method.name);
                    }
                }
            }
        }
    }

    @Test void defaultsExpandWithoutAnyRecipesAndPreserveArbitraryAmountsAndFixedInputs() throws Exception { probe("defaultExpansion"); }
    @Test void outputRulesKeepTheOrdinaryPrefixAndPreferenceSemantics() throws Exception { probe("outputRules"); }
    @Test void caseAliasesAcrossDistinctFluidsSharePreferencesWithoutMergingBindings() throws Exception { probe("crossFluidCasePreferences"); }
    @Test void stableCandidatesCanonicalizeCaseButKeepDistinctMaterialAndFluidBindings() throws Exception { probe("stableCandidates"); }
    @Test void defaultFluidGuardsAndItemNbtRemainIntact() throws Exception { probe("fluidGuardsAndCopies"); }
    @Test void encodedSchemaAndFixedFirstDeliveryRemainCompatible() throws Exception { probe("encodingAndVersions"); }
    @Test void existingMaterialRegistriesAreReadWithoutNameGuessingOrPermanentCaches() throws Exception { probe("materialRegistries"); }
    @Test void invalidModesCannotFallBackToItemExpansion() throws Exception { probe("invalidMode"); }

    private static void probe(String name) throws Exception { CompositeOreQueryTest.runProbe(Probe.class, name); }

    public static class Probe extends CompositeFixedFluidTest.Probe {
        static Fluid copper;
        static Fluid water;
        static Item item;
        static int nextFluidId;

        public static void initialize() throws Exception {
            CompositeFixedFluidTest.Probe.initialize();
            nextFluidId = 40;
            copper = fluid("molten.fixturecopper");
            water = fluid("fixturewater");
            item = new Item() {
                @Override public String getItemStackDisplayName(ItemStack stack) { return "Fixture Part " + stack.getItemDamage(); }
            };
            Method register = Item.itemRegistry.getClass().getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
            register.setAccessible(true);
            register.invoke(Item.itemRegistry, 32000, "molten_test:part", item);
            Field delegateName = item.delegate.getClass().getDeclaredField("name");
            delegateName.setAccessible(true);
            delegateName.set(item.delegate, "molten_test:part");
        }

        static Fluid fluid(String name) throws Exception {
            Fluid fluid = new Fluid(name);
            Method seed = CompositeFixedFluidTest.Probe.class.getDeclaredMethod("seedFluid", Fluid.class, int.class);
            seed.setAccessible(true);
            seed.invoke(null, fluid, nextFluidId++);
            return fluid;
        }

        static ItemStack item(int damage, int count) { return new ItemStack(item, count, damage); }

        @SuppressWarnings("unchecked")
        static void seed(String name, ItemStack... stacks) throws Exception {
            CompositeOreQueryTest.Probe.seed(name, stacks);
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

        static ItemStack template() {
            ItemStack template = item(99, 1);
            CompositeWildcardPatternState.resetConfiguration(template);
            template.getTagCompound().setBoolean("CompositeWildcardPattern", true);
            return template;
        }

        static WildcardPatternEntry output(String matcher, int count) {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setBoolean("Mode", true);
            tag.setString("Matcher", matcher);
            tag.setLong("Amount", count);
            return WildcardPatternEntry.fromNbt(tag);
        }

        static MoltenMaterialSupport.Snapshot materials(MaterialFluid... values) {
            return new MoltenMaterialSupport.Snapshot(Arrays.asList(values), Collections.emptyList());
        }

        static Result expand(ItemStack template, int amount, String matcher, int outputCount, List<ItemStack> fixed) {
            return expand(template, amount, matcher, outputCount, fixed, materials(new MaterialFluid("Copper", copper)));
        }

        static Result expand(ItemStack template, int amount, String matcher, int outputCount, List<ItemStack> fixed,
            MoltenMaterialSupport.Snapshot snapshot) {
            return CompositeMoltenRecipeExpander.expand(template, CompositeMoltenInput.of("molten*", amount, "mB"),
                output(matcher, outputCount), fixed, snapshot);
        }

        static ItemStack encode(ItemStack template, GeneratedPattern generated) throws Exception {
            Method encode = CompositeWildcardPatternGenerator.class.getDeclaredMethod("createPatternStack",
                ItemStack.class, String.class, List.class, ItemStack.class);
            encode.setAccessible(true);
            return (ItemStack) encode.invoke(null, template, generated.materialName, generated.inputStacks, generated.outputStack);
        }

        public static void defaultExpansion() throws Exception {
            List<MaterialFluid> candidates = new ArrayList<>();
            int damage = 1;
            for (String name : Arrays.asList("Copper", "Glass", "Polyethylene", "Rubber")) {
                Fluid fluid = name.equals("Copper") ? copper : fluid("molten.fixture" + name.toLowerCase());
                candidates.add(new MaterialFluid(name, fluid));
                seed("ingot" + name, item(damage++, 1));
            }
            Set<String> before = names();
            List<ItemStack> fixed = Arrays.asList(item(20, 7), FixedFluidSupport.newDrop(new FluidStack(water, 1000)));
            Result result = expand(template(), 777, "ingot*", 13, fixed,
                new MoltenMaterialSupport.Snapshot(candidates, Collections.emptyList()));
            assertEquals(4, result.patterns.size());
            for (GeneratedPattern pattern : result.patterns) {
                assertEquals(777, pattern.inputStack.stackSize);
                assertEquals(13, pattern.outputStack.stackSize);
                assertEquals(3, pattern.inputStacks.size());
                assertEquals(7, pattern.inputStacks.get(1).stackSize);
                assertEquals(1000, pattern.inputStacks.get(2).stackSize);
                assertTrue(pattern.machineTools.isEmpty());
            }
            // Exercise the actual public preview/save expansion path with no recipe map setup.
            Materials.Copper.mStandardMoltenFluid = copper;
            ItemStack template = template();
            CompositeWildcardPatternState.setMoltenInput(template, CompositeMoltenInput.of("moltenCopper", 777, "mB"));
            CompositeWildcardPatternState.setWildcardOutput(template, output("ingot*", 13));
            CompositeWildcardPatternState.setFixedInputs(template, fixed);
            assertEquals(1, CompositeWildcardPatternGenerator.generatePreviewPatterns(template).size());
            assertEquals(1, CompositeWildcardPatternGenerator.generateAllDetails(template, null).size());
            assertEquals(before, names());
        }

        public static void outputRules() throws Exception {
            seed("plateCopper", item(10, 1), item(15, 1), item(16, 1));
            seed("plateDoubleCopper", item(11, 1));
            seed("plateDenseCopper", item(12, 1));
            seed("gearGtCopper", item(13, 1));
            seed("gearGtSmallCopper", item(14, 1));
            ItemStack template = template();
            for (String matcher : Arrays.asList("plate*", "PLATE*", "plateDouble*", "plateDense*", "gearGt*", "gearGtSmall*")) {
                WildcardPatternEntry rule = output(matcher, 7);
                ItemStack ordinary = createReadOnly(rule, "Copper", template);
                Result result = expand(template, 1, matcher, 7, Collections.emptyList());
                assertEquals(1, result.patterns.size());
                assertEquals(ordinary.writeToNBT(new NBTTagCompound()), result.patterns.get(0).outputStack.writeToNBT(new NBTTagCompound()));
            }
            WildcardPatternConfig.setPreferredOreStack(template, "plateCopper", item(16, 1));
            Result preferred = expand(template, 1, "plate*", 3, Collections.emptyList(),
                materials(new MaterialFluid("copper", copper), new MaterialFluid("Copper", copper)));
            assertEquals(1, preferred.patterns.size());
            assertEquals("Copper", preferred.patterns.get(0).materialName);
            assertEquals(16, preferred.patterns.get(0).outputStack.getItemDamage());
            assertEquals(3, preferred.outputOptions.get("Copper").size());
            assertFalse(OreDictionary.doesOreNameExist("platecopper"));
        }

        public static void crossFluidCasePreferences() throws Exception {
            seed("plateCopper", item(10, 1), item(15, 1), item(16, 1));
            ItemStack template = template();
            WildcardPatternConfig.setPreferredOreStack(template, "plateCopper", item(16, 1));
            Fluid otherCopper = fluid("molten.aliascopper");
            List<MaterialFluid> bindings = Arrays.asList(new MaterialFluid("Copper", copper),
                new MaterialFluid("copper", otherCopper));
            for (int order = 0; order < 2; order++) {
                MoltenMaterialSupport.Snapshot snapshot = new MoltenMaterialSupport.Snapshot(bindings, Collections.emptyList());
                assertEquals(2, snapshot.candidates.size());
                assertEquals(Collections.singleton("Copper"), snapshot.getMaterialNames(otherCopper));
                Result result = expand(template, 257, "plate*", 3, Collections.emptyList(), snapshot);
                assertEquals(2, result.patterns.size(), "distinct fluid inputs must both remain generated");
                for (GeneratedPattern pattern : result.patterns) {
                    assertEquals("Copper", pattern.materialName);
                    assertEquals(16, pattern.outputStack.getItemDamage(), "each binding must use the real plateCopper preference");
                    assertEquals(3, pattern.outputStack.stackSize);
                    assertEquals(257, FixedFluidSupport.getFluid(pattern.inputStack).amount);
                }
                assertEquals(Arrays.asList(copper, otherCopper).stream().collect(Collectors.toSet()),
                    result.patterns.stream().map(pattern -> FixedFluidSupport.getFluid(pattern.inputStack).getFluid()).collect(Collectors.toSet()));
                assertEquals(Collections.singleton("Copper"), result.outputOptions.keySet());
                assertEquals(3, result.outputOptions.get("Copper").size());
                Collections.reverse(bindings);
            }
            assertFalse(OreDictionary.doesOreNameExist("platecopper"));
        }

        public static void stableCandidates() throws Exception {
            Fluid otherCopper = fluid("molten.anothercopper");
            List<MaterialFluid> supplied = Arrays.asList(new MaterialFluid("copper", copper), new MaterialFluid("Copper", copper),
                new MaterialFluid("AnnealedCopper", copper), new MaterialFluid("Copper", otherCopper));
            MoltenMaterialSupport.Snapshot first = new MoltenMaterialSupport.Snapshot(supplied, Collections.emptyList());
            List<MaterialFluid> reversed = new ArrayList<>(supplied);
            Collections.reverse(reversed);
            MoltenMaterialSupport.Snapshot second = new MoltenMaterialSupport.Snapshot(reversed, Collections.emptyList());
            assertEquals(first.candidates.stream().map(value -> value.materialName + ":" + value.fluid.getName()).collect(Collectors.toList()),
                second.candidates.stream().map(value -> value.materialName + ":" + value.fluid.getName()).collect(Collectors.toList()));
            assertEquals(3, first.candidates.size());
            assertThrows(UnsupportedOperationException.class, () -> first.candidates.add(new MaterialFluid("Other", copper)));
            seed("ingotCopper", item(1, 1));
            seed("ingotAnnealedCopper", item(1, 1));
            Result generated = expand(template(), 144, "ingot*", 1, Collections.emptyList(), first);
            assertEquals(2, generated.patterns.size(), "shared fluid and identical outputs deduplicate, distinct fluids remain");
        }

        public static void fluidGuardsAndCopies() throws Exception {
            ItemStack variant = item(1, 1);
            variant.setTagCompound(new NBTTagCompound());
            variant.getTagCompound().setString("variant", "preserved");
            seed("ingotCopper", variant);
            ItemStack fixed = item(20, 5);
            fixed.setTagCompound(new NBTTagCompound());
            fixed.getTagCompound().setString("selector", "custom");
            Result result = expand(template(), 17, "ingot*", 19, Collections.singletonList(fixed));
            assertEquals(1, result.patterns.size());
            GeneratedPattern pattern = result.patterns.get(0);
            pattern.outputStack.getTagCompound().setString("variant", "edited copy");
            pattern.inputStacks.get(1).getTagCompound().setString("selector", "edited copy");
            assertEquals("preserved", variant.getTagCompound().getString("variant"));
            assertEquals("custom", fixed.getTagCompound().getString("selector"));
            assertTrue(expand(template(), Integer.MAX_VALUE, "ingot*", 1,
                Collections.singletonList(FixedFluidSupport.newDrop(new FluidStack(copper, 1)))).patterns.isEmpty());
            FluidStack tagged = new FluidStack(water, 1);
            tagged.tag = new NBTTagCompound();
            tagged.tag.setString("variant", "unsupported by AE");
            assertTrue(expand(template(), 144, "ingot*", 1, Collections.singletonList(FixedFluidSupport.newDrop(tagged))).patterns.isEmpty());
        }

        public static void encodingAndVersions() throws Exception {
            seed("ingotCopper", item(1, 1));
            ItemStack template = template();
            CompositeWildcardPatternState.setFixedInputs(template, Collections.singletonList(item(20, 1)));
            GeneratedPattern generated = expand(template, 257, "ingot*", 3, Collections.singletonList(item(20, 1))).patterns.get(0);
            ItemStack encoded = encode(template, generated);
            assertEquals(3, encoded.getTagCompound().getInteger("CompositeConfigVersion"));
            assertEquals(20, encoded.getTagCompound().getTagList("in", 10).getCompoundTagAt(0).getShort("Damage"));
            ICraftingPatternDetails details = CompositeWildcardPatternGenerator.createDetailForCurrentStack(encoded, null);
            assertNotNull(details);
            assertTrue(details.getAEInputs()[1] instanceof IAEFluidStack);
            assertEquals(257, details.getAEInputs()[1].getStackSize());
            for (int version : new int[] { 0, 1, 4 }) {
                ItemStack old = encoded.copy();
                if (version == 0) old.getTagCompound().removeTag("CompositeConfigVersion");
                else old.getTagCompound().setInteger("CompositeConfigVersion", version);
                NBTTagCompound before = (NBTTagCompound) old.getTagCompound().copy();
                assertNull(CompositeWildcardPatternGenerator.getRepresentativeInput(old));
                assertNull(CompositeWildcardPatternGenerator.getRepresentativeOutput(old));
                assertNull(CompositeWildcardPatternGenerator.getDisplayDetails(old, null));
                assertNull(CompositeWildcardPatternGenerator.getDetailsForItem(old, null));
                assertNull(CompositeWildcardPatternGenerator.createDetailForCurrentStack(old, null));
                assertTrue(CompositeWildcardPatternGenerator.generateAllDetails(old, null).isEmpty());
                assertEquals(before, old.getTagCompound());
            }
        }

        public static void materialRegistries() throws Exception {
            Materials.Copper.mStandardMoltenFluid = copper;
            assertTrue(MoltenMaterialSupport.isMolten(new FluidStack(copper, 144)));
            Fluid ordinaryNamedMolten = fluid("molten.unregisteredmaterial");
            assertFalse(MoltenMaterialSupport.isMolten(new FluidStack(ordinaryNamedMolten, 144)));
            Class<?> factoryClass = Class.forName("sun.reflect.ReflectionFactory");
            Object factory = factoryClass.getMethod("getReflectionFactory").invoke(null);
            Constructor<?> constructor = (Constructor<?>) factoryClass.getMethod("newConstructorForSerialization", Class.class, Constructor.class)
                .invoke(factory, Material.class, Object.class.getDeclaredConstructor());
            constructor.setAccessible(true);
            Material material = (Material) constructor.newInstance();
            Field name = Material.class.getDeclaredField("unlocalizedName");
            name.setAccessible(true);
            name.set(material, "FixtureGtPlusPlus");
            assertTrue(material.setFluid(ordinaryNamedMolten));
            Material.mMaterialMap.add(material);
            assertTrue(MoltenMaterialSupport.isMolten(new FluidStack(ordinaryNamedMolten, 144)));
            assertTrue(MoltenMaterialSupport.capture().getMaterialNames(ordinaryNamedMolten).contains("FixtureGtPlusPlus"));
            Material.mMaterialMap.remove(material);
            assertFalse(MoltenMaterialSupport.isMolten(new FluidStack(ordinaryNamedMolten, 144)));
            assertFalse(MoltenMaterialSupport.isMolten(new FluidStack(water, 144)));
        }

        public static void invalidMode() {
            ItemStack template = template();
            CompositeWildcardPatternState.setWildcardOutput(template, output("ingot*", 1));
            for (String matcher : Arrays.asList("", "*", "??", " * ? ")) {
                CompositeWildcardPatternState.setMoltenInput(template, CompositeMoltenInput.of(matcher, 144, "mB"));
                assertTrue(CompositeWildcardPatternGenerator.generatePreviewPatterns(template).isEmpty());
            }
            CompositeWildcardPatternState.setMoltenInput(template, CompositeMoltenInput.of("molten*", 0, "mB"));
            assertTrue(CompositeWildcardPatternGenerator.generatePreviewPatterns(template).isEmpty());
        }
    }
}
