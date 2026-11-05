package com.clfpwp.wildcardpattern.gui;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;
import com.clfpwp.wildcardpattern.compat.gtnl.GTNLPatternSlotState;
import com.clfpwp.wildcardpattern.crafting.CompositeRecipeExclusions;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator.GeneratedPattern;
import com.clfpwp.wildcardpattern.crafting.WildcardPatternGenerator;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;
import com.clfpwp.wildcardpattern.mixin.DualityInterfaceMixin;
import com.clfpwp.wildcardpattern.mixin.GTNLPatternSlotMixin;
import com.clfpwp.wildcardpattern.mixin.MTEHatchCraftingInputMEMixin;
import cpw.mods.fml.common.network.ByteBufUtils;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

class CompositeRecipeExclusionsTest {
    @Test void exactKeysKeepNbtHashCollisionsAndDifferentResultsSeparate() throws Exception { run("hashCollisions"); }
    @Test void keysUseActualInputOrderAndFullCountsInsteadOfUiHints() throws Exception { run("identity"); }
    @Test void exclusionEditsAndConfigMessagesCopyTheirDataAndUpgradeOnlyOnWrite() throws Exception { run("exclusionRoundTrip"); }
    @Test void malformedAndOversizedExclusionsAreRejectedAtomically() throws Exception { run("invalidData"); }
    @Test void gtCachedAndSavedActivePatternsCannotRestoreAnExcludedResult() throws Exception { run("gtGuard"); }
    @Test void gtnlAndAeRejectLegacyIdAliasesWithoutMutatingStoredInputs() throws Exception { run("gtnlAndAeGuard"); }
    @Test void storedKeysRemainDisplayableAndRecoverableWithoutCurrentExpansionOrRegistrations() throws Exception { run("displayStoredKeys"); }

    private static void run(String name) throws Exception { CompositeOreQueryTest.runProbe(Probe.class, name); }

    public static class Probe extends CompositeFixedFluidTest.Probe {
        public static void hashCollisions() throws Exception {
            ItemStack first = ingredient(1, 0);
            ItemStack second = ingredient(1, 0);
            first.setTagCompound(new NBTTagCompound()); first.getTagCompound().setString("marker", "Aa");
            second.setTagCompound(new NBTTagCompound()); second.getTagCompound().setString("marker", "BB");
            assertEquals(first.getTagCompound().hashCode(), second.getTagCompound().hashCode());
            ItemStack output = ingredient(1, 1);
            ItemStack encodedFirst = encode(template(), Collections.singletonList(first), output);
            ItemStack encodedSecond = encode(template(), Collections.singletonList(second), output);
            assertEquals(WildcardPatternGenerator.getGeneratedPatternId(encodedFirst), WildcardPatternGenerator.getGeneratedPatternId(encodedSecond),
                "Exercise the real existing ID collision, not just two unrelated string hashes");
            NBTTagCompound firstKey = CompositeRecipeExclusions.keyForEncoded(encodedFirst);
            NBTTagCompound secondKey = CompositeRecipeExclusions.keyForEncoded(encodedSecond);
            assertNotEquals(firstKey, secondKey);
            ItemStack template = template();
            CompositeRecipeExclusions.set(template, Collections.singletonList(firstKey));
            assertTrue(CompositeRecipeExclusions.isExcluded(template, encodedFirst));
            assertFalse(CompositeRecipeExclusions.isExcluded(template, encodedSecond));
            List<GeneratedPattern> results = Arrays.asList(generated(Collections.singletonList(first), output),
                generated(Collections.singletonList(second), output));
            assertEquals(Collections.singletonList(results.get(1)), CompositeRecipeExclusions.filter(template, results));
            assertFalse(CompositeRecipeExclusions.exactMatches(encodedFirst, encodedSecond));
            assertFalse(CompositeRecipeExclusions.isExcluded(template,
                encode(template(), Collections.singletonList(first), ingredient(1, 2))), "The output belongs to the exact key");
        }

