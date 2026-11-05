package com.clfpwp.wildcardpattern.gui;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.List;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.Test;

import com.google.common.collect.ArrayListMultimap;
import com.gtnewhorizons.modularui.api.screen.ModularWindow;
import com.gtnewhorizons.modularui.api.widget.Widget;
import com.gtnewhorizons.modularui.common.widget.textfield.TextFieldWidget;
import com.gtnewhorizons.modularui.common.widget.DrawableWidget;
import com.gtnewhorizons.modularui.common.widget.ButtonWidget;
import com.gtnewhorizons.modularui.api.drawable.FluidDrawable;
import com.gtnewhorizons.modularui.api.drawable.ItemDrawable;
import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator;
import com.clfpwp.wildcardpattern.crafting.WildcardPatternGenerator;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;

import cpw.mods.fml.common.LoadController;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.ModContainer;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.objects.ItemData;
import gregtech.api.util.GTOreDictUnificator;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

/** Uses the production drop callbacks and real ModularUI focus-commit implementation. */
class CompositeRuleIconLifecycleTest {

    @Test
    void alternatingRuleDropsAndFocusCommitsKeepBothRepresentatives() throws Exception {
        probe("alternatingDrops");
    }

    @Test
    void aRealEditImmediatelyAfterDropIsCommittedInsteadOfSuppressed() throws Exception {
        probe("firstEditAfterDrop");
    }

    @Test
    void fixedInputsAndCountsDoNotEraseTheDraggedRuleRepresentatives() throws Exception {
        probe("fixedAndQuantity");
    }

    @Test
    void moltenDropIsImmediatelyVisibleAndSurvivesConfigReopen() throws Exception {
        probe("moltenReopen");
    }

    @Test
    void displayMetadataDoesNotChangeEncodedPatternsOrGenerationCacheIdentity() throws Exception {
        probe("displayIsNotCraftingData");
    }

    @Test
    void explicitDraggedIconsSurvivePreviewWhileCachedFallbackCanRefresh() throws Exception {
        probe("previewKeepsDroppedSource");
    }

