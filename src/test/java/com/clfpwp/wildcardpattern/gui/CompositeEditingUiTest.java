package com.clfpwp.wildcardpattern.gui;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.lwjgl.input.Keyboard;

import com.gtnewhorizons.modularui.api.screen.ModularWindow;
import com.gtnewhorizons.modularui.api.widget.Widget;
import com.gtnewhorizons.modularui.common.widget.textfield.TextFieldWidget;
import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;
import com.clfpwp.wildcardpattern.crafting.CompositeMoltenPatternValidator;
import com.clfpwp.wildcardpattern.crafting.CompositeRecipeExclusions;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator.GeneratedPattern;
import com.clfpwp.wildcardpattern.crafting.WildcardPatternEntry;
import com.clfpwp.wildcardpattern.item.CompositeMoltenInput;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

class CompositeEditingUiTest {

    @Test void outputUsesItsOwnFluidQuantityUnitAndTwoStateMode() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "outputFluid");
    }

    @Test void deletingAndRestoringAValidationSnapshotOnlyChangesTheDraft() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "validationDraft");
    }

    @Test void searchAcceptsCommittedUnicodeWithoutDuplicatingPhysicalAscii() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "textBridge");
    }

    @Test void fullDedupeAliasesAreSearchableBeforeDisplayClipping() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "dedupeAliases");
    }

    @Test void focusedSearchBalancesTheOptionalInputServiceAndKeepsImeConfirmationFocused() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "focusLifecycle");
    }

    @Test void savedExclusionsStayVisibleAndRestorableAfterChangingToItemRules() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "oldExclusionRecovery");
    }

    public static class Probe extends CompositeRuleIconLifecycleTest.Probe {
        public static void outputFluid() throws Exception {
            Ui ui = new Ui(pattern());
            ui.input.handleDragAndDrop(new ItemStack(item("ingot"), 1, 3), 0);
            ui.output.handleDragAndDrop(new ItemStack(item("plate"), 1, 5), 0);
            ((WildcardPatternEntry) get(ui.state, "outputEntry")).setAmount(64);
            ui.output.handleDragAndDrop(drop(), 0);
            assertFalse((boolean) get(ui.state, "moltenMode"));
            assertTrue((boolean) get(ui.state, "moltenOutputMode"));
            assertEquals("molten*", ui.output.getText());
            assertEquals("144", ui.amount(false).getText());
            ui.amount(false).setText("288");
            ui.amount(false).onRemoveFocus();
            CompositeMoltenInput output = (CompositeMoltenInput) get(ui.state, "moltenOutput");
            assertEquals(288, output.getAmount());
            ItemStack draft = (ItemStack) invoke(ui.state, "buildStack");
            assertNotNull(draft);
            assertTrue(CompositeWildcardPatternState.hasMoltenOutput(draft));
            assertEquals(288, CompositeWildcardPatternState.getMoltenOutput(draft).getAmount());
            assertEquals(1, CompositeWildcardPatternState.getWildcardInput(draft).getAmountLong());
            ui.output.setText("plate*");
            ui.output.onRemoveFocus();
            assertFalse((boolean) get(ui.state, "moltenOutputMode"));
            assertEquals("64", ui.amount(false).getText(), "Fluid mB must not replace the independent item count");
            ui.output.setText("moltenCopper");
            ui.output.onRemoveFocus();
            assertEquals(288, ((CompositeMoltenInput) get(ui.state, "moltenOutput")).getAmount());
            ui.input.handleDragAndDrop(drop(), 0);
            assertNull(invoke(ui.state, "buildStack"), "Two fluid wildcard sides must not save a runnable draft");
            assertFalse((boolean) invoke(ui.state, "canValidate"));
        }

        @SuppressWarnings("unchecked")
        public static void validationDraft() throws Exception {
            ItemStack held = pattern();
            Ui ui = new Ui(held);
            ui.input.handleDragAndDrop(drop(), 0);
            ui.output.handleDragAndDrop(new ItemStack(item("plate"), 1, 5), 0);
            ItemStack draft = (ItemStack) invoke(ui.state, "buildStack");
            NBTTagCompound before = (NBTTagCompound) held.getTagCompound().copy();
            GeneratedPattern generated = generated(drop(), new ItemStack(item("plate"), 1, 5));
            List<CompositeMoltenPatternValidator.ValidationRow> rows =
                (List<CompositeMoltenPatternValidator.ValidationRow>) get(ui.state, "validationRows");
            rows.addAll(CompositeMoltenPatternValidator.validate(Collections.singletonList(generated),
                new CompositeMoltenPatternValidator.Snapshot(Collections.emptyList(), Collections.emptyList())).rows);
            NBTTagCompound signature = CompositeWildcardPatternWindow.normalizedGenerationConfig(
                CompositeWildcardPatternState.exportConfig(draft));
            set(ui.state, "pendingValidationConfiguration", CompositeWildcardPatternWindow.rawGenerationConfig(signature));
            set(ui.state, "observedConfiguration", CompositeWildcardPatternWindow.rawGenerationConfig(signature));
            set(ui.state, "cachedConfiguration", signature);
            List<GeneratedPattern> raw = Collections.singletonList(generated);
            set(ui.state, "cachedRawPatterns", raw);
            set(ui.state, "cachedPatterns", raw);
            invoke(ui.state, "refreshValidationView");
            invoke(ui.state, "toggleValidationRecipe", new Class<?>[] { int.class }, 0);
            assertFalse((boolean) get(ui.state, "validationStale"));
            assertEquals(1, get(ui.state, "removedValidationCount"));
            assertTrue(CompositeRecipeExclusions.isExcluded((ItemStack) invoke(ui.state, "buildStack"), generated));
            assertEquals(before, held.getTagCompound(), "Deletion must remain a draft until Save");
            assertSame(raw, get(ui.state, "cachedRawPatterns"), "Deletion cannot regenerate candidates or recipes");
            set(ui.state, "showRemovedValidation", true);
            invoke(ui.state, "refreshValidationView");
            invoke(ui.state, "toggleValidationRecipe", new Class<?>[] { int.class }, 0);
            assertEquals(0, get(ui.state, "removedValidationCount"));
            assertFalse(CompositeRecipeExclusions.isExcluded((ItemStack) invoke(ui.state, "buildStack"), generated));
            set(ui.state, "moltenInput", CompositeMoltenInput.of("molten*", 288, "mB"));
            invoke(ui.state, "refreshActivePage");
            assertTrue((boolean) get(ui.state, "validationStale"));
            assertFalse((boolean) invoke(ui.state, "canEditValidationRow", new Class<?>[] { int.class }, 0));
        }

        public static void textBridge() {
            assertTrue(CompositeSearchTextField.suppressPhysicalText('a', Keyboard.KEY_A, false));
            assertTrue(CompositeSearchTextField.suppressPhysicalText('1', Keyboard.KEY_1, false));
            assertFalse(CompositeSearchTextField.suppressPhysicalText('铝', Keyboard.KEY_NONE, false));
            assertFalse(CompositeSearchTextField.suppressPhysicalText('a', Keyboard.KEY_NONE, false));
            assertFalse(CompositeSearchTextField.suppressPhysicalText((char) 22, Keyboard.KEY_V, true));
            assertFalse(CompositeSearchTextField.suppressPhysicalText('\r', Keyboard.KEY_RETURN, false));
            assertFalse(CompositeSearchTextField.suppressPhysicalText((char) 27, Keyboard.KEY_ESCAPE, false));
            assertFalse(CompositeSearchTextField.suppressPhysicalText('\0', Keyboard.KEY_LEFT, false));
        }

        public static void oldExclusionRecovery() throws Exception {
            ItemStack held = pattern();
            GeneratedPattern generated = generated(drop(), new ItemStack(item("plate"), 1, 5));
            NBTTagCompound known = CompositeRecipeExclusions.keyFor(generated);
            NBTTagCompound missing = (NBTTagCompound) known.copy();
            missing.getCompoundTag("Output").setString("Name", "missing_registry:old_output");
            CompositeRecipeExclusions.set(held, java.util.Arrays.asList(known, missing));
            Ui first = new Ui(held);
            ItemStack saved = (ItemStack) invoke(first.state, "buildStack");
            assertEquals(2, CompositeRecipeExclusions.read(saved).size());
            Ui reopened = new Ui(saved);
            reopened.input.handleDragAndDrop(new ItemStack(item("ingot"), 1, 3), 0);
            reopened.output.handleDragAndDrop(new ItemStack(item("plate"), 1, 5), 0);
            assertFalse((boolean) invoke(reopened.state, "canValidate"));
            assertTrue((boolean) invoke(reopened.state, "canOpenValidation"));
            NBTTagCompound before = (NBTTagCompound) saved.getTagCompound().copy();
            invoke(reopened.state, "openValidation");
            assertTrue((boolean) get(reopened.state, "showRemovedValidation"));
            assertEquals(2, get(reopened.state, "removedValidationCount"));
            assertNull(invoke(reopened.state, "getValidationRow", new Class<?>[] { int.class }, 0));
            assertNotEquals("", invoke(reopened.state, "getValidationInput", new Class<?>[] { int.class }, 0));
            String fallback = (String) invoke(reopened.state, "getResultText", new Class<?>[] {
                Class.forName(CompositeWildcardPatternWindow.class.getName() + "$Page"), int.class, boolean.class },
                page("VALIDATION"), 1, true);
            assertTrue(fallback.contains("missing_registry:old_output"));
            set(reopened.state, "validationStale", true);
            assertTrue((boolean) invoke(reopened.state, "canEditValidationRow", new Class<?>[] { int.class }, 1),
                "Restoring an old exclusion does not rely on a current recipe verdict");
            invoke(reopened.state, "toggleValidationRecipe", new Class<?>[] { int.class }, 1);
            assertEquals(1, CompositeRecipeExclusions.read((ItemStack) invoke(reopened.state, "buildStack")).size());
            invoke(reopened.state, "toggleValidationRecipe", new Class<?>[] { int.class }, 0);
            assertTrue(CompositeRecipeExclusions.read((ItemStack) invoke(reopened.state, "buildStack")).isEmpty());
            assertEquals(before, saved.getTagCompound(), "Restoration is a draft edit until Save");
            assertNull(get(reopened.state, "cachedRawPatterns"), "Recovery cannot scan material or recipe tables");
        }

        @SuppressWarnings({ "rawtypes", "unchecked" })
        private static Object page(String name) throws Exception {
            return Enum.valueOf((Class) Class.forName(CompositeWildcardPatternWindow.class.getName() + "$Page"), name);
        }

        public static void focusLifecycle() {
            CountingInputService service = new CountingInputService(true);
            List<String> changes = new ArrayList<>();
            SearchField field = new SearchField(changes::add, service);
            field.setText("");
            field.focus();
            field.onScreenUpdate();
            field.onScreenUpdate();
            assertEquals(1, service.begins);
            field.onKeyPressed('a', Keyboard.KEY_A);
            assertEquals("", field.getText(), "Physical ASCII must wait for its committed text event");
            field.onKeyPressed('a', Keyboard.KEY_NONE);
            field.onKeyPressed('铝', Keyboard.KEY_NONE);
            assertEquals("a铝", field.getText());
            assertEquals("a铝", changes.get(changes.size() - 1), "Searching updates before focus loss");
            field.onKeyPressed('\r', Keyboard.KEY_RETURN);
            assertTrue(field.focused, "IME candidate confirmation cannot close the text input session");
            field.onKeyPressed('锭', Keyboard.KEY_NONE);
            assertEquals("a铝锭", field.getText());
            field.onKeyPressed((char) 27, Keyboard.KEY_ESCAPE);
            assertFalse(field.focused);
            assertEquals(1, service.ends);
            field.focus();
            field.onPause();
            assertEquals(2, service.ends);
            field.onScreenUpdate();
            assertEquals(2, service.begins, "A paused window cannot reacquire the shared input service");
            field.onResume();
            field.onScreenUpdate();
            assertEquals(3, service.begins);
            field.setEnabled(false);
            field.onScreenUpdate();
            assertEquals(3, service.ends, "Hidden/disabled page fields must release text input");
            field.onDestroy();
            assertEquals(3, service.ends, "Destroy must not end a session twice");
            CountingInputService missing = new CountingInputService(false);
            SearchField fallback = new SearchField(value -> {}, missing);
            fallback.focus();
            fallback.onKeyPressed('z', Keyboard.KEY_Z);
            assertEquals("z", fallback.getText(), "Without the optional API the original input path remains active");
            fallback.onDestroy();
            assertEquals(0, missing.ends);
        }

        private static final class CountingInputService implements CompositeSearchTextField.TextInputService {
            final boolean available;
            int begins;
            int ends;
            CountingInputService(boolean available) { this.available = available; }
            @Override public boolean begin() { this.begins++; return this.available; }
            @Override public void end() { this.ends++; }
        }

        private static final class SearchField extends CompositeSearchTextField {
            boolean focused;
            SearchField(java.util.function.Consumer<String> listener, TextInputService service) {
                super(listener, service);
                setSynced(false, false);
            }
            void focus() { shouldGetFocus(); this.focused = true; }
            @Override public boolean isFocused() { return this.focused; }
            @Override public void removeFocus() { this.focused = false; onRemoveFocus(); }
            @Override protected boolean hasTextControlDown() { return false; }
        }

        @SuppressWarnings("unchecked")
        public static void dedupeAliases() throws Exception {
            Ui ui = new Ui(pattern());
            Class<?> rowClass = Class.forName(CompositeWildcardPatternWindow.class.getName() + "$DedupeRow");
            Constructor<?> ctor = rowClass.getDeclaredConstructor(String.class, String.class, String.class,
                boolean.class, boolean.class, int.class, String.class);
            ctor.setAccessible(true);
            Object row = ctor.newInstance("Aluminium", null, "ingotAluminium", false, true, 0, "moltenAluminium");
            set(row, "inputText", "熔融铝 144 mB");
            set(row, "outputText", "1x铝锭");
            set(row, "inputDetail", "moltenAluminium");
            set(row, "outputDetail", "ingotAluminium [gregtech]");
            assertTrue((boolean) invoke(row, "matches", new Class<?>[] { ui.state.getClass(), String.class }, ui.state, "熔融铝"));
            assertTrue((boolean) invoke(row, "matches", new Class<?>[] { ui.state.getClass(), String.class }, ui.state, "铝锭"));
            assertTrue((boolean) invoke(row, "matches", new Class<?>[] { ui.state.getClass(), String.class }, ui.state, "ingotAluminium"));
            assertEquals("ingotAluminium [gregtech]", invoke(row, "getDisplayLine", new Class<?>[] { int.class }, 3));
            ((List<Object>) get(ui.state, "allDedupeRows")).add(row);
            set(ui.state, "dedupeSearch", "铝锭");
            invoke(ui.state, "filterDedupe");
            assertEquals(1, ((List<?>) get(ui.state, "dedupeRows")).size());
            set(ui.state, "dedupeSearch", "不存在的物品");
            invoke(ui.state, "filterDedupe");
            assertTrue(((List<?>) get(ui.state, "dedupeRows")).isEmpty());
            assertNull(get(ui.state, "cachedRawPatterns"), "Searching prepared aliases must not expand materials");
        }

        private static final class Ui {
            final Object state;
            final ModularWindow widgets;
            final WildcardEntryDropTextField input;
            final WildcardEntryDropTextField output;
            Ui(ItemStack held) throws Exception {
                Class<?> type = Class.forName(CompositeRuleIconLifecycleTest.Probe.class.getName() + "$Ui");
                Constructor<?> ctor = type.getDeclaredConstructor(ItemStack.class);
                ctor.setAccessible(true);
                Object ui = ctor.newInstance(held);
                this.state = get(ui, "state");
                this.widgets = (ModularWindow) get(ui, "widgets");
                this.input = (WildcardEntryDropTextField) get(ui, "input");
                this.output = (WildcardEntryDropTextField) get(ui, "output");
            }
            TextFieldWidget amount(boolean input) {
                return (TextFieldWidget) widgets.getChildren().stream().filter(widget -> widget instanceof TextFieldWidget
                    && widget.getPos().x == 52 && widget.getPos().y == (input ? 39 : 81)).findFirst().orElseThrow(AssertionError::new);
            }
        }
        private static GeneratedPattern generated(ItemStack input, ItemStack output) throws Exception {
            Constructor<GeneratedPattern> ctor = GeneratedPattern.class.getDeclaredConstructor(String.class, List.class, ItemStack.class);
            ctor.setAccessible(true);
            return ctor.newInstance("Copper", Collections.singletonList(input), output);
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
        private static ItemStack drop() throws Exception {
            Field field = CompositeRuleIconLifecycleTest.Probe.class.getDeclaredField("molten");
            field.setAccessible(true);
            return FixedFluidSupport.newDrop(new FluidStack((Fluid) field.get(null), 144));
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
            return invoke(target, name, new Class<?>[0]);
        }
        private static Object invoke(Object target, String name, Class<?>[] types, Object... args) throws Exception {
            Method method = target.getClass().getDeclaredMethod(name, types);
            method.setAccessible(true);
            return method.invoke(target, args);
        }
    }
}