        public static void identity() throws Exception {
            ItemStack wildcard = FixedFluidSupport.newDrop(new FluidStack(FluidRegistry.getFluid("wildcard_test_water"), 144));
            ItemStack fixed = ingredient(257, 7);
            fixed.setTagCompound(new NBTTagCompound()); fixed.getTagCompound().setString("a", "own NBT");
            List<ItemStack> previewOrder = Arrays.asList(wildcard, fixed);
            NBTTagCompound expected = CompositeRecipeExclusions.keyFor(previewOrder, ingredient(128, 3));
            ItemStack encoded = encode(template(), previewOrder, ingredient(128, 3));
            assertEquals(expected, CompositeRecipeExclusions.keyForEncoded(encoded));
            NBTTagList keys = expected.getTagList("Inputs", 10);
            assertEquals("item", keys.getCompoundTagAt(0).getString("Kind"));
            assertEquals(257, keys.getCompoundTagAt(0).getLong("Amount"));
            assertEquals("fluid", keys.getCompoundTagAt(1).getString("Kind"));
            encoded.getTagCompound().setString("display", "renamed template");
            encoded.getTagCompound().setString("WildcardSelectedMaterial", "different alias");
            encoded.getTagCompound().setString("Unit", "B");
            NBTTagList inputs = encoded.getTagCompound().getTagList("in", 10);
            inputs.getCompoundTagAt(0).setByte("Count", (byte) 1);
            encoded.getTagCompound().getTagList("out", 10).getCompoundTagAt(0).setByte("Count", (byte) -128);
            assertEquals(expected, CompositeRecipeExclusions.keyForEncoded(encoded), "Full long Cnt overrides the truncated Count byte");
            inputs.getCompoundTagAt(0).setInteger("Cnt", 257);
            assertNull(CompositeRecipeExclusions.keyForEncoded(encoded), "A malformed Cnt cannot fall back to Count");
            ItemStack plain = encode(template(), Collections.singletonList(ingredient(1, 0)), ingredient(1, 0));
            NBTTagCompound ordered = CompositeRecipeExclusions.keyForEncoded(plain);
            NBTTagCompound tag = new NBTTagCompound(); tag.setString("z", "z"); tag.setString("a", "a");
            ItemStack left = ingredient(1, 0); left.setTagCompound(tag);
            NBTTagCompound reversed = new NBTTagCompound(); reversed.setString("a", "a"); reversed.setString("z", "z");
            ItemStack right = ingredient(1, 0); right.setTagCompound(reversed);
            assertEquals(CompositeRecipeExclusions.keyFor(Collections.singletonList(left), ingredient(1, 0)),
                CompositeRecipeExclusions.keyFor(Collections.singletonList(right), ingredient(1, 0)), "Compound key order is irrelevant");
            assertNotNull(ordered);
        }

        public static void exclusionRoundTrip() throws Exception {
            ItemStack held = template();
            held.getTagCompound().setInteger("CompositeConfigVersion", 2);
            NBTTagCompound before = (NBTTagCompound) held.getTagCompound().copy();
            assertTrue(CompositeRecipeExclusions.read(held).isEmpty());
            assertEquals(before, held.getTagCompound(), "Read must not upgrade format 2");
            NBTTagCompound key = CompositeRecipeExclusions.keyFor(Collections.singletonList(ingredient(256, 2)), ingredient(1, 3));
            CompositeRecipeExclusions.set(held, Collections.singletonList(key));
            assertEquals(3, held.getTagCompound().getInteger("CompositeConfigVersion"));
            key.getCompoundTag("Output").setLong("Amount", 99);
            List<NBTTagCompound> saved = CompositeRecipeExclusions.read(held);
            assertEquals(1, saved.get(0).getCompoundTag("Output").getLong("Amount"));
            saved.get(0).getCompoundTag("Output").setLong("Amount", 98);
            ByteBuf buffer = Unpooled.buffer();
            try {
                ByteBufUtils.writeTag(buffer, CompositeWildcardPatternState.exportConfig(held));
                ItemStack restored = template();
                CompositeWildcardPatternState.applyConfig(restored, ByteBufUtils.readTag(buffer));
                assertEquals(CompositeRecipeExclusions.read(held), CompositeRecipeExclusions.read(restored));
                assertEquals(1, CompositeRecipeExclusions.read(restored).get(0).getCompoundTag("Output").getLong("Amount"));
                CompositeRecipeExclusions.set(restored, Collections.emptyList());
                assertFalse(restored.getTagCompound().hasKey(CompositeRecipeExclusions.KEY));
                assertEquals(3, restored.getTagCompound().getInteger("CompositeConfigVersion"));
                assertEquals(1, CompositeRecipeExclusions.read(held).size());
            } finally { buffer.release(); }
        }

