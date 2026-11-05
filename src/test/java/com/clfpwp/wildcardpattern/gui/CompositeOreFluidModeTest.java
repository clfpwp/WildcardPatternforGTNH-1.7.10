package com.clfpwp.wildcardpattern.gui;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;

import com.gtnewhorizons.modularui.api.drawable.IDrawable;
import com.gtnewhorizons.modularui.api.drawable.Text;
import com.gtnewhorizons.modularui.api.screen.ModularWindow;
import com.gtnewhorizons.modularui.api.widget.Widget;
import com.gtnewhorizons.modularui.common.widget.ButtonWidget;
import com.gtnewhorizons.modularui.common.widget.textfield.TextFieldWidget;
import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator;
import com.clfpwp.wildcardpattern.crafting.WildcardPatternEntry;
import com.clfpwp.wildcardpattern.item.CompositeMoltenInput;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

/** Exercises the actual two-mode button, text commits and NEI drop callbacks. */
class CompositeOreFluidModeTest {

    @Test
    void modeButtonHasOnlyNameAndOreStatesAndReadsOldMoltenConfigurations() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "modeCycle");
    }

    @Test
    void oreRulesSelectInputKindWithoutMixingItemCountsAndFluidUnits() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "typedRules");
    }

    @Test
    void fluidAndItemDropsCanReplaceEachOtherInsideTheSameOreMode() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "alternatingKinds");
    }

    @Test
    void ambiguousAndEmptyOreRulesStayItemsAndOrdinaryFluidsAreRejected() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "invalidAndAmbiguous");
    }

    public static class Probe extends CompositeRuleIconLifecycleTest.Probe {
        public static void modeCycle() throws Exception {
            Ui ui = new Ui(pattern());
            ui.assertMode(false);
            ui.clickMode();
            ui.assertMode(true);
            assertFalse(ui.fluidInput());
            ui.clickMode();
            ui.assertMode(false);
            assertFalse(ui.fluidInput(), "Ore must cycle directly to Name, never to a third fluid mode");

            ItemStack old = pattern();
            CompositeWildcardPatternState.setWildcardOutput(old,
                CompositeWildcardRuleEditing.fromDroppedStack(new ItemStack(item("plate"), 1, 5)));
            CompositeWildcardPatternState.setFixedInputs(old,
                Collections.singletonList(new ItemStack(item("plate"), 17, 5)));
            CompositeWildcardPatternState.setMoltenInput(old,
                CompositeMoltenInput.of("*Copper", 288, "B")
                    .withDisplayStack(FixedFluidSupport.newDrop(new FluidStack(molten(), 1))));
            NBTTagCompound before = (NBTTagCompound) old.getTagCompound().copy();
            Ui legacyFluid = new Ui(old);
            legacyFluid.assertMode(true);
            assertTrue(legacyFluid.fluidInput(), "Existing fluid data stays readable until edited");
            assertEquals("*Copper", legacyFluid.input.getText());
            assertEquals(before, old.getTagCompound(), "Opening must not rewrite the template");
            legacyFluid.clickMode();
            legacyFluid.assertMode(false);
            ItemStack itemMode = legacyFluid.build();
            assertNotNull(itemMode);
            assertFalse(itemMode.getTagCompound().hasKey("CompositeMoltenInput"));
            assertTrue(CompositeWildcardPatternState.getWildcardInput(itemMode).isEmpty());
            assertNull(CompositeWildcardPatternState.getWildcardInput(itemMode).getDisplayStack());
            assertEquals("plate*", CompositeWildcardPatternState.getWildcardOutput(itemMode).getMatcher());
            assertEquals(17, CompositeWildcardPatternState.getFixedInputs(itemMode).get(0).stackSize);
        }

        public static void typedRules() throws Exception {
            Ui ui = new Ui(pattern());
            ui.edit("ingot*");
            ui.assertMode(true);
            ui.amount().setText("64");
            ui.amount().onRemoveFocus();
            assertEquals(64, ui.itemEntry().getAmountLong());

            ui.edit(" MoLtEn* ");
            ui.assertMode(true);
            assertTrue(ui.fluidInput());
            assertTrue(ui.unit().isEnabled());
            assertEquals(144, ui.moltenEntry().getAmount());
            assertEquals("144", ui.amount().getText());
            ui.amount().setText("288");
            ui.amount().onRemoveFocus();
            click(ui.unit());
            assertEquals("B", ui.moltenEntry().getUnit());
            assertEquals("0.288", ui.amount().getText());
            ui.edit("ingot*");
            assertFalse(ui.fluidInput());
            assertFalse(ui.unit().isEnabled());
            assertEquals(64, ui.itemEntry().getAmountLong(), "Fluid mB must not become an item count");
            assertEquals("64", ui.amount().getText());
            ui.edit("moltenCopper");
            assertTrue(ui.fluidInput());
            assertEquals(288, ui.moltenEntry().getAmount());
            assertEquals("B", ui.moltenEntry().getUnit());
            assertEquals("0.288", ui.amount().getText());

            Ui autoOre = new Ui(pattern());
            autoOre.edit("molten*");
            autoOre.assertMode(true);
            assertTrue(autoOre.fluidInput(), "A first rule can use the existing automatic Ore selection");
            assertEquals(144, autoOre.moltenEntry().getAmount());
        }

        public static void alternatingKinds() throws Exception {
            Ui ui = new Ui(pattern());
            ui.drop(FixedFluidSupport.newDrop(new FluidStack(molten(), 1000)));
            ui.assertMode(true);
            assertTrue(ui.fluidInput());
            ui.amount().setText("288");
            ui.amount().onRemoveFocus();
            ItemStack source = new ItemStack(item("ingot"), 64, 3);
            ui.drop(source);
            ui.assertMode(true);
            assertFalse(ui.fluidInput());
            assertEquals(1, ui.itemEntry().getAmountLong(), "An ordinary drop retains its existing one-item default");
            assertEquals("1", ui.amount().getText());
            assertEquals(64, source.stackSize);
            assertFalse(ui.unit().isEnabled());
            assertFalse(ui.build().getTagCompound().hasKey("CompositeMoltenInput"));
            ItemStack itemIcon = (ItemStack) get(ui.state, "representativeInput");
            assertSame(item("ingot"), itemIcon.getItem());

            ui.drop(FixedFluidSupport.newDrop(new FluidStack(molten(), 144)));
            ui.assertMode(true);
            assertTrue(ui.fluidInput());
            assertEquals(288, ui.moltenEntry().getAmount(), "Returning to a fluid keeps the last configured mB");
            ItemStack built = ui.build();
            ItemStack restored = pattern();
            CompositeWildcardPatternState.applyConfig(restored, CompositeWildcardPatternState.exportConfig(built));
            Ui reopened = new Ui(restored);
            reopened.assertMode(true);
            assertTrue(reopened.fluidInput());
            assertSame(molten(), FixedFluidSupport.getFluid((ItemStack) get(reopened.state, "representativeInput")).getFluid());
            assertEquals(288, reopened.moltenEntry().getAmount());
        }

        public static void invalidAndAmbiguous() throws Exception {
            Ui ui = new Ui(pattern());
            ui.drop(FixedFluidSupport.newDrop(new FluidStack(molten(), 144)));
            NBTTagCompound before = (NBTTagCompound) ui.build().getTagCompound().copy();
            Field acid = CompositeFixedFluidTest.Probe.class.getDeclaredField("acid");
            acid.setAccessible(true);
            ui.drop(FixedFluidSupport.newDrop(new FluidStack((Fluid) acid.get(null), 1000)));
            assertEquals(before, ui.build().getTagCompound(), "An ordinary fluid cannot silently replace the rule");
            Set<String> ores = new HashSet<>(Arrays.asList(OreDictionary.getOreNames()));
            for (String rule : Arrays.asList("*Copper", "", "*", "**", "?", "*?*")) {
                ui.edit(rule);
                ui.assertMode(true);
                assertFalse(ui.fluidInput(), "Only an explicit molten prefix selects a new fluid rule: " + rule);
                assertFalse(ui.unit().isEnabled());
                assertFalse(ui.build().getTagCompound().hasKey("CompositeMoltenInput"));
                assertNull(get(ui.state, "cachedPatterns"), "Editing must not auto-expand for classification");
                if (!rule.equals("*Copper")) {
                    assertTrue(CompositeWildcardPatternGenerator.generatePreviewPatterns(ui.build()).isEmpty());
                }
            }
            assertEquals(ores, new HashSet<>(Arrays.asList(OreDictionary.getOreNames())));
        }

        private static final class Ui {
            final Object delegate;
            final Object state;
            final ModularWindow widgets;
            final WildcardEntryDropTextField input;

            Ui(ItemStack held) throws Exception {
                Class<?> type = Class.forName(CompositeRuleIconLifecycleTest.Probe.class.getName() + "$Ui");
                Constructor<?> constructor = type.getDeclaredConstructor(ItemStack.class);
                constructor.setAccessible(true);
                this.delegate = constructor.newInstance(held);
                this.state = get(delegate, "state");
                this.widgets = (ModularWindow) get(delegate, "widgets");
                this.input = (WildcardEntryDropTextField) get(delegate, "input");
            }

            void edit(String text) { input.setText(text); input.onRemoveFocus(); }
            void drop(ItemStack stack) { assertTrue(input.handleDragAndDrop(stack, 0)); input.onRemoveFocus(); }
            boolean fluidInput() throws Exception { return (boolean) get(state, "moltenMode"); }
            WildcardPatternEntry itemEntry() throws Exception { return (WildcardPatternEntry) get(state, "inputEntry"); }
            CompositeMoltenInput moltenEntry() throws Exception { return (CompositeMoltenInput) get(state, "moltenInput"); }
            ItemStack build() throws Exception { return (ItemStack) invoke(state, "buildStack"); }
            ButtonWidget mode() { return (ButtonWidget) widget(173, 19, ButtonWidget.class); }
            ButtonWidget unit() { return (ButtonWidget) widget(173, 39, ButtonWidget.class); }
            TextFieldWidget amount() { return (TextFieldWidget) widget(52, 39, TextFieldWidget.class); }
            void clickMode() throws Exception { click(mode()); }

            Widget widget(int x, int y, Class<?> kind) {
                return widgets.getChildren().stream().filter(widget -> kind.isInstance(widget)
                    && widget.getPos().x == x && widget.getPos().y == y).findFirst().orElseThrow(AssertionError::new);
            }

            @SuppressWarnings("unchecked")
            void assertMode(boolean ore) throws Exception {
                String expected = ore ? "gui.wildcardpattern.mode_oredict" : "gui.wildcardpattern.mode_name";
                Method key = state.getClass().getDeclaredMethod("getEntryModeKey", boolean.class);
                key.setAccessible(true);
                assertEquals(expected, key.invoke(state, true));
                // Inspect the actual configured drawables without running the animated hover wrapper,
                // which needs a live client cursor/context absent from this isolated fixture.
                Field background = Widget.class.getDeclaredField("background");
                background.setAccessible(true);
                IDrawable[] configured = ((Supplier<IDrawable[]>) background.get(mode())).get();
                String actual = Arrays.stream(configured).filter(Text.class::isInstance)
                    .map(Text.class::cast).map(Text::getRawText).findFirst().orElseThrow(AssertionError::new);
                assertEquals(StatCollector.translateToLocal(expected), actual, "The actual rendered mode label has only two choices");
            }
        }

        private static ItemStack pattern() throws Exception {
            Method method = CompositeRuleIconLifecycleTest.Probe.class.getDeclaredMethod("pattern");
            method.setAccessible(true);
            return (ItemStack) method.invoke(null);
        }

        private static Item item(String name) throws Exception {
            Field field = CompositeRuleIconLifecycleTest.Probe.class.getDeclaredField(name);
            field.setAccessible(true);
            return (Item) field.get(null);
        }

        private static Fluid molten() throws Exception {
            Field field = CompositeRuleIconLifecycleTest.Probe.class.getDeclaredField("molten");
            field.setAccessible(true);
            return (Fluid) field.get(null);
        }

        private static Object get(Object target, String name) throws Exception {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        }

        private static Object invoke(Object target, String name) throws Exception {
            Method method = target.getClass().getDeclaredMethod(name);
            method.setAccessible(true);
            return method.invoke(target);
        }

        @SuppressWarnings("unchecked")
        private static void click(ButtonWidget widget) throws Exception {
            Field action = ButtonWidget.class.getDeclaredField("clickAction");
            action.setAccessible(true);
            ((BiConsumer<Widget.ClickData, Widget>) action.get(widget)).accept(null, widget);
        }
    }
}
