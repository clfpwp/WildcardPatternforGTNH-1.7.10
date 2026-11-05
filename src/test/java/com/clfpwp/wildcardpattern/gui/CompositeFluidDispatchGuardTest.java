package com.clfpwp.wildcardpattern.gui;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import appeng.api.storage.data.IAEStack;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.container.ContainerNull;
import appeng.util.inv.MEInventoryCrafting;
import appeng.util.item.AEFluidStack;
import com.glodblock.github.common.item.ItemFluidPacket;
import com.clfpwp.wildcardpattern.mixin.GTNLSuperCraftingInputHatchMEMixin;
import com.clfpwp.wildcardpattern.mixin.MTEHatchCraftingInputMEMixin;
import com.clfpwp.wildcardpattern.mixin.GTNLPatternSlotMixin;
import com.clfpwp.wildcardpattern.compat.gtnl.GTNLPatternSlotState;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;
import com.clfpwp.wildcardpattern.crafting.CompositeRecipeExclusions;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

class CompositeFluidDispatchGuardTest {

    @Test
    void bothHatchesRejectNativeFluidsAndPacketsOnlyWhenFluidSupportIsDisabled() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "guards");
    }

    @Test
    void obsoleteCompositeRecoveryAndCachedDetailsCannotProcessOrConsumeBufferedInputs() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "obsoleteRecovery");
    }

    public static class Probe extends CompositeFixedFluidTest.Probe {

        public static void obsoleteRecovery() throws Exception {
            ItemStack oldPattern = new ItemStack(Item.getItemById(31001));
            NBTTagCompound oldTag = new NBTTagCompound();
            oldTag.setBoolean("CompositeWildcardPattern", true);
            oldTag.setString("WildcardGeneratedPatternId", "obsolete-generated-id");
            oldPattern.setTagCompound(oldTag);
            NBTTagCompound originalTag = (NBTTagCompound) oldTag.copy();
            ICraftingPatternDetails oldDetails = detail(oldPattern);
            ItemStack storedItem = new ItemStack(Item.getItemById(31001), 7);
            FluidStack storedFluid = new FluidStack(FluidRegistry.getFluid("wildcard_test_water"), 288);
            List<ItemStack> items = new ArrayList<>(Collections.singletonList(storedItem));
            List<FluidStack> fluids = new ArrayList<>(Collections.singletonList(storedFluid));

            GTNLSlotHarness gtnl = new GTNLSlotHarness();
            gtnl.pattern = oldPattern;
            gtnl.patternDetails = oldDetails;
            gtnl.itemInventory = items;
            gtnl.fluidInventory = fluids;
            GTNLPatternSlotState<ICraftingPatternDetails> cached = new GTNLPatternSlotState<>(oldDetails,
                value -> value.getPattern().getTagCompound().getString("WildcardGeneratedPatternId"));
            cached.replaceExpandedDetails(Collections.singletonList(oldDetails));
            assertTrue(cached.activate(oldDetails, false));
            setField(gtnl, GTNLPatternSlotMixin.class, "wildcardpattern$state", cached);
            setField(gtnl, GTNLPatternSlotMixin.class, "wildcardpattern$representative", oldDetails);
            assertTrue(gtnl.wildcardpattern$getRegistrationDetails(null).isEmpty());
            assertTrue(cached.getExpandedDetails().isEmpty());
            assertFalse(gtnl.wildcardpattern$owns(oldDetails, null));
            assertNull(gtnl.wildcardpattern$beginActivation(oldDetails));
            assertFalse(gtnl.wildcardpattern$insert(new InventoryCrafting(new ContainerNull(), 1, 1)));
            assertFalse(gtnl.inserted);
            CallbackInfoReturnable<ICraftingPatternDetails> callback = new CallbackInfoReturnable<>("getPatternDetails", true);
            Method hook = GTNLPatternSlotMixin.class.getDeclaredMethod("wildcardpattern$resetDetailWhenEmpty",
                CallbackInfoReturnable.class);
            hook.setAccessible(true);
            hook.invoke(gtnl, callback);
            assertTrue(callback.isCancelled());
            assertNull(callback.getReturnValue());

            // Allocate the real GT slot subclass without starting a GT machine/world. Its guards
            // must reject the old template before any world or recipe reconstruction is needed.
            Class<?> slotClass = Class.forName(MTEHatchCraftingInputMEMixin.class.getName() + "$WildcardPatternSlot");
            Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
            Field singleton = unsafeClass.getDeclaredField("theUnsafe");
            singleton.setAccessible(true);
            Object gtSlot = unsafeClass.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), slotClass);
            setField(gtSlot, slotClass.getSuperclass(), "pattern", oldPattern);
            setField(gtSlot, slotClass.getSuperclass(), "itemInventory", items);
            setField(gtSlot, slotClass.getSuperclass(), "fluidInventory", fluids);
            setField(gtSlot, slotClass, "activePatternDetails", oldDetails);
            setField(gtSlot, slotClass, "activePatternStack", oldPattern.copy());
            setField(gtSlot, slotClass, "activeGeneratedPatternId", "obsolete-generated-id");
            setField(gtSlot, slotClass, "cachedSignature", "old-cache");
            setField(gtSlot, slotClass, "cachedExpandedDetails", Collections.singletonList(oldDetails));
            Method getDetail = slotClass.getDeclaredMethod("getPatternDetails");
            getDetail.setAccessible(true);
            assertNull(getDetail.invoke(gtSlot));
            Method accept = slotClass.getDeclaredMethod("canAcceptPattern", ICraftingPatternDetails.class);
            accept.setAccessible(true);
            assertEquals(false, accept.invoke(gtSlot, oldDetails));
            Method recover = slotClass.getDeclaredMethod("createDetailsFromPattern", ItemStack.class);
            recover.setAccessible(true);
            assertNull(recover.invoke(gtSlot, oldPattern));

            ItemStack current = oldPattern.copy();
            CompositeWildcardPatternState.resetConfiguration(current);
            setField(gtSlot, slotClass.getSuperclass(), "pattern", current);
            setField(gtSlot, slotClass, "activePatternDetails", null);
            setField(gtSlot, slotClass, "activePatternStack", null);
            setField(gtSlot, slotClass, "activeGeneratedPatternId", "");
            NBTTagCompound saved = new NBTTagCompound();
            saved.setTag("WildcardActivePattern", oldPattern.writeToNBT(new NBTTagCompound()));
            saved.setString("WildcardActivePatternId", "obsolete-generated-id");
            Method restore = slotClass.getDeclaredMethod("restoreActivePatternDetails", NBTTagCompound.class, List.class);
            restore.setAccessible(true);
            restore.invoke(gtSlot, saved, Collections.emptyList());
            assertNull(getDetail.invoke(gtSlot));
            assertEquals(false, accept.invoke(gtSlot, detail(current)));
            Method write = slotClass.getDeclaredMethod("writeToNBT", NBTTagCompound.class);
            write.setAccessible(true);
            NBTTagCompound written = (NBTTagCompound) write.invoke(gtSlot, new NBTTagCompound());
            assertNull(getDetail.invoke(gtSlot));
            assertEquals(false, accept.invoke(gtSlot, detail(current)));
            assertEquals("obsolete-generated-id", written.getString("WildcardActivePatternId"));
            ItemStack savedActive = ItemStack.loadItemStackFromNBT(written.getCompoundTag("WildcardActivePattern"));
            assertNotNull(savedActive);
            assertFalse(CompositeWildcardPatternState.isCurrentConfiguration(savedActive));
            assertEquals(1, written.getTagList("inventory", 10).tagCount());
            assertEquals(1, written.getTagList("fluidInventory", 10).tagCount());

            ItemStack idlessOldPattern = oldPattern.copy();
            idlessOldPattern.getTagCompound().removeTag("WildcardGeneratedPatternId");
            NBTTagCompound idlessSaved = new NBTTagCompound();
            idlessSaved.setTag("WildcardActivePattern", idlessOldPattern.writeToNBT(new NBTTagCompound()));
            setField(gtSlot, slotClass, "activePatternDetails", null);
            setField(gtSlot, slotClass, "activePatternStack", null);
            setField(gtSlot, slotClass, "activeGeneratedPatternId", "");
            restore.invoke(gtSlot, idlessSaved, Collections.emptyList());
            NBTTagCompound idlessWritten = (NBTTagCompound) write.invoke(gtSlot, new NBTTagCompound());
            assertTrue(idlessWritten.hasKey("WildcardActivePattern", 10));
            assertFalse(idlessWritten.hasKey("WildcardActivePatternId"));
            assertNull(getDetail.invoke(gtSlot));
            Object reloadedGtSlot = unsafeClass.getMethod("allocateInstance", Class.class)
                .invoke(singleton.get(null), slotClass);
            List<ItemStack> reloadedItems = new ArrayList<>(Collections.singletonList(
                ItemStack.loadItemStackFromNBT(idlessWritten.getTagList("inventory", 10).getCompoundTagAt(0))));
            List<FluidStack> reloadedFluids = new ArrayList<>(Collections.singletonList(
                FluidStack.loadFluidStackFromNBT(idlessWritten.getTagList("fluidInventory", 10).getCompoundTagAt(0))));
            setField(reloadedGtSlot, slotClass.getSuperclass(), "pattern", current.copy());
            setField(reloadedGtSlot, slotClass.getSuperclass(), "itemInventory", reloadedItems);
            setField(reloadedGtSlot, slotClass.getSuperclass(), "fluidInventory", reloadedFluids);
            setField(reloadedGtSlot, slotClass, "activeGeneratedPatternId", "");
            setField(reloadedGtSlot, slotClass, "cachedExpandedDetails", Collections.emptyList());
            restore.invoke(reloadedGtSlot, idlessWritten, Collections.emptyList());
            assertNull(getDetail.invoke(reloadedGtSlot));
            assertEquals(false, accept.invoke(reloadedGtSlot, detail(current)));
            assertEquals(7, reloadedItems.get(0).stackSize);
            assertEquals(288, reloadedFluids.get(0).amount);

            // Saving GTNL may happen before any registration/getPatternDetails hook. It must
            // invalidate the old cached active ID, without changing serialized inventory data.
            GTNLPatternSlotState<ICraftingPatternDetails> saveCache = new GTNLPatternSlotState<>(oldDetails,
                value -> value.getPattern().getTagCompound().getString("WildcardGeneratedPatternId"));
            saveCache.replaceExpandedDetails(Collections.singletonList(oldDetails));
            assertTrue(saveCache.activate(oldDetails, false));
            setField(gtnl, GTNLPatternSlotMixin.class, "wildcardpattern$state", saveCache);
            setField(gtnl, GTNLPatternSlotMixin.class, "wildcardpattern$representative", oldDetails);
            gtnl.patternDetails = oldDetails;
            NBTTagCompound gtnlWritten = (NBTTagCompound) written.copy();
            CallbackInfoReturnable<NBTTagCompound> saveCallback =
                new CallbackInfoReturnable<>("writeToNBT", true, gtnlWritten);
            Method saveHook = GTNLPatternSlotMixin.class.getDeclaredMethod("wildcardpattern$saveActiveId",
                NBTTagCompound.class, CallbackInfoReturnable.class);
            saveHook.setAccessible(true);
            saveHook.invoke(gtnl, gtnlWritten, saveCallback);
            assertFalse(gtnlWritten.hasKey("WildcardActivePatternId"));
            assertTrue(gtnlWritten.getBoolean("WildcardCompositeActiveBlocked"));
            assertEquals(written.getTag("inventory"), gtnlWritten.getTag("inventory"));
            assertEquals(written.getTag("fluidInventory"), gtnlWritten.getTag("fluidInventory"));
            assertNull(gtnl.patternDetails);
            assertFalse(gtnl.wildcardpattern$owns(oldDetails, null));

            GTNLSlotHarness reloadedGtnl = new GTNLSlotHarness();
            reloadedGtnl.pattern = current.copy();
            reloadedGtnl.patternDetails = detail(current);
            reloadedGtnl.itemInventory = new ArrayList<>(Collections.singletonList(storedItem.copy()));
            reloadedGtnl.fluidInventory = new ArrayList<>(Collections.singletonList(storedFluid.copy()));
            Method initialize = GTNLPatternSlotMixin.class.getDeclaredMethod("wildcardpattern$initialize",
                ItemStack.class, NBTTagCompound.class, IMetaTileEntity.class, int.class, CallbackInfo.class);
            initialize.setAccessible(true);
            initialize.invoke(reloadedGtnl, reloadedGtnl.pattern, gtnlWritten, null, 0, new CallbackInfo("init", false));
            assertNull(reloadedGtnl.patternDetails);
            assertTrue(reloadedGtnl.wildcardpattern$getRegistrationDetails(null).isEmpty());
            assertNull(reloadedGtnl.wildcardpattern$beginActivation(detail(current)));
            assertFalse(reloadedGtnl.wildcardpattern$insert(new InventoryCrafting(new ContainerNull(), 1, 1)));
            assertEquals(7, reloadedGtnl.itemInventory.get(0).stackSize);
            assertEquals(288, reloadedGtnl.fluidInventory.get(0).amount);

            assertSame(storedItem, items.get(0));
            assertEquals(7, storedItem.stackSize);
            assertSame(storedFluid, fluids.get(0));
            assertEquals(288, storedFluid.amount);
            assertEquals(originalTag, oldPattern.getTagCompound());

            ItemStack ordinary = new ItemStack(Item.getItemById(31001));
            gtnl.pattern = ordinary;
            gtnl.patternDetails = detail(ordinary);
            assertSame(gtnl.patternDetails, gtnl.wildcardpattern$getRegistrationDetails(null).get(0));
            assertTrue(CompositeWildcardPatternState.isCurrentConfiguration(current));

            // Withdrawing all actual buffered inputs releases only the active quarantine.
            // A current template can accept another task; an obsolete template remains invalid.
            reloadedItems.clear();
            reloadedFluids.clear();
            assertEquals(false, accept.invoke(reloadedGtSlot, detail(current)), "A template itself is not a registered processing recipe");
            Method encode = CompositeWildcardPatternGenerator.class.getDeclaredMethod("createPatternStack",
                ItemStack.class, String.class, List.class, ItemStack.class);
            encode.setAccessible(true);
            ItemStack processing = (ItemStack) encode.invoke(null, current, "Copper",
                Collections.singletonList(new ItemStack(Item.getItemById(31001), 1, 0)),
                new ItemStack(Item.getItemById(31001), 1, 1));
            setField(reloadedGtSlot, slotClass, "cachedSignature", "prepared-current-registration");
            setField(reloadedGtSlot, slotClass, "cachedExclusions", CompositeRecipeExclusions.compile(current));
            setField(reloadedGtSlot, slotClass, "cachedAllowedCompositeKeys", new java.util.HashSet<>(
                Collections.singletonList(CompositeRecipeExclusions.keyForEncoded(processing))));
            assertEquals(true, accept.invoke(reloadedGtSlot, detail(processing)));
            NBTTagCompound emptyWritten = (NBTTagCompound) write.invoke(reloadedGtSlot, new NBTTagCompound());
            assertFalse(emptyWritten.hasKey("WildcardActivePattern"));
            setField(reloadedGtSlot, slotClass.getSuperclass(), "pattern", oldPattern);
            assertEquals(false, accept.invoke(reloadedGtSlot, detail(current)));

            reloadedGtnl.itemInventory.clear();
            reloadedGtnl.fluidInventory.clear();
            assertTrue(reloadedGtnl.wildcardpattern$insert(new InventoryCrafting(new ContainerNull(), 1, 1)));
            NBTTagCompound emptyGtnlWritten = new NBTTagCompound();
            CallbackInfoReturnable<NBTTagCompound> emptySave =
                new CallbackInfoReturnable<>("writeToNBT", true, emptyGtnlWritten);
            saveHook.invoke(reloadedGtnl, emptyGtnlWritten, emptySave);
            assertFalse(emptyGtnlWritten.hasKey("WildcardCompositeActiveBlocked"));
            reloadedGtnl.pattern = oldPattern;
            assertFalse(reloadedGtnl.wildcardpattern$insert(new InventoryCrafting(new ContainerNull(), 1, 1)));
        }

        private static ICraftingPatternDetails detail(ItemStack pattern) {
            return (ICraftingPatternDetails) Proxy.newProxyInstance(Probe.class.getClassLoader(),
                new Class<?>[] { ICraftingPatternDetails.class }, (proxy, method, args) -> {
                    if ("getPattern".equals(method.getName())) return pattern;
                    throw new AssertionError("Unexpected detail access: " + method.getName());
                });
        }

        private static void setField(Object target, Class<?> type, String name, Object value) throws Exception {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        }

        public static void guards() throws Exception {
            FluidStack fluid = new FluidStack(FluidRegistry.getFluid("wildcard_test_water"), 144);
            IAEStack<?> nativeFluid = AEFluidStack.create(fluid);
            MEInventoryCrafting nativeOnly = new MEInventoryCrafting(new ContainerNull(), 1, 1) {
                @Override
                public IAEStack<?> getAEStackInSlot(int slot) { return nativeFluid; }

                @Override
                public ItemStack getStackInSlot(int slot) {
                    throw new AssertionError("Native fluids must be checked before converting inventory slots to items");
                }
            };
            InventoryCrafting packet = new InventoryCrafting(new ContainerNull(), 1, 1);
            packet.setInventorySlotContents(0, ItemFluidPacket.newStack(fluid));
            InventoryCrafting empty = new InventoryCrafting(new ContainerNull(), 1, 1);
            InventoryCrafting items = new InventoryCrafting(new ContainerNull(), 1, 1);
            items.setInventorySlotContents(0, new ItemStack(Item.getItemById(31001)));
            Object[] hatches = { new GTHarness(), new GTNLHarness() };
            for (Object hatch : hatches) {
                Class<?> type = hatch.getClass().getSuperclass();
                Field support = type.getDeclaredField("supportFluids");
                support.setAccessible(true);
                Method guard = type.getDeclaredMethod(hatch instanceof GTHarness
                    ? "hasUnsupportedFluidInput" : "wildcardpattern$hasUnsupportedFluidInput", InventoryCrafting.class);
                guard.setAccessible(true);
                support.setBoolean(hatch, false);
                assertEquals(true, guard.invoke(hatch, nativeOnly));
                assertEquals(true, guard.invoke(hatch, packet));
                assertEquals(false, guard.invoke(hatch, empty));
                assertEquals(false, guard.invoke(hatch, items));
                support.setBoolean(hatch, true);
                assertEquals(false, guard.invoke(hatch, nativeOnly));
                assertEquals(false, guard.invoke(hatch, packet));
                assertEquals(false, guard.invoke(hatch, empty));
                assertEquals(false, guard.invoke(hatch, items));
            }
        }
    }

    public static class GTHarness extends MTEHatchCraftingInputMEMixin {
        @Override
        public IInventory getPatterns() { return null; }

        @Override
        public boolean isActive() { return true; }
    }

    public static class GTNLHarness extends GTNLSuperCraftingInputHatchMEMixin {
        @Override
        public boolean isActive() { return true; }
    }

    public static class GTNLSlotHarness extends GTNLPatternSlotMixin {
        private boolean inserted;

        @Override
        public boolean isEmpty() { return false; }

        @Override
        public boolean insertItemsAndFluids(InventoryCrafting table) { inserted = true; return true; }
    }
}