        public static void invalidData() throws Exception {
            ItemStack held = template();
            NBTTagCompound before = (NBTTagCompound) held.getTagCompound().copy();
            NBTTagCompound key = CompositeRecipeExclusions.keyFor(Collections.singletonList(ingredient(1, 0)), ingredient(1, 1));
            List<NBTTagCompound> excessive = new ArrayList<>();
            for (int i = 0; i <= CompositeRecipeExclusions.MAX_ENTRIES; i++) excessive.add(key);
            assertThrows(IllegalArgumentException.class, () -> CompositeRecipeExclusions.set(held, excessive));
            assertEquals(before, held.getTagCompound());
            NBTTagCompound invalid = (NBTTagCompound) key.copy();
            invalid.getCompoundTag("Output").setInteger("Amount", 1);
            assertThrows(IllegalArgumentException.class, () -> CompositeRecipeExclusions.set(held, Collections.singletonList(invalid)));
            assertEquals(before, held.getTagCompound());
            byte[] noisy = new byte[64 * 1024]; new Random(4781821).nextBytes(noisy);
            NBTTagCompound huge = (NBTTagCompound) key.copy();
            NBTTagCompound own = new NBTTagCompound(); own.setByteArray("payload", noisy);
            huge.getCompoundTag("Output").setTag("Tag", own);
            assertThrows(IllegalArgumentException.class, () -> CompositeRecipeExclusions.set(held, Collections.singletonList(huge)));
            assertEquals(before, held.getTagCompound());
            CompositeRecipeExclusions.set(held, Collections.singletonList(key));
            NBTTagCompound configuration = CompositeWildcardPatternState.exportConfig(held);
            configuration.getCompoundTag(CompositeRecipeExclusions.KEY).setString("Version", "1");
            assertFalse(CompositeRecipeExclusions.validConfiguration(configuration));
            held.setTagCompound(configuration);
            assertFalse(CompositeWildcardPatternState.isCurrentConfiguration(held));
        }