    private static void probe(String method) throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, method);
    }

    public static class Probe extends CompositeFixedFluidTest.Probe {
        private static Item patternItem;
        private static Item ingot;
        private static Item plate;
        private static Item fixed;
        private static Fluid molten;

        public static void initialize() throws Exception {
            CompositeFixedFluidTest.Probe.initialize();
            patternItem = register("pattern", 32030);
            ingot = register("ingot", 32031);
            plate = register("plate", 32032);
            fixed = register("fixed", 32033);
            GTOreDictUnificator.setItemData(new ItemStack(ingot, 1, 3), new ItemData(OrePrefixes.ingot, Materials.Copper));
            GTOreDictUnificator.setItemData(new ItemStack(ingot, 1, 7), new ItemData(OrePrefixes.ingot, Materials.Copper));
            GTOreDictUnificator.setItemData(new ItemStack(plate, 1, 5), new ItemData(OrePrefixes.plate, Materials.Copper));
            Field water = CompositeFixedFluidTest.Probe.class.getDeclaredField("water");
            water.setAccessible(true);
            molten = (Fluid) water.get(null);
            Materials.Copper.mStandardMoltenFluid = molten;
            loadedAe2fc();
        }

        public static void alternatingDrops() throws Exception {
            for (boolean inputFirst : new boolean[] { true, false }) {
                Ui ui = new Ui(pattern());
                ItemStack input = new ItemStack(ingot, 16, 3);
                ItemStack output = new ItemStack(plate, 24, 5);
                NBTTagCompound beforeInput = input.writeToNBT(new NBTTagCompound());
                NBTTagCompound beforeOutput = output.writeToNBT(new NBTTagCompound());
                ui.drop(inputFirst, inputFirst ? input : output);
                ui.field(inputFirst).onRemoveFocus();
                assertIcon(ui, inputFirst, inputFirst ? ingot : plate, inputFirst ? 3 : 5);
                ui.drop(!inputFirst, inputFirst ? output : input);
                ui.field(!inputFirst).onRemoveFocus();
                assertIcon(ui, true, ingot, 3);
                assertIcon(ui, false, plate, 5);
                // Same ingot* rule with a different dragged variant must update its icon.
                ui.drop(true, new ItemStack(ingot, 64, 7));
                ui.input.onRemoveFocus();
                assertIcon(ui, true, ingot, 7);
                assertIcon(ui, false, plate, 5);
                assertEquals(beforeInput, input.writeToNBT(new NBTTagCompound()));
                assertEquals(beforeOutput, output.writeToNBT(new NBTTagCompound()));
            }
        }

        public static void firstEditAfterDrop() throws Exception {
            Ui ui = new Ui(pattern());
            ui.drop(true, new ItemStack(ingot, 1, 3));
            ui.input.setText("dust*");
            // setText does not invoke the setter; this is the real commit when focus leaves.
            ui.input.onRemoveFocus();
            Object entry = get(ui.state, "inputEntry");
            assertEquals("dust*", entry.getClass().getMethod("getMatcher").invoke(entry),
                "A drop must not suppress the next actual edit");
            assertNull(ui.icon(true), "Changed rule must clear its old ingot representative");
            assertNull(get(ui.state, "cachedPatterns"), "Editing an icon must not expand recipes");
        }

        public static void fixedAndQuantity() throws Exception {
            Ui ui = new Ui(pattern());
            ui.drop(true, new ItemStack(ingot, 1, 3));
            ui.input.onRemoveFocus();
            ui.drop(false, new ItemStack(plate, 1, 5));
            ui.output.onRemoveFocus();
            TextFieldWidget amount = ui.widgets.getChildren().stream()
                .filter(widget -> widget instanceof TextFieldWidget && widget.getPos().y == 39)
                .map(widget -> (TextFieldWidget) widget).findFirst().orElseThrow(AssertionError::new);
            amount.setText("257");
            amount.onRemoveFocus();
            assertIcon(ui, true, ingot, 3);
            assertIcon(ui, false, plate, 5);
            assertTrue(ui.fixedSlot.handleDragAndDrop(new ItemStack(fixed, 32), 0));
            assertIcon(ui, true, ingot, 3);
            assertIcon(ui, false, plate, 5);
            ui.input.setText("");
            ui.input.onRemoveFocus();
            assertNull(ui.icon(true));
            assertIcon(ui, false, plate, 5);
            assertNull(get(ui.state, "cachedPatterns"));
        }

        public static void moltenReopen() throws Exception {
            ItemStack held = pattern();
            NBTTagCompound original = (NBTTagCompound) held.getTagCompound().copy();
            Ui ui = new Ui(held);
            ui.drop(true, FixedFluidSupport.newDrop(new FluidStack(molten, 144)));
            ui.input.onRemoveFocus();
            assertFluidIcon(ui);
            ui.drop(false, new ItemStack(plate, 1, 5));
            ui.output.onRemoveFocus();
            assertFluidIcon(ui);
            assertIcon(ui, false, plate, 5);
            assertEquals(original, held.getTagCompound(), "Unsaved draft must not mutate the held pattern");
            ItemStack draft = (ItemStack) invoke(ui.state, "buildStack");
            assertNotNull(draft);
            CompositeWildcardPatternState.applyConfig(held, CompositeWildcardPatternState.exportConfig(draft));
            Ui reopened = new Ui(held);
            assertFluidIcon(reopened);
            assertIcon(reopened, false, plate, 5);
            assertNull(get(reopened.state, "cachedPatterns"), "Opening the saved icon must not generate patterns");
        }

        public static void displayIsNotCraftingData() throws Exception {
            Ui ui = new Ui(pattern());
            ui.drop(true, FixedFluidSupport.newDrop(new FluidStack(molten, 144)));
            ui.drop(false, new ItemStack(plate, 1, 5));
            ItemStack withDisplay = (ItemStack) invoke(ui.state, "buildStack");
            assertNotNull(withDisplay);
            assertTrue(withDisplay.getTagCompound().getCompoundTag("CompositeMoltenInput").hasKey("Display"));
            ItemStack withoutDisplay = withDisplay.copy();
            withoutDisplay.getTagCompound().getCompoundTag("CompositeMoltenInput").removeTag("Display");
            Method cacheKey = CompositeWildcardPatternWindow.class.getDeclaredMethod("normalizedGenerationConfig", NBTTagCompound.class);
            cacheKey.setAccessible(true);
            assertEquals(cacheKey.invoke(null, CompositeWildcardPatternState.exportConfig(withoutDisplay)),
                cacheKey.invoke(null, CompositeWildcardPatternState.exportConfig(withDisplay)));

            // This is the production encoder used for generated patterns, without requiring a world.
            Method encode = CompositeWildcardPatternGenerator.class.getDeclaredMethod("createPatternStack",
                ItemStack.class, String.class, List.class, ItemStack.class);
            encode.setAccessible(true);
            List<ItemStack> inputs = Collections.singletonList(FixedFluidSupport.newDrop(new FluidStack(molten, 144)));
            ItemStack output = new ItemStack(plate, 1, 5);
            ItemStack plainEncoded = (ItemStack) encode.invoke(null, withoutDisplay, "Copper", inputs, output);
            ItemStack displayedEncoded = (ItemStack) encode.invoke(null, withDisplay, "Copper", inputs, output);
            assertNotNull(plainEncoded);
            assertNotNull(displayedEncoded);
            String id = WildcardPatternGenerator.getGeneratedPatternId(plainEncoded);
            assertFalse(id.isEmpty());
            assertEquals(id, WildcardPatternGenerator.getGeneratedPatternId(displayedEncoded));
            assertEquals(plainEncoded.getTagCompound(), displayedEncoded.getTagCompound(),
                "A UI display hint must not be copied into a generated crafting pattern");
        }

        private static void assertFluidIcon(Ui ui) throws Exception {
            ItemStack icon = ui.icon(true);
            assertNotNull(icon, "A dragged molten fluid must immediately supply an icon");
            assertTrue(FixedFluidSupport.isFluid(icon));
            assertSame(molten, FixedFluidSupport.getFluid(icon).getFluid());
            assertEquals(1, icon.stackSize);
            assertTrue(ui.drawable(true).getDrawable() instanceof FluidDrawable);
            FluidDrawable drawable = (FluidDrawable) ui.drawable(true).getDrawable();
            assertSame(molten, drawable.getFluid().get().getFluid());
        }

        public static void previewKeepsDroppedSource() throws Exception {
            Ui itemUi = new Ui(pattern());
            itemUi.drop(true, new ItemStack(ingot, 1, 3));
            itemUi.drop(false, new ItemStack(plate, 1, 5));
            runCachedPreview(itemUi, new ItemStack(ingot, 1, 7), new ItemStack(plate, 1, 9));
            assertIcon(itemUi, true, ingot, 3);
            assertIcon(itemUi, false, plate, 5);
            assertEquals(false, get(itemUi.state, "representativeInputFromCache"));
            assertEquals(false, get(itemUi.state, "representativeOutputFromCache"));
            runCachedPreview(itemUi, Collections.emptyList());
            assertIcon(itemUi, true, ingot, 3);
            assertIcon(itemUi, false, plate, 5);

            Ui fluidUi = new Ui(pattern());
            fluidUi.drop(true, FixedFluidSupport.newDrop(new FluidStack(molten, 144)));
            fluidUi.drop(false, new ItemStack(plate, 1, 5));
            Field acid = CompositeFixedFluidTest.Probe.class.getDeclaredField("acid");
            acid.setAccessible(true);
            Fluid otherMaterial = (Fluid) acid.get(null);
            Materials.Steel.mStandardMoltenFluid = otherMaterial;
            runCachedPreview(fluidUi, FixedFluidSupport.newDrop(new FluidStack(otherMaterial, 144)), new ItemStack(plate, 1, 9));
            assertFluidIcon(fluidUi);
            assertIcon(fluidUi, false, plate, 5);
            runCachedPreview(fluidUi, Collections.emptyList());
            assertFluidIcon(fluidUi);
            assertIcon(fluidUi, false, plate, 5);
            ItemStack saved = (ItemStack) invoke(fluidUi.state, "buildStack");
            assertNotNull(saved);
            ItemStack display = CompositeWildcardPatternState.getMoltenInput(saved).getDisplayStack();
            assertNotNull(display);
            assertSame(molten, FixedFluidSupport.getFluid(display).getFluid(), "Saving after preview must keep the dragged fluid");
            assertFluidIcon(new Ui(saved));

            Ui fallback = new Ui(pattern());
            fallback.input.setText("ingot*");
            fallback.input.onRemoveFocus();
            fallback.output.setText("plate*");
            fallback.output.onRemoveFocus();
            assertNull(fallback.icon(true));
            assertNull(fallback.icon(false));
            runCachedPreview(fallback, new ItemStack(ingot, 1, 7), new ItemStack(plate, 1, 9));
            assertIcon(fallback, true, ingot, 7);
            assertIcon(fallback, false, plate, 9);
            assertEquals(true, get(fallback.state, "representativeInputFromCache"));
            assertEquals(true, get(fallback.state, "representativeOutputFromCache"));
            runCachedPreview(fallback, new ItemStack(ingot, 1, 3), new ItemStack(plate, 1, 5));
            assertIcon(fallback, true, ingot, 3);
            assertIcon(fallback, false, plate, 5);
            runCachedPreview(fallback, Collections.emptyList());
            assertNull(fallback.icon(true));
            assertNull(fallback.icon(false));

            Ui fluidFallback = new Ui(pattern());
            fluidFallback.clickInputMode();
            assertEquals(false, get(fluidFallback.state, "moltenMode"), "Ore is the second state, not a third fluid mode");
            fluidFallback.input.setText("molten*");
            fluidFallback.input.onRemoveFocus();
            assertEquals(true, get(fluidFallback.state, "moltenMode"), "The Ore rule itself selects fluid input");
            fluidFallback.output.setText("plate*");
            fluidFallback.output.onRemoveFocus();
            runCachedPreview(fluidFallback, FixedFluidSupport.newDrop(new FluidStack(molten, 144)), new ItemStack(plate, 1, 5));
            assertFluidIcon(fluidFallback);
            assertNotNull(CompositeWildcardPatternState.getMoltenInput((ItemStack) invoke(fluidFallback.state, "buildStack")).getDisplayStack());
            runCachedPreview(fluidFallback, Collections.emptyList());
            assertNull(fluidFallback.icon(true));
            assertNull(fluidFallback.icon(false));
            assertNull(CompositeWildcardPatternState.getMoltenInput((ItemStack) invoke(fluidFallback.state, "buildStack")).getDisplayStack(),
                "An empty preview must remove the stale cached fluid display from saved configuration");
        }

        private static void runCachedPreview(Ui ui, ItemStack input, ItemStack output) throws Exception {
            Constructor<CompositeWildcardPatternGenerator.GeneratedPattern> constructor =
                CompositeWildcardPatternGenerator.GeneratedPattern.class.getDeclaredConstructor(String.class, List.class, ItemStack.class);
            constructor.setAccessible(true);
            List<CompositeWildcardPatternGenerator.GeneratedPattern> patterns = Collections.singletonList(
                constructor.newInstance("FixtureMaterial", Collections.singletonList(input), output));
            runCachedPreview(ui, patterns);
        }

        private static void runCachedPreview(Ui ui, List<CompositeWildcardPatternGenerator.GeneratedPattern> patterns) throws Exception {
            ItemStack preview = (ItemStack) invoke(ui.state, "buildStack");
            assertNotNull(preview);
            Method key = CompositeWildcardPatternWindow.class.getDeclaredMethod("normalizedGenerationConfig", NBTTagCompound.class);
            key.setAccessible(true);
            set(ui.state, "cachedConfiguration", key.invoke(null, CompositeWildcardPatternState.exportConfig(preview)));
            set(ui.state, "cachedPatterns", patterns);
            Method generate = ui.state.getClass().getDeclaredMethod("generatePreview", ItemStack.class);
            generate.setAccessible(true);
            assertSame(patterns, generate.invoke(ui.state, preview), "Reuse a prepared window cache, without registry expansion");
        }

        private static void assertIcon(Ui ui, boolean input, Item item, int damage) throws Exception {
            ItemStack icon = ui.icon(input);
            assertNotNull(icon, (input ? "Input" : "Output") + " representative was lost");
            assertSame(item, icon.getItem());
            assertEquals(damage, icon.getItemDamage());
            assertEquals(1, icon.stackSize);
            assertTrue(ui.drawable(input).getDrawable() instanceof ItemDrawable);
            ItemDrawable drawable = (ItemDrawable) ui.drawable(input).getDrawable();
            assertSame(icon, drawable.getItem());
        }

        private static final class Ui {
            final Object state;
            final ModularWindow widgets;
            final WildcardEntryDropTextField input;
            final WildcardEntryDropTextField output;
            final WildcardEntryDropButton fixedSlot;

            Ui(ItemStack held) throws Exception {
                EntityPlayerMP player = allocate(EntityPlayerMP.class);
                player.inventory = new InventoryPlayer(player);
                player.inventory.mainInventory[0] = held;
                Class<?> type = Class.forName(CompositeWildcardPatternWindow.class.getName() + "$WindowState");
                Constructor<?> constructor = type.getDeclaredConstructor(EntityPlayer.class, int.class);
                constructor.setAccessible(true);
                this.state = constructor.newInstance(player, 0);
                ModularWindow.Builder builder = ModularWindow.builder(219, 250);
                Class<?> pageType = Class.forName(CompositeWildcardPatternWindow.class.getName() + "$Page");
                @SuppressWarnings({ "unchecked", "rawtypes" })
                Object page = Enum.valueOf((Class) pageType, "MAIN");
                Method display = CompositeWildcardPatternWindow.class.getDeclaredMethod("addRuleDisplaySlot",
                    ModularWindow.Builder.class, type, boolean.class, int.class, int.class);
                display.setAccessible(true);
                display.invoke(null, builder, state, true, 7, 19);
                display.invoke(null, builder, state, false, 7, 61);
                Class<?> refType = Class.forName(CompositeWildcardPatternWindow.class.getName() + "$EntryRef");
                Method add = CompositeWildcardPatternWindow.class.getDeclaredMethod("addEntryCell",
                    ModularWindow.Builder.class, type, pageType, refType, boolean.class, int.class, int.class);
                add.setAccessible(true);
                add.invoke(null, builder, state, page, get(state, "wildcardInput"), true, 28, 19);
                add.invoke(null, builder, state, page, get(state, "wildcardOutput"), false, 28, 61);
                Method addFixed = CompositeWildcardPatternWindow.class.getDeclaredMethod("addFixedInputCell",
                    ModularWindow.Builder.class, type, int.class, int.class, int.class);
                addFixed.setAccessible(true);
                addFixed.invoke(null, builder, state, 0, 7, 120);
                this.widgets = builder.build();
                List<Widget> children = widgets.getChildren();
                this.input = (WildcardEntryDropTextField) children.stream().filter(widget -> widget instanceof WildcardEntryDropTextField
                    && widget.getPos().y == 19).findFirst().orElseThrow(AssertionError::new);
                this.output = (WildcardEntryDropTextField) children.stream().filter(widget -> widget instanceof WildcardEntryDropTextField
                    && widget.getPos().y == 61).findFirst().orElseThrow(AssertionError::new);
                this.fixedSlot = (WildcardEntryDropButton) children.stream().filter(widget -> widget instanceof WildcardEntryDropButton)
                    .findFirst().orElseThrow(AssertionError::new);
            }

            WildcardEntryDropTextField field(boolean input) { return input ? this.input : this.output; }
            void drop(boolean input, ItemStack stack) { assertTrue(field(input).handleDragAndDrop(stack, 0)); }
            ItemStack icon(boolean input) throws Exception { return (ItemStack) get(state, input ? "representativeInput" : "representativeOutput"); }
            DrawableWidget drawable(boolean input) {
                return (DrawableWidget) widgets.getChildren().stream().filter(widget -> "composite:RULE_ICON".equals(widget.getDebugLabel())
                    && widget.getPos().y == (input ? 20 : 62)).findFirst().orElseThrow(AssertionError::new);
            }
            @SuppressWarnings("unchecked")
            void clickInputMode() throws Exception {
                ButtonWidget mode = (ButtonWidget) widgets.getChildren().stream().filter(widget -> widget instanceof ButtonWidget
                    && widget.getPos().x == 173 && widget.getPos().y == 19).findFirst().orElseThrow(AssertionError::new);
                Field action = ButtonWidget.class.getDeclaredField("clickAction");
                action.setAccessible(true);
                ((BiConsumer<Widget.ClickData, Widget>) action.get(mode)).accept(null, mode);
            }
        }

        private static Item register(String name, int id) throws Exception {
            Item value = new Item();
            Method register = Item.itemRegistry.getClass().getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
            register.setAccessible(true);
            register.invoke(Item.itemRegistry, id, "rule_icon_lifecycle:" + name, value);
            return value;
        }

        private static ItemStack pattern() {
            ItemStack stack = new ItemStack(patternItem);
            CompositeWildcardPatternState.resetConfiguration(stack);
            stack.getTagCompound().setBoolean("CompositeWildcardPattern", true);
            return stack;
        }

        private static Object get(Object target, String name) throws Exception {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        }

        private static void set(Object target, String name, Object value) throws Exception {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        }

        private static Object invoke(Object target, String name) throws Exception {
            Method method = target.getClass().getDeclaredMethod(name);
            method.setAccessible(true);
            return method.invoke(target);
        }

        @SuppressWarnings("unchecked")
        private static <T> T allocate(Class<T> type) throws Exception {
            Class<?> factoryType = Class.forName("sun.reflect.ReflectionFactory");
            Object factory = factoryType.getMethod("getReflectionFactory").invoke(null);
            Constructor<?> constructor = (Constructor<?>) factoryType.getMethod(
                "newConstructorForSerialization", Class.class, Constructor.class)
                .invoke(factory, type, Object.class.getDeclaredConstructor());
            constructor.setAccessible(true);
            return (T) constructor.newInstance();
        }

        private static void loadedAe2fc() throws Exception {
            // Seed only FML's loaded-mod state; execute the real Loader.isModLoaded method.
            Loader loader = allocate(Loader.class);
            ModContainer container = (ModContainer) Proxy.newProxyInstance(Probe.class.getClassLoader(),
                new Class<?>[] { ModContainer.class }, (proxy, method, args) -> {
                    if (method.getName().equals("getModId")) return "ae2fc";
                    throw new AssertionError("Unexpected FML fixture access: " + method.getName());
                });
            LoadController controller = allocate(LoadController.class);
            set(controller, "modStates", ArrayListMultimap.create());
            set(loader, "namedMods", Collections.singletonMap("ae2fc", container));
            set(loader, "modController", controller);
            Field instance = Loader.class.getDeclaredField("instance");
            instance.setAccessible(true);
            instance.set(null, loader);
        }
    }
}
