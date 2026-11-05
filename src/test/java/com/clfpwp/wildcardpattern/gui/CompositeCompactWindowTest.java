package com.clfpwp.wildcardpattern.gui;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Field;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.AbstractList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.gtnewhorizons.modularui.api.screen.ModularWindow;
import com.gtnewhorizons.modularui.api.widget.Widget;
import com.gtnewhorizons.modularui.common.widget.ButtonWidget;
import com.gtnewhorizons.modularui.common.widget.textfield.TextFieldWidget;
import com.gtnewhorizons.modularui.common.widget.DrawableWidget;
import com.gtnewhorizons.modularui.api.drawable.ItemDrawable;
import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;
import com.clfpwp.wildcardpattern.crafting.WildcardPatternEntry;
import com.clfpwp.wildcardpattern.item.CompositeMoltenInput;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidContainerItem;
import net.minecraftforge.oredict.OreDictionary;

class CompositeCompactWindowTest {

    @Test
    void allPageControlsFitTheCompactWindowAndOnlyFourFixedSlotsExist() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "bounds");
    }

    @Test
    void openingAndClearingAnOldWindowChangesOnlyTheDraftUntilSave() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "oldDraft");
    }

    @Test
    void representativeIdentityKeepsAmountsAndUnitsButDropsStaleRules() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "representativeIdentity");
    }

    @Test
    void iconSuppliersAndTooltipsOnlyReadStoredStacks() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "iconHotPath");
    }

    @Test
    void moltenRepresentativeReusesTheOneContainerDecode() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "decodedRepresentative");
    }

    public static class Probe extends CompositeFixedFluidTest.Probe {
        public static void bounds() throws Exception {
            ItemStack pattern = pattern();
            EntityPlayerMP player = player(pattern);
            ModularWindow window = CompositeWildcardPatternWindow.createWindow(null, player, 0);
            assertEquals(219, window.getSize().width);
            assertEquals(250, window.getSize().height);
            assertEquals(0, window.getBackground().length, "The 24-pixel toolbar gutter must have no full-window background");
            int fixedSlots = 0;
            int entryFields = 0;
            int quantityFields = 0;
            int toolbarButtons = 0;
            int bodyBackgrounds = 0;
            int ruleSlots = 0;
            int ruleIcons = 0;
            int fixedIcons = 0;
            int previewGrooves = 0;
            Map<String, List<Widget>> controlsByPage = new LinkedHashMap<>();
            assertTrue(window.getChildren().size() > 50, "Inspect the built pages, not an empty window");
            for (Widget widget : window.getChildren()) {
                if (widget instanceof WildcardEntryDropButton) {
                    fixedSlots++;
                    assertEquals(18, widget.getSize().width);
                    assertEquals(18, widget.getSize().height);
                    assertEquals(31, widget.getPos().x);
                    assertEquals(129 + (fixedSlots - 1) * 29, widget.getPos().y);
                    final int row = fixedSlots - 1;
                    Widget amount = window.getChildren().stream().filter(other -> other instanceof TextFieldWidget
                        && other.getPos().x == 52 && other.getPos().y == 130 + row * 29)
                        .findFirst().orElseThrow(AssertionError::new);
                    assertEquals(widget.getPos().y * 2 + widget.getSize().height,
                        amount.getPos().y * 2 + amount.getSize().height,
                        "Fixed input slots and amount fields must share their vertical centre");
                }
                if (widget instanceof WildcardEntryDropTextField) {
                    entryFields++;
                    assertEquals(118, widget.getSize().width);
                    assertEquals(18, widget.getSize().height);
                    assertEquals(52, widget.getPos().x);
                    assertEquals(entryFields == 1 ? 19 : 61, widget.getPos().y);
                }
                String page = widget.getDebugLabel();
                int x = widget.getPos().x;
                int y = widget.getPos().y;
                int width = widget.getSize().width;
                int height = widget.getSize().height;
                if ("composite:RULE_SLOT".equals(page)) {
                    ruleSlots++;
                    assertEquals(18, width);
                    assertEquals(18, height);
                }
                if ("composite:RULE_ICON".equals(page)) {
                    ruleIcons++;
                    assertEquals(16, width);
                    assertEquals(16, height);
                }
                if ("composite:FIXED_ICON".equals(page)) {
                    fixedIcons++;
                    assertEquals(32, x);
                    assertEquals(130 + (fixedIcons - 1) * 29, y);
                }
                if ("composite:PREVIEW_GROOVE".equals(page)) {
                    previewGrooves++;
                    assertEquals(181, width);
                    assertEquals(33, height);
                    assertEquals(50 + (previewGrooves - 1) * 36, y);
                }
                assertTrue(x >= 0 && y >= 0 && width >= 0 && height >= 0, widget.getClass().getName());
                assertTrue(x + width <= 219 && y + height <= 250,
                    widget.getClass().getName() + " at " + x + "," + y + " size " + width + "x" + height);
                if ("composite:BODY".equals(page)) {
                    bodyBackgrounds++;
                    assertEquals(24, x);
                    assertEquals(0, y);
                    assertEquals(195, width, "The visible AE-style body retains the terminal's 195-pixel width");
                    assertEquals(250, height);
                } else if ("composite:TOOLBAR".equals(page)) {
                    toolbarButtons++;
                    assertTrue(widget instanceof ButtonWidget);
                    assertEquals(18, width);
                    assertEquals(18, height);
                    assertTrue(x + width <= 24, "Toolbar buttons must remain outside the body");
                } else if (page != null && page.startsWith("composite:")) {
                    assertTrue(x >= 24, "All page controls must start inside the 195-pixel body");
                }
                if ("composite:MAIN".equals(page) && widget instanceof TextFieldWidget
                    && !(widget instanceof WildcardEntryDropTextField)) {
                    quantityFields++;
                    assertEquals(quantityFields <= 2 ? 118 : 110, width);
                    assertTrue(height >= 16);
                }
                if ("composite:MAIN".equals(page) && widget instanceof ButtonWidget && width == 26 && height == 16) {
                    assertFalse(widget.isEnabled(), "Empty fixed slots must not draw an empty unit button");
                }
                if (widget instanceof ButtonWidget || widget instanceof TextFieldWidget) {
                    controlsByPage.computeIfAbsent(page, ignored -> new ArrayList<>()).add(widget);
                }
            }
            assertEquals(4, fixedSlots);
            assertEquals(2, entryFields);
            assertEquals(6, quantityFields);
            assertEquals(1, bodyBackgrounds);
            assertEquals(2, ruleSlots);
            assertEquals(2, ruleIcons);
            assertEquals(4, fixedIcons);
            assertEquals(5, previewGrooves);
            assertTrue(toolbarButtons >= 6, "All six primary actions must be on the left toolbar");
            ItemStack fluidPattern = pattern.copy();
            CompositeWildcardPatternState.setFixedInputs(fluidPattern, java.util.Collections.singletonList(
                FixedFluidSupport.newDrop(new FluidStack(water(), 144))));
            ModularWindow fluidWindow = CompositeWildcardPatternWindow.createWindow(null, player(fluidPattern), 0);
            Widget fluidUnit = fluidWindow.getChildren().stream().filter(widget -> "composite:MAIN".equals(widget.getDebugLabel())
                && widget instanceof ButtonWidget && widget.getSize().width == 26 && widget.getPos().y == 130)
                .findFirst().orElseThrow(() -> new AssertionError("Missing first fixed-slot fluid unit"));
            assertTrue(fluidUnit.isEnabled(), "A real fixed fluid must display its unit button");
            for (Map.Entry<String, List<Widget>> page : controlsByPage.entrySet()) {
                List<Widget> controls = page.getValue();
                for (int i = 0; i < controls.size(); i++) {
                    Widget first = controls.get(i);
                    Rectangle bounds = new Rectangle(first.getPos().x, first.getPos().y,
                        first.getSize().width, first.getSize().height);
                    for (int j = i + 1; j < controls.size(); j++) {
                        Widget second = controls.get(j);
                        Rectangle other = new Rectangle(second.getPos().x, second.getPos().y,
                            second.getSize().width, second.getSize().height);
                        assertFalse(bounds.intersects(other), page.getKey() + " controls overlap: "
                            + first.getClass().getSimpleName() + " " + bounds + " / "
                            + second.getClass().getSimpleName() + " " + other);
                    }
                }
            }
        }

        public static void representativeIdentity() throws Exception {
            ItemStack template = pattern();
            WildcardPatternEntry input = WildcardPatternEntry.fromStack(template);
            input.setMatcher("ingot*");
            WildcardPatternEntry output = WildcardPatternEntry.fromStack(template);
            output.setMatcher("plate*");
            CompositeWildcardPatternState.setWildcardInput(template, input);
            CompositeWildcardPatternState.setWildcardOutput(template, output);
            CompositeWildcardPatternState.setFixedInputs(template, java.util.Collections.singletonList(
                FixedFluidSupport.newDrop(new FluidStack(water(), 1000))));
            Object state = state(template);
            Field inputIcon = field(state, "representativeInput");
            Field outputIcon = field(state, "representativeOutput");
            Object originalInput = inputIcon.get(state);
            Object originalOutput = outputIcon.get(state);
            assertNotNull(originalInput);
            assertNotNull(originalOutput);
            ((WildcardPatternEntry) field(state, "inputEntry").get(state)).setAmount(2);
            @SuppressWarnings("unchecked")
            List<ItemStack> fixed = (List<ItemStack>) field(state, "fixedInputs").get(state);
            fixed.get(0).stackSize = 2000;
            @SuppressWarnings("unchecked")
            List<String> units = (List<String>) field(state, "fixedUnits").get(state);
            units.set(0, "B");
            invoke(state, "observeRepresentativeIdentity");
            assertSame(originalInput, inputIcon.get(state), "Quantity and display units keep representative identity");
            assertSame(originalOutput, outputIcon.get(state));
            invoke(state, "multiplyAll");
            assertSame(originalInput, inputIcon.get(state), "Doubling cannot erase an otherwise valid representative");

            WildcardPatternEntry changed = (WildcardPatternEntry) field(state, "inputEntry").get(state);
            changed.setMatcher("dust*");
            assertNotNull(changed.getDisplayStack(), "The entry still contains its old dragged Display stack");
            invoke(state, "refreshActivePage");
            assertNull(inputIcon.get(state), "Changed rules must not restore that stale Display stack");
            assertSame(originalOutput, outputIcon.get(state), "Editing the input cannot erase the dragged output icon");
            assertNull(field(state, "cachedPatterns").get(state), "Main-page edits must not generate patterns for icons");

            field(state, "moltenMode").setBoolean(state, true);
            field(state, "moltenInput").set(state, CompositeMoltenInput.of("molten*", 144, "mB"));
            invoke(state, "observeRepresentativeIdentity");
            ItemStack molten = FixedFluidSupport.newDrop(new FluidStack(water(), 1));
            inputIcon.set(state, molten);
            field(state, "moltenInput").set(state, CompositeMoltenInput.of("molten*", 288, "B"));
            invoke(state, "observeRepresentativeIdentity");
            assertSame(molten, inputIcon.get(state));
            field(state, "moltenInput").set(state, CompositeMoltenInput.of("moltenIron", 288, "B"));
            invoke(state, "observeRepresentativeIdentity");
            assertNull(inputIcon.get(state));

            inputIcon.set(state, molten);
            field(state, "representativeInputFromCache").setBoolean(state, true);
            field(state, "globalExclude").set(state, "Copper");
            invoke(state, "observeRepresentativeIdentity");
            assertNull(inputIcon.get(state));
            inputIcon.set(state, molten);
            field(state, "representativeInputFromCache").setBoolean(state, true);
            @SuppressWarnings("unchecked")
            Map<String, ItemStack> preferences = (Map<String, ItemStack>) field(state, "preferredOreStacks").get(state);
            preferences.put("ingotIron", template);
            invoke(state, "observeRepresentativeIdentity");
            assertNull(inputIcon.get(state));
            inputIcon.set(state, molten);
            invoke(state, "resetDraft");
            assertNull(inputIcon.get(state));
            assertNull(outputIcon.get(state));
        }

        public static void iconHotPath() throws Exception {
            ItemStack template = pattern();
            WildcardPatternEntry input = WildcardPatternEntry.fromStack(template);
            input.setMatcher("ingot*");
            CompositeWildcardPatternState.setWildcardInput(template, input);
            CompositeWildcardPatternState.setWildcardOutput(template, input);
            Object state = state(template);
            Object savedInput = field(state, "representativeInput").get(state);
            Object savedOutput = field(state, "representativeOutput").get(state);
            // Even existing generated results are forbidden in the render/tooltip path.
            Object trap = new AbstractList<com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator.GeneratedPattern>() {
                @Override public com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator.GeneratedPattern get(int index) {
                    throw new AssertionError("Icon rendering must read only its prepared representative");
                }
                @Override public int size() { throw new AssertionError("No generated-pattern traversal in icon tooltips"); }
            };
            field(state, "cachedPatterns").set(state, trap);
            ModularWindow.Builder builder = ModularWindow.builder(219, 250);
            Method slots = CompositeWildcardPatternWindow.class.getDeclaredMethod("addRuleDisplaySlot",
                ModularWindow.Builder.class, state.getClass(), boolean.class, int.class, int.class);
            slots.setAccessible(true);
            slots.invoke(null, builder, state, true, 7, 19);
            slots.invoke(null, builder, state, false, 7, 61);
            ModularWindow window = builder.build();
            Set<String> oreNames = new HashSet<>(Arrays.asList(OreDictionary.getOreNames()));
            int icons = 0;
            Method tooltip = state.getClass().getDeclaredMethod("ruleRepresentativeTooltip", boolean.class);
            tooltip.setAccessible(true);
            for (Widget widget : window.getChildren()) {
                if ("composite:RULE_ICON".equals(widget.getDebugLabel())) {
                    icons++;
                    assertTrue(((DrawableWidget) widget).getDrawable() instanceof ItemDrawable);
                    ItemDrawable drawable = (ItemDrawable) ((DrawableWidget) widget).getDrawable();
                    assertSame(icons == 1 ? savedInput : savedOutput, drawable.getItem());
                    assertEquals(1, drawable.getItem().stackSize);
                    List<?> lines = (List<?>) tooltip.invoke(state, icons == 1);
                    assertEquals(2, lines.size());
                }
            }
            assertEquals(2, icons);
            assertSame(trap, field(state, "cachedPatterns").get(state));
            assertEquals(oreNames, new HashSet<>(Arrays.asList(OreDictionary.getOreNames())));
        }

        public static void decodedRepresentative() throws Exception {
            CountingContainer container = new CountingContainer(water());
            ItemStack source = new ItemStack(container, 16);
            CompositeWildcardRuleEditing.InputDrop drop = CompositeWildcardRuleEditing.fromDroppedInput(
                CompositeMoltenInput.empty(), false, source, fluid -> fluid.getFluid() == container.fluid);
            assertEquals(1, container.reads);
            assertEquals(16, source.stackSize);
            assertTrue(drop.isMolten());
            assertEquals(144, drop.moltenInput.getAmount());
            assertTrue(FixedFluidSupport.isFluid(drop.representativeStack));
            assertEquals(1000, FixedFluidSupport.getFluid(drop.representativeStack).amount);
            assertSame(container.fluid, FixedFluidSupport.getFluid(drop.representativeStack).getFluid());
        }

        public static class CountingContainer extends Item implements IFluidContainerItem {
            final Fluid fluid;
            int reads;
            CountingContainer(Fluid fluid) { this.fluid = fluid; }
            @Override public FluidStack getFluid(ItemStack stack) { reads++; return new FluidStack(this.fluid, 1000); }
            @Override public int getCapacity(ItemStack stack) { return 1000; }
            @Override public int fill(ItemStack stack, FluidStack fluid, boolean perform) { throw new AssertionError("No filling"); }
            @Override public FluidStack drain(ItemStack stack, int amount, boolean perform) { throw new AssertionError("No draining"); }
        }

        private static Fluid water() throws Exception {
            Field water = CompositeFixedFluidTest.Probe.class.getDeclaredField("water");
            water.setAccessible(true);
            return (Fluid) water.get(null);
        }

        private static Object state(ItemStack pattern) throws Exception {
            Class<?> type = Class.forName(CompositeWildcardPatternWindow.class.getName() + "$WindowState");
            Constructor<?> constructor = type.getDeclaredConstructor(net.minecraft.entity.player.EntityPlayer.class, int.class);
            constructor.setAccessible(true);
            return constructor.newInstance(player(pattern), 0);
        }

        private static Field field(Object target, String name) throws Exception {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field;
        }

        private static Object invoke(Object target, String name) throws Exception {
            Method method = target.getClass().getDeclaredMethod(name);
            method.setAccessible(true);
            return method.invoke(target);
        }

        public static void oldDraft() throws Exception {
            ItemStack old = pattern();
            old.getTagCompound().removeTag("CompositeConfigVersion");
            NBTTagList slots = new NBTTagList();
            for (int i = 0; i < 8; i++) {
                NBTTagCompound slot = new NBTTagCompound();
                if (i == 7) {
                    old.writeToNBT(slot);
                    slot.removeTag("tag");
                    slot.setLong("Cnt", 257);
                }
                slots.appendTag(slot);
            }
            old.getTagCompound().setTag("CompositeWildcardFixedInputs", slots);
            NBTTagCompound before = (NBTTagCompound) old.getTagCompound().copy();
            EntityPlayerMP player = player(old);
            CompositeWildcardPatternWindow.createWindow(null, player, 0);
            assertEquals(before, old.getTagCompound());

            Class<?> stateType = Class.forName(CompositeWildcardPatternWindow.class.getName() + "$WindowState");
            Constructor<?> constructor = stateType.getDeclaredConstructor(net.minecraft.entity.player.EntityPlayer.class, int.class);
            constructor.setAccessible(true);
            Object state = constructor.newInstance(player, 0);
            Method build = stateType.getDeclaredMethod("buildStack");
            build.setAccessible(true);
            assertNull(build.invoke(state), "Old templates cannot be saved without resetting");
            Method reset = stateType.getDeclaredMethod("resetDraft");
            reset.setAccessible(true);
            reset.invoke(state);
            ItemStack draft = (ItemStack) build.invoke(state);
            assertTrue(CompositeWildcardPatternState.isCurrentConfiguration(draft));
            assertEquals(4, CompositeWildcardPatternState.getFixedInputs(draft).size());
            assertTrue(CompositeWildcardPatternState.getFixedInputs(draft).stream().allMatch(java.util.Objects::isNull));
            assertEquals(before, old.getTagCompound(), "Closing without saving retains the old eight slots");
        }

        private static EntityPlayerMP player(ItemStack pattern) throws Exception {
            Class<?> factoryType = Class.forName("sun.reflect.ReflectionFactory");
            Object factory = factoryType.getMethod("getReflectionFactory").invoke(null);
            Constructor<?> constructor = (Constructor<?>) factoryType.getMethod(
                "newConstructorForSerialization", Class.class, Constructor.class)
                .invoke(factory, EntityPlayerMP.class, Object.class.getDeclaredConstructor());
            constructor.setAccessible(true);
            // Only inventory-backed GUI construction is tested, without starting a world/server.
            EntityPlayerMP player = (EntityPlayerMP) constructor.newInstance();
            player.inventory = new InventoryPlayer(player);
            player.inventory.mainInventory[0] = pattern;
            return player;
        }

        private static ItemStack pattern() throws Exception {
            Item item = new Item();
            Method register = Item.itemRegistry.getClass().getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
            register.setAccessible(true);
            register.invoke(Item.itemRegistry, 32020, "compact_gui_test:pattern", item);
            ItemStack pattern = new ItemStack(item);
            CompositeWildcardPatternState.resetConfiguration(pattern);
            return pattern;
        }
    }
}