        public static void displayStoredKeys() throws Exception {
            ItemStack wildcard = FixedFluidSupport.newDrop(new FluidStack(FluidRegistry.getFluid("wildcard_test_water"), 144));
            ItemStack fixed = ingredient(257, 7);
            fixed.setTagCompound(new NBTTagCompound()); fixed.getTagCompound().setString("marker", "preserved");
            ItemStack output = FixedFluidSupport.newDrop(new FluidStack(FluidRegistry.getFluid("wildcard_test_acid"), 288));
            NBTTagCompound key = CompositeRecipeExclusions.keyFor(Arrays.asList(wildcard, fixed), output);
            NBTTagCompound original = (NBTTagCompound) key.copy();
            java.util.Set<String> ores = new HashSet<>(Arrays.asList(net.minecraftforge.oredict.OreDictionary.getOreNames()));
            java.util.Set<String> fluids = new HashSet<>(FluidRegistry.getRegisteredFluids().keySet());
            GeneratedPattern display = CompositeRecipeExclusions.patternForKey(key);
            assertNotNull(display);
            assertEquals("", display.materialName, "A display decode must not invent or resolve material aliases");
            assertTrue(FixedFluidSupport.isFluid(display.inputStacks.get(0)), "Restore preview order, with wildcard before fixed inputs");
            assertEquals(144, FixedFluidSupport.getFluid(display.inputStacks.get(0)).amount);
            assertEquals(257, display.inputStacks.get(1).stackSize);
            assertEquals(7, display.inputStacks.get(1).getItemDamage());
            assertEquals("preserved", display.inputStacks.get(1).getTagCompound().getString("marker"));
            assertEquals(288, FixedFluidSupport.getFluid(display.outputStack).amount);
            assertEquals(key, CompositeRecipeExclusions.keyFor(display));
            display.inputStacks.get(1).getTagCompound().setString("marker", "changed");
            assertEquals(original, key, "Display editing cannot change the stored exclusion key");

            ItemStack held = template();
            NBTTagCompound missingItem = (NBTTagCompound) key.copy();
            missingItem.getTagList("Inputs", 10).getCompoundTagAt(0).setString("Name", "missing_mod:removed_item");
            NBTTagCompound missingFluid = (NBTTagCompound) key.copy();
            missingFluid.getTagList("Inputs", 10).getCompoundTagAt(1).setString("Name", "missing_removed_fluid");
            assertNull(CompositeRecipeExclusions.patternForKey(missingItem));
            assertNull(CompositeRecipeExclusions.patternForKey(missingFluid));
            CompositeRecipeExclusions.set(held, Arrays.asList(missingItem, missingFluid));
            assertEquals(Arrays.asList(missingItem, missingFluid), CompositeRecipeExclusions.read(held),
                "Unavailable entries must survive until the user explicitly restores them");
            NBTTagCompound invalid = (NBTTagCompound) key.copy(); invalid.getCompoundTag("Output").setLong("Amount", 0);
            assertNull(CompositeRecipeExclusions.patternForKey(invalid));
            assertEquals(ores, new HashSet<>(Arrays.asList(net.minecraftforge.oredict.OreDictionary.getOreNames())));
            assertEquals(fluids, new HashSet<>(FluidRegistry.getRegisteredFluids().keySet()));
        }

        public static void gtGuard() throws Exception {
            ItemStack current = template();
            ItemStack excluded = encode(template(), Collections.singletonList(ingredient(144, 0)), ingredient(1, 1));
            CompositeRecipeExclusions.set(current, Collections.singletonList(CompositeRecipeExclusions.keyForEncoded(excluded)));
            List<ItemStack> items = new ArrayList<>(Collections.singletonList(ingredient(144, 0)));
            List<FluidStack> fluids = new ArrayList<>();
            Class<?> slotType = Class.forName(MTEHatchCraftingInputMEMixin.class.getName() + "$WildcardPatternSlot");
            Object slot = allocate(slotType);
            set(slot, slotType.getSuperclass(), "pattern", current);
            set(slot, slotType.getSuperclass(), "itemInventory", items);
            set(slot, slotType.getSuperclass(), "fluidInventory", fluids);
            set(slot, slotType, "activePatternDetails", detail(excluded));
            set(slot, slotType, "activePatternStack", excluded.copy());
            set(slot, slotType, "activeGeneratedPatternId", WildcardPatternGenerator.getGeneratedPatternId(excluded));
            set(slot, slotType, "cachedSignature", "old-cache");
            set(slot, slotType, "cachedExpandedDetails", Collections.singletonList(detail(excluded)));
            NBTTagCompound inventoryBefore = items.get(0).writeToNBT(new NBTTagCompound());
            assertEquals(false, invoke(slot, "canAcceptPattern", new Class<?>[] { ICraftingPatternDetails.class }, detail(excluded)));
            assertNull(invoke(slot, "getPatternDetails", new Class<?>[0]));
            assertNull(invoke(slot, "createDetailsFromPattern", new Class<?>[] { ItemStack.class }, excluded));
            assertEquals(inventoryBefore, items.get(0).writeToNBT(new NBTTagCompound()));
            assertTrue(fluids.isEmpty());
            Object restored = allocate(slotType);
            set(restored, slotType.getSuperclass(), "pattern", current);
            set(restored, slotType.getSuperclass(), "itemInventory", items);
            set(restored, slotType.getSuperclass(), "fluidInventory", fluids);
            NBTTagCompound saved = new NBTTagCompound();
            saved.setTag("WildcardActivePattern", excluded.writeToNBT(new NBTTagCompound()));
            saved.setString("WildcardActivePatternId", WildcardPatternGenerator.getGeneratedPatternId(excluded));
            invoke(restored, "restoreActivePatternDetails", new Class<?>[] { NBTTagCompound.class, List.class },
                saved, Collections.singletonList(detail(excluded)));
            assertNull(invoke(restored, "getPatternDetails", new Class<?>[0]));
            assertEquals(inventoryBefore, items.get(0).writeToNBT(new NBTTagCompound()));
        }

        public static void gtnlAndAeGuard() throws Exception {
            ItemStack first = ingredient(1, 0); first.setTagCompound(new NBTTagCompound()); first.getTagCompound().setString("n", "Aa");
            ItemStack second = ingredient(1, 0); second.setTagCompound(new NBTTagCompound()); second.getTagCompound().setString("n", "BB");
            ItemStack excluded = encode(template(), Collections.singletonList(first), ingredient(1, 1));
            ItemStack allowed = encode(template(), Collections.singletonList(second), ingredient(1, 1));
            assertEquals(WildcardPatternGenerator.getGeneratedPatternId(excluded), WildcardPatternGenerator.getGeneratedPatternId(allowed));
            ItemStack current = template();
            CompositeRecipeExclusions.set(current, Collections.singletonList(CompositeRecipeExclusions.keyForEncoded(excluded)));
            ICraftingPatternDetails excludedDetail = detail(excluded), allowedDetail = detail(allowed);
            CompositeFluidDispatchGuardTest.GTNLSlotHarness gtnl = new CompositeFluidDispatchGuardTest.GTNLSlotHarness();
            gtnl.pattern = current;
            gtnl.patternDetails = excludedDetail;
            gtnl.itemInventory = new ArrayList<>(Collections.singletonList(first.copy()));
            gtnl.fluidInventory = new ArrayList<>();
            GTNLPatternSlotState<ICraftingPatternDetails> state = new GTNLPatternSlotState<>(excludedDetail,
                value -> WildcardPatternGenerator.getGeneratedPatternId(value.getPattern()));
            state.replaceExpandedDetails(Collections.singletonList(allowedDetail));
            set(gtnl, GTNLPatternSlotMixin.class, "wildcardpattern$state", state);
            set(gtnl, GTNLPatternSlotMixin.class, "wildcardpattern$allowedKeys",
                new HashSet<>(Collections.singletonList(CompositeRecipeExclusions.keyForEncoded(allowed))));
            assertFalse(gtnl.wildcardpattern$owns(excludedDetail, null));
            assertNull(gtnl.wildcardpattern$beginActivation(excludedDetail));
            assertTrue(gtnl.wildcardpattern$owns(allowedDetail, null));
            set(gtnl, GTNLPatternSlotMixin.class, "wildcardpattern$activeRecipeKey", CompositeRecipeExclusions.keyForEncoded(excluded));
            CallbackInfoReturnable<ICraftingPatternDetails> callback = new CallbackInfoReturnable<>("getPatternDetails", true);
            Method reset = GTNLPatternSlotMixin.class.getDeclaredMethod("wildcardpattern$resetDetailWhenEmpty", CallbackInfoReturnable.class);
            reset.setAccessible(true); reset.invoke(gtnl, callback);
            assertTrue(callback.isCancelled()); assertNull(callback.getReturnValue());
            assertEquals(first.writeToNBT(new NBTTagCompound()), gtnl.itemInventory.get(0).writeToNBT(new NBTTagCompound()));

            AeHarness ae = new AeHarness();
            ae.craftingList = new ArrayList<>(Collections.singletonList(allowedDetail));
            Method rebuild = DualityInterfaceMixin.class.getDeclaredMethod("wildcardpattern$rebuildExactRegistration", CallbackInfo.class);
            rebuild.setAccessible(true); rebuild.invoke(ae, new CallbackInfo("updateCraftingList", false));
            Method guard = DualityInterfaceMixin.class.getDeclaredMethod("wildcardpattern$guardExactCompositeRequest",
                ICraftingPatternDetails.class, net.minecraft.inventory.InventoryCrafting.class, CallbackInfoReturnable.class);
            guard.setAccessible(true);
            CallbackInfoReturnable<Boolean> denied = new CallbackInfoReturnable<>("pushPattern", true);
            guard.invoke(ae, excludedDetail, null, denied);
            assertTrue(denied.isCancelled()); assertEquals(false, denied.getReturnValue());
            CallbackInfoReturnable<Boolean> accepted = new CallbackInfoReturnable<>("pushPattern", true);
            guard.invoke(ae, allowedDetail, null, accepted);
            assertFalse(accepted.isCancelled());
        }

        private static ItemStack ingredient(int amount, int damage) { return new ItemStack(Item.getItemById(31001), amount, damage); }
        private static ItemStack template() {
            ItemStack pattern = ingredient(1, 0);
            CompositeWildcardPatternState.resetConfiguration(pattern);
            pattern.getTagCompound().setBoolean("CompositeWildcardPattern", true);
            return pattern;
        }
        private static GeneratedPattern generated(List<ItemStack> inputs, ItemStack output) throws Exception {
            Constructor<GeneratedPattern> constructor = GeneratedPattern.class.getDeclaredConstructor(String.class, List.class, ItemStack.class);
            constructor.setAccessible(true); return constructor.newInstance("Copper", inputs, output);
        }
        private static ItemStack encode(ItemStack template, List<ItemStack> inputs, ItemStack output) throws Exception {
            Method method = CompositeWildcardPatternGenerator.class.getDeclaredMethod("createPatternStack", ItemStack.class, String.class, List.class, ItemStack.class);
            method.setAccessible(true); return (ItemStack) method.invoke(null, template, "Copper", inputs, output);
        }
        private static ICraftingPatternDetails detail(ItemStack pattern) {
            return (ICraftingPatternDetails) Proxy.newProxyInstance(Probe.class.getClassLoader(), new Class<?>[] { ICraftingPatternDetails.class },
                (proxy, method, args) -> {
                    if (method.getName().equals("getPattern")) return pattern;
                    if (method.getName().equals("hashCode")) return WildcardPatternGenerator.getGeneratedPatternId(pattern).hashCode();
                    if (method.getName().equals("equals")) return args[0] instanceof ICraftingPatternDetails
                        && WildcardPatternGenerator.getGeneratedPatternId(pattern).equals(WildcardPatternGenerator.getGeneratedPatternId(((ICraftingPatternDetails) args[0]).getPattern()));
                    if (method.getReturnType() == boolean.class) return false;
                    if (method.getReturnType() == int.class) return 0;
                    return null;
                });
        }
        private static Object allocate(Class<?> type) throws Exception {
            Class<?> unsafe = Class.forName("sun.misc.Unsafe"); Field singleton = unsafe.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
            return unsafe.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), type);
        }
        private static void set(Object target, Class<?> type, String name, Object value) throws Exception {
            Field field = type.getDeclaredField(name); field.setAccessible(true); field.set(target, value);
        }
        private static Object invoke(Object target, String name, Class<?>[] signature, Object... arguments) throws Exception {
            Method method = target.getClass().getDeclaredMethod(name, signature); method.setAccessible(true); return method.invoke(target, arguments);
        }
    }

    public static class AeHarness extends DualityInterfaceMixin {
        @Override protected int getPriority() { return 0; }
    }
}
