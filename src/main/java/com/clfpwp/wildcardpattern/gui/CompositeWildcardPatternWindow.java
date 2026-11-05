package com.clfpwp.wildcardpattern.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.gtnewhorizons.modularui.api.ModularUITextures;
import com.gtnewhorizons.modularui.api.drawable.IDrawable;
import com.gtnewhorizons.modularui.api.drawable.ItemDrawable;
import com.gtnewhorizons.modularui.api.drawable.FluidDrawable;
import com.gtnewhorizons.modularui.api.drawable.Text;
import com.gtnewhorizons.modularui.api.drawable.shapes.Rectangle;
import com.gtnewhorizons.modularui.api.math.Alignment;
import com.gtnewhorizons.modularui.api.screen.ModularWindow;
import com.gtnewhorizons.modularui.api.screen.UIBuildContext;
import com.gtnewhorizons.modularui.api.widget.Widget;
import com.gtnewhorizons.modularui.common.widget.ButtonWidget;
import com.gtnewhorizons.modularui.common.widget.DrawableWidget;
import com.gtnewhorizons.modularui.common.widget.TextWidget;
import com.gtnewhorizons.modularui.common.widget.textfield.TextFieldWidget;
import com.clfpwp.wildcardpattern.compat.GTCompat;
import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;
import com.clfpwp.wildcardpattern.compat.NechSearchCompat;
import com.clfpwp.wildcardpattern.crafting.CompositeMoltenRecipeExpander;
import com.clfpwp.wildcardpattern.crafting.CompositeRecipeExclusions;
import com.clfpwp.wildcardpattern.crafting.CompositeMoltenPatternValidator;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator;
import com.clfpwp.wildcardpattern.crafting.WildcardPatternEntry;
import com.clfpwp.wildcardpattern.item.CompositeMoltenInput;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;
import com.clfpwp.wildcardpattern.item.WildcardPatternConfig;
import com.clfpwp.wildcardpattern.network.MessageUpdateCompositeWildcardConfig;
import com.clfpwp.wildcardpattern.network.WildcardNetwork;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.objects.ItemData;
import gregtech.api.util.GTOreDictUnificator;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.oredict.OreDictionary;

public final class CompositeWildcardPatternWindow {

    private static final int BODY_X = 24;
    private static final int BODY_WIDTH = 195;
    private static final int GUI_WIDTH = BODY_X + BODY_WIDTH;
    private static final int GUI_HEIGHT = 250;
    private static final int FIXED_INPUTS = CompositeWildcardPatternState.MAX_FIXED_INPUTS;
    private static final int PREVIEW_LINES = 5;
    private static final int VALIDATION_LINES = 4;
    private static final int DEDUPE_LINES = 3;
    private static final int EXCLUDE_LINES = 6;
    private static final int ENTRY_TEXT_WIDTH = 118;
    private static final int ENTRY_MODE_X = ENTRY_TEXT_WIDTH + 3;
    private static final int ENTRY_MODE_WIDTH = 39;
    private static final int ENTRY_AMOUNT_X = 0;
    private static final int ENTRY_AMOUNT_WIDTH = 118;

    private static final int FIELD_TEXT_COLOR = 0xFFFFFFFF;
    private static final int BUTTON_TEXT_COLOR = 0xFFFFFFFF;
    private static final int LABEL_COLOR = 0xFF404040;

    private CompositeWildcardPatternWindow() {}

    public static ModularWindow createWindow(UIBuildContext buildContext, EntityPlayer player, int slot) {
        WindowState state = new WindowState(player, slot);
        ModularWindow.Builder builder = ModularWindow.builder(GUI_WIDTH, GUI_HEIGHT);
        builder.setBackground(new IDrawable[0]);
        DrawableWidget body = new DrawableWidget();
        body.setPos(BODY_X, 0);
        body.setSize(BODY_WIDTH, GUI_HEIGHT);
        body.setDrawable(CompositeUiTextures.BODY);
        body.setDebugLabel("composite:BODY");
        builder.widget(body);

        addHeader(builder, state);
        addMainPage(builder, state);
        addPreviewPage(builder, state);
        addExcludePage(builder, state);
        addDedupePage(builder, state);
        addValidationPage(builder, state);
        DrawableWidget ticker = new DrawableWidget();
        ticker.setSize(0, 0);
        ticker.setTicker(widget -> {
            if (widget.isClient()) state.runPendingValidation();
        });
        builder.widget(ticker);

        return builder.build();
    }

    private static String pageTitle(WindowState state) {
        return tr(state.validationPage ? "gui.composite_wildcardpattern.validation_page"
            : state.dedupePage ? "gui.composite_wildcardpattern.dedupe_page"
            : state.excludePage ? "gui.wildcardpattern.exclude_page"
            : state.previewPage ? "gui.composite_wildcardpattern.preview_page"
            : "gui.composite_wildcardpattern.title");
    }

    private static void addHeader(ModularWindow.Builder builder, WindowState state) {
        TextWidget title = new TextWidget("");
        title.setPos(BODY_X + 8, 6);
        title.setSize(180, 10);
        title.setDefaultColor(LABEL_COLOR);
        title.setTextAlignment(Alignment.CenterLeft);
        title.setStringSupplier(() -> fitText(pageTitle(state), 180));
        title.dynamicTooltip(() -> java.util.Arrays.asList(pageTitle(state), tr(
            state.currentPage() == Page.MAIN ? "gui.composite_wildcardpattern.drag_hint"
                : "gui.composite_wildcardpattern.preview_hint")));
        title.setDebugLabel("composite:HEADER");
        builder.widget(title);
    }

    private static void addMainPage(ModularWindow.Builder builder, WindowState state) {
        addRuleDisplaySlot(builder, state, true, 7, 19);
        addRuleDisplaySlot(builder, state, false, 7, 61);
        addClippedText(builder, state, Page.MAIN, 8, 43, 18,
            () -> tr("gui.composite_wildcardpattern.input_short"));
        addClippedText(builder, state, Page.MAIN, 8, 85, 18,
            () -> tr("gui.composite_wildcardpattern.output_short"));
        EntryCellRefs inputRef = addEntryCell(builder, state, Page.MAIN, state.wildcardInput, true, 28, 19);
        EntryCellRefs outputRef = addEntryCell(builder, state, Page.MAIN, state.wildcardOutput, false, 28, 61);
        List<FixedCellRefs> fixedRefs = new ArrayList<>();
        ButtonWidget multiply = button("gui.wildcardpattern.multiply_short");
        multiply.setPos(170, 81);
        multiply.setSize(18, 16);
        multiply.setOnClick((clickData, widget) -> {
            if (state.legacyConfiguration || !state.areInputAmountsValid()) return;
            if (clickData.mouseButton == 1) state.divideAll();
            else state.multiplyAll();
            inputRef.updateAmount();
            outputRef.updateAmount();
            for (FixedCellRefs ref : fixedRefs) ref.update();
        });
        addPageWidget(builder, state, multiply, Page.MAIN);
        ButtonWidget inputMultiply = button("gui.wildcardpattern.multiply_short");
        inputMultiply.setPos(170, 39);
        inputMultiply.setSize(18, 16);
        inputMultiply.setOnClick((clickData, widget) -> {
            if (state.legacyConfiguration || !state.areInputAmountsValid()) return;
            if (clickData.mouseButton == 1) state.divideAll(); else state.multiplyAll();
            inputRef.updateAmount(); outputRef.updateAmount();
            for (FixedCellRefs ref : fixedRefs) ref.update();
        });
        addPageWidget(builder, state, inputMultiply, Page.MAIN);
        addSeparator(builder, state, 7, 103, 181, 2, Page.MAIN);
        addClippedText(builder, state, Page.MAIN, 8, 108, 50,
            () -> tr("gui.composite_wildcardpattern.fixed_inputs"));
        for (int index = 0; index < FIXED_INPUTS; index++) {
            fixedRefs.add(addFixedInputCell(builder, state, index, 7, 120 + index * 29));
        }
        TextWidget status = addClippedText(builder, state, Page.MAIN, 8, 238, 180,
            state::getMainStatus);
        status.dynamicTooltip(() -> java.util.Collections.singletonList(state.getMainStatus()));

        addTexturedToolbarButton(builder, state, 1, CompositeToolbarTextures.EXCLUDE, () -> true,
            () -> tr("gui.composite_wildcardpattern.exclude_short"),
            (clickData, widget) -> { if (!state.legacyConfiguration) state.openExcludeEditor(); });
        addTexturedToolbarButton(builder, state, 2, CompositeToolbarTextures.DEDUPE, () -> true,
            () -> tr("gui.composite_wildcardpattern.dedupe_page"),
            (clickData, widget) -> { if (!state.legacyConfiguration) state.openDedupe(); });
        addTexturedToolbarButton(builder, state, 3, CompositeToolbarTextures.VALIDATE, state::canOpenValidation,
            () -> tr("gui.composite_wildcardpattern.validate"),
            (clickData, widget) -> { if (state.canOpenValidation()) state.openValidation(); });
        addTexturedToolbarButton(builder, state, 5, CompositeToolbarTextures.CLEAR, () -> true,
            () -> tr("gui.wildcardpattern.clear"), (clickData, widget) -> {
                state.resetDraft();
                state.previewPage = false;
                state.dedupePage = false;
                state.excludePage = false;
                state.validationPage = false;
                state.excludeReturnPreview = false;
                inputRef.clear();
                outputRef.clear();
                for (FixedCellRefs ref : fixedRefs) ref.clear();
                state.refreshActivePage();
            });
        addTexturedToolbarButton(builder, state, 4, CompositeToolbarTextures.PREVIEW, () -> true,
            () -> tr("gui.composite_wildcardpattern.preview_page"),
            (clickData, widget) -> { if (!state.legacyConfiguration) state.openPreview(); });
        addTexturedToolbarButton(builder, state, 0, CompositeToolbarTextures.SAVE, () -> true,
            () -> tr("gui.wildcardpattern.save"),
            (clickData, widget) -> { if (state.save()) widget.getWindow().closeWindow(); });
        ButtonWidget back = button(() -> new IDrawable[] {
            ModularUITextures.VANILLA_BUTTON_NORMAL, ModularUITextures.ARROW_LEFT });
        back.setPos(BODY_X + 8, 233);
        back.setSize(18, 14);
        back.dynamicTooltip(() -> java.util.Collections.singletonList(tr("gui.wildcardpattern.back")));
        back.setOnClick((clickData, widget) -> {
            if (state.excludePage) state.closeExcludeEditor();
            else { state.previewPage = false; state.dedupePage = false; state.validationPage = false; }
        });
        back.setEnabled(widget -> state.currentPage() != Page.MAIN && !state.legacyConfiguration);
        back.setDebugLabel("composite:BACK");
        builder.widget(back);
    }

    private static ButtonWidget addTexturedToolbarButton(ModularWindow.Builder builder, WindowState state, int index,
        CompositeToolbarTextures textures, java.util.function.BooleanSupplier available, Supplier<String> tooltip,
        java.util.function.BiConsumer<Widget.ClickData, Widget> action) {
        ButtonWidget widget = new ButtonWidget();
        widget.setSynced(false, false);
        widget.setBackground(() -> textures.background(widget.isHovering(), available.getAsBoolean()));
        widget.setPlayClickSound(true);
        return configureToolbarButton(builder, state, index, widget, tooltip, action);
    }

    private static ButtonWidget addToolbarButton(ModularWindow.Builder builder, WindowState state, int index,
        Supplier<IDrawable[]> background, Supplier<String> tooltip,
        java.util.function.BiConsumer<Widget.ClickData, Widget> action) {
        return configureToolbarButton(builder, state, index, button(background), tooltip, action);
    }

    private static ButtonWidget configureToolbarButton(ModularWindow.Builder builder, WindowState state, int index,
        ButtonWidget widget, Supplier<String> tooltip,
        java.util.function.BiConsumer<Widget.ClickData, Widget> action) {
        widget.setPos(2, 20 + index * 22);
        widget.setSize(18, 18);
        widget.setOnClick(action);
        widget.dynamicTooltip(() -> java.util.Collections.singletonList(tooltip.get()));
        widget.setEnabled(w -> !state.legacyConfiguration || index == 5);
        widget.setDebugLabel("composite:TOOLBAR");
        builder.widget(widget);
        return widget;
    }

    private static void addRuleDisplaySlot(ModularWindow.Builder builder, WindowState state, boolean input, int x, int y) {
        DrawableWidget slot = new DrawableWidget();
        slot.setPos(x, y);
        slot.setSize(18, 18);
        slot.setDrawable(() -> CompositeUiTextures.slot(state.isFluidRule(input) || FixedFluidSupport.isFluid(
            input ? state.representativeInput : state.representativeOutput)));
        slot.dynamicTooltip(() -> state.ruleRepresentativeTooltip(input));
        addPageWidget(builder, state, slot, Page.MAIN);
        slot.setDebugLabel("composite:RULE_SLOT");
        ItemDrawable item = new ItemDrawable(() -> input ? state.representativeInput : state.representativeOutput);
        FluidDrawable fluid = new FluidDrawable().setFluid(() -> FixedFluidSupport.getFluid(
            input ? state.representativeInput : state.representativeOutput));
        DrawableWidget icon = new DrawableWidget();
        icon.setPos(x + 1, y + 1);
        icon.setSize(16, 16);
        icon.setDrawable(() -> FixedFluidSupport.isFluid(input ? state.representativeInput : state.representativeOutput)
            ? fluid : item);
        icon.dynamicTooltip(() -> state.ruleRepresentativeTooltip(input));
        addPageWidget(builder, state, icon, Page.MAIN);
        icon.setDebugLabel("composite:RULE_ICON");
    }

    private static EntryCellRefs addEntryCell(
        ModularWindow.Builder builder, WindowState state, Page page, EntryRef entryRef,
        boolean input, int x, int y) {
        final TextFieldWidget[] amountRef = { null };
        final WildcardEntryDropTextField[] textRef = new WildcardEntryDropTextField[1];
        WildcardEntryDropTextField text = new WildcardEntryDropTextField(stack -> {
            ItemStack representative;
            if (Loader.isModLoaded("ae2fc")) {
                try {
                    CompositeWildcardRuleEditing.InputDrop dropped = CompositeWildcardRuleEditing.fromDroppedInput(
                        state.getMoltenRule(input), state.isFluidRule(input), stack);
                    if (dropped.isMolten()) {
                        entryRef.set(CompositeWildcardRuleEditing.emptyEntry(entryRef.get(), true));
                        state.setFluidRule(input, true);
                        state.setMoltenRule(input, dropped.moltenInput);
                    } else {
                        state.setFluidRule(input, false);
                        state.setMoltenRule(input, state.getMoltenRule(input).withMatcher(""));
                        entryRef.set(dropped.itemInput);
                    }
                    state.setInvalidMoltenAmount(input, false);
                    representative = dropped.itemInput != null && dropped.itemInput.isEmpty()
                        ? null : dropped.representativeStack;
                    state.setMoltenError(input, "");
                } catch (IllegalArgumentException e) {
                    state.setMoltenError(input, "gui.composite_wildcardpattern.molten_drop_rejected");
                    return;
                }
            } else if (state.isFluidRule(input)) {
                state.setMoltenError(input, "gui.composite_wildcardpattern.molten_dependency_missing");
                return;
            } else {
                entryRef.set(CompositeWildcardRuleEditing.fromDroppedStack(stack));
                representative = entryRef.get().getMatcher().trim().isEmpty() ? null : entryRef.get().getDisplayStack();
                state.setMoltenError(input, "");
            }
            state.refreshActivePage();
            state.setDroppedRepresentative(input, representative);
            if (textRef[0] != null) {
                textRef[0].setText(state.getEntryText(entryRef, input));
                textRef[0].setTextColor(FIELD_TEXT_COLOR);
                textRef[0].markForUpdate();
            }
            if (amountRef[0] != null) {
                amountRef[0].setText(state.getEntryAmount(entryRef, input));
                amountRef[0].setTextColor(FIELD_TEXT_COLOR);
                amountRef[0].markForUpdate();
            }
        }, false) { { renderer.setShadow(true); } };
        textRef[0] = text;
        text.setSynced(false, false);
        text.setSetter(value -> {
            String matcher = value == null ? "" : value.trim();
            if (matcher.equals(state.getEntryText(entryRef, input).trim())) return;
            boolean changed = state.updateEntryMatcher(value, input);
            text.setTextColor(state.isFluidRule(input) && !state.getMoltenRule(input).isValid() ? 0xFFFF5555 : FIELD_TEXT_COLOR);
            if (changed && amountRef[0] != null) {
                amountRef[0].setText(state.getEntryAmount(entryRef, input));
                amountRef[0].setTextColor(FIELD_TEXT_COLOR);
                amountRef[0].markForUpdate();
            }
            state.refreshActivePage();
        });
        text.setText(state.getEntryText(entryRef, input));
        text.setTextColor(state.isFluidRule(input) && !state.getMoltenRule(input).isValid() ? 0xFFFF5555 : FIELD_TEXT_COLOR);
        text.setBackground(CompositeWildcardPatternWindow::fieldBackground);
        text.setTextAlignment(Alignment.CenterLeft);
        text.setMaxLength(80);
        text.setPos(x, y);
        text.setSize(ENTRY_TEXT_WIDTH, 18);
        text.dynamicTooltip(() -> state.getEntryText(entryRef, input).isEmpty() ? java.util.Collections.emptyList()
            : tooltipLines(state.getEntryText(entryRef, input)));
        addPageWidget(builder, state, text, page);

        ButtonWidget mode = button(() -> buttonBackground(state.isFluidRule(input) || entryRef.get().isOreDict(),
            tr(state.getEntryModeKey(input)), BUTTON_TEXT_COLOR));
        mode.setPos(x + ENTRY_MODE_X, y);
        mode.setSize(ENTRY_MODE_WIDTH, 18);
        mode.setOnClick((clickData, widget) -> {
            WildcardPatternEntry entry = entryRef.get();
            state.setMoltenError(input, "");
            if (state.isFluidRule(input)) {
                state.setFluidRule(input, false);
                state.setMoltenRule(input, state.getMoltenRule(input).withMatcher(""));
                state.setInvalidMoltenAmount(input, false);
                entry = CompositeWildcardRuleEditing.emptyEntry(entry, false);
            } else if (entry.isOreDict()) entry.convertToItem();
            else entry = CompositeWildcardRuleEditing.toOreDict(entry);
            entryRef.set(entry);
            text.setText(state.getEntryText(entryRef, input));
            text.setTextColor(FIELD_TEXT_COLOR);
            text.markForUpdate();
            amountRef[0].setText(state.getEntryAmount(entryRef, input));
            amountRef[0].setTextColor(FIELD_TEXT_COLOR);
            amountRef[0].markForUpdate();
            state.refreshActivePage();
        });
        addPageWidget(builder, state, mode, page);

        TextFieldWidget amount = new TextFieldWidget() { { renderer.setShadow(true); } };
        amountRef[0] = amount;
        amount.setSynced(false, false);
        amount.setSetter(value -> {
            if (state.isFluidRule(input)) {
                state.updateMoltenAmount(value, input);
                amount.setTextColor(state.isInvalidMoltenAmount(input) ? 0xFFFF5555 : FIELD_TEXT_COLOR);
            } else entryRef.get().setAmount(parseAmount(value));
            state.refreshActivePage();
        });
        amount.setText(state.getEntryAmount(entryRef, input));
        amount.setTextColor(state.isInvalidMoltenAmount(input) ? 0xFFFF5555 : FIELD_TEXT_COLOR);
        amount.setBackground(CompositeWildcardPatternWindow::fieldBackground);
        amount.setTextAlignment(Alignment.Center);
        amount.setMaxLength(16);
        amount.setPos(x + ENTRY_AMOUNT_X, y + 20);
        amount.setSize(ENTRY_AMOUNT_WIDTH, 16);
        addPageWidget(builder, state, amount, page);
        ButtonWidget unit = button(() -> buttonBackground(false,
            state.isFluidRule(input) ? state.getMoltenRule(input).getUnit() : "", BUTTON_TEXT_COLOR));
        unit.setPos(x + ENTRY_AMOUNT_WIDTH + 3, y + 20);
        unit.setSize(18, 16);
        unit.dynamicTooltip(() -> state.isFluidRule(input)
            ? java.util.Collections.singletonList(tr("gui.composite_wildcardpattern.fluid_unit_hint"))
            : java.util.Collections.emptyList());
        unit.setOnClick((clickData, widget) -> {
            if (!state.isFluidRule(input) || state.isInvalidMoltenAmount(input)) return;
            CompositeMoltenInput rule = state.getMoltenRule(input);
            state.setMoltenRule(input, rule.withUnit("B".equals(rule.getUnit()) ? "mB" : "B"));
            amount.setText(state.getEntryAmount(entryRef, input));
            amount.markForUpdate();
            state.refreshActivePage();
        });
        addPageWidget(builder, state, unit, page);
        unit.setEnabled(widget -> state.currentPage() == page && !state.legacyConfiguration && state.isFluidRule(input));
        return new EntryCellRefs(text, amount, () -> state.getEntryAmount(entryRef, input));
    }

    private static FixedCellRefs addFixedInputCell(ModularWindow.Builder builder, WindowState state, int index, int x, int y) {

        final TextFieldWidget[] amountRef = { null };
        WildcardEntryDropButton drop = new WildcardEntryDropButton(stack -> {
            try {
                state.fixedInputs.set(index, FixedFluidSupport.fromDroppedStack(stack));
                state.resetFixedSlot(index);
            } catch (IllegalArgumentException e) {
                state.invalidFixedFluids[index] = true;
                state.refreshActivePage();
                return;
            }
            state.refreshActivePage();
            if (amountRef[0] != null) {
                amountRef[0].setText(state.getFixedFormattedAmount(index));
                amountRef[0].markForUpdate();
            }
        }, false);
        drop.setSynced(false, false);
        drop.setBackground(() -> CompositeUiTextures.slotBackground(FixedFluidSupport.isFluid(state.fixedInputs.get(index))));
        drop.setPlayClickSound(true);
        drop.setPos(x, y + 9);
        drop.setSize(18, 18);
        drop.dynamicTooltip(() -> {
            if (state.fixedInputs.get(index) == null) return java.util.Collections.emptyList();
            List<String> lines = new ArrayList<>();
            lines.add(state.getFixedLabel(index));
            net.minecraftforge.fluids.FluidStack fluid = FixedFluidSupport.getFluid(state.fixedInputs.get(index));
            if (fluid != null && fluid.tag != null) lines.add(tr("gui.composite_wildcardpattern.fluid_nbt_unsupported"));
            return lines;
        });
        drop.setOnClick((clickData, widget) -> {
            if (clickData.mouseButton == 1) {
                state.fixedInputs.set(index, null);
                state.resetFixedSlot(index);
                state.refreshActivePage();
                if (amountRef[0] != null) {
                    amountRef[0].setText("1");
                    amountRef[0].markForUpdate();
                }
                drop.markForUpdate();
            }
        });
        addPageWidget(builder, state, drop, Page.MAIN);
        drop.setDebugLabel("composite:FIXED_SLOT");
        ItemDrawable item = new ItemDrawable(() -> singleIconStack(state.fixedInputs.get(index)));
        FluidDrawable fluidIcon = new FluidDrawable().setFluid(() -> FixedFluidSupport.getFluid(state.fixedInputs.get(index)));
        DrawableWidget icon = new DrawableWidget();
        icon.setPos(x + 1, y + 10);
        icon.setSize(16, 16);
        icon.setDrawable(() -> FixedFluidSupport.isFluid(state.fixedInputs.get(index)) ? fluidIcon : item);
        // No tooltip on this overlay: the real drop button beneath it owns NEI drag and right-click handling.
        addPageWidget(builder, state, icon, Page.MAIN);
        icon.setDebugLabel("composite:FIXED_ICON");
        TextWidget emptyIndex = addClippedText(builder, state, Page.MAIN, x + 1, y + 13, 16,
            () -> state.fixedInputs.get(index) == null ? Integer.toString(index + 1) : "");
        emptyIndex.setTextAlignment(Alignment.Center);
        emptyIndex.setDefaultColor(LABEL_COLOR);
        emptyIndex.dynamicTooltip(java.util.Collections::emptyList);
        addClippedText(builder, state, Page.MAIN, x + 21, y, 160, () -> state.fixedInputs.get(index) == null
            ? tr("gui.composite_wildcardpattern.fixed_slot_empty") : state.getFixedLabel(index));

        TextFieldWidget amount = new TextFieldWidget() {
            { renderer.setShadow(true); }
        };
        amountRef[0] = amount;
        amount.setSynced(false, false);
        amount.setSetter(value -> {
            ItemStack fixed = state.fixedInputs.get(index);
            if (fixed != null) {
                try {
                    fixed.stackSize = FixedFluidSupport.isFluid(fixed)
                        ? FixedFluidSupport.parseAmount(value, state.fixedUnits.get(index))
                        : (int) Math.min(Integer.MAX_VALUE, parseAmount(value));
                    state.invalidFixedAmounts[index] = false;
                } catch (IllegalArgumentException e) {
                    state.invalidFixedAmounts[index] = true;
                }
                amountRef[0].setTextColor(state.invalidFixedAmounts[index] ? 0xFFFF5555 : FIELD_TEXT_COLOR);
                state.refreshActivePage();
            }
        });
        amount.setText(state.getFixedFormattedAmount(index));
        amount.setTextColor(FIELD_TEXT_COLOR);
        amount.setBackground(CompositeWildcardPatternWindow::fieldBackground);
        amount.setTextAlignment(Alignment.Center);
        amount.setMaxLength(16);
        amount.setPos(x + 21, y + 10);
        amount.setSize(110, 16);
        addPageWidget(builder, state, amount, Page.MAIN);

        ButtonWidget unit = button(() -> buttonBackground(false,
            FixedFluidSupport.isFluid(state.fixedInputs.get(index)) ? state.fixedUnits.get(index) : "", BUTTON_TEXT_COLOR));
        unit.setPos(x + 134, y + 10);
        unit.setSize(26, 16);
        unit.dynamicTooltip(() -> FixedFluidSupport.isFluid(state.fixedInputs.get(index))
            ? java.util.Collections.singletonList(tr("gui.composite_wildcardpattern.fluid_unit_hint"))
            : java.util.Collections.emptyList());
        unit.setOnClick((clickData, widget) -> {
            if (!FixedFluidSupport.isFluid(state.fixedInputs.get(index)) || state.invalidFixedAmounts[index]) return;
            state.fixedUnits.set(index, "B".equals(state.fixedUnits.get(index)) ? "mB" : "B");
            amount.setText(state.getFixedFormattedAmount(index));
            amount.markForUpdate();
            state.refreshActivePage();
        });
        addPageWidget(builder, state, unit, Page.MAIN);
        unit.setEnabled(widget -> state.currentPage() == Page.MAIN && !state.legacyConfiguration
            && FixedFluidSupport.isFluid(state.fixedInputs.get(index)));

        ButtonWidget remove = button("X");
        remove.setPos(x + 163, y + 10);
        remove.setSize(18, 16);
        remove.setOnClick((clickData, widget) -> {
            state.fixedInputs.set(index, null);
            state.resetFixedSlot(index);
            amount.setText("1");
            amount.markForUpdate();
            drop.markForUpdate();
            state.refreshActivePage();
        });
        addPageWidget(builder, state, remove, Page.MAIN);

        return new FixedCellRefs(drop, amount, () -> state.getFixedFormattedAmount(index));
    }

    private static void addPreviewPage(ModularWindow.Builder builder, WindowState state) {
        addResultPage(builder, state, Page.PREVIEW);
    }

    private static void addValidationPage(ModularWindow.Builder builder, WindowState state) {
        ButtonWidget removed = button(() -> buttonBackground(state.showRemovedValidation,
            StatCollector.translateToLocalFormatted("gui.composite_wildcardpattern.validation_removed_toggle",
                Integer.valueOf(state.removedValidationCount)), BUTTON_TEXT_COLOR));
        removed.setPos(8, 19);
        removed.setSize(180, 16);
        removed.setOnClick((clickData, widget) -> {
            state.showRemovedValidation = !state.showRemovedValidation;
            state.validationPageIndex = 0;
            state.refreshValidationView();
        });
        addPageWidget(builder, state, removed, Page.VALIDATION);
        addClippedText(builder, state, Page.VALIDATION, 8, 38, 180, state::getValidationStatus);
        for (int i = 0; i < VALIDATION_LINES; i++) {
            final int index = i;
            int y = 51 + i * 43;
            addResultGroove(builder, state, Page.VALIDATION, 7, y, 181, 40);
            DrawableWidget marker = new DrawableWidget();
            marker.setPos(11, y + 6);
            marker.setSize(3, 5);
            marker.setDrawable(() -> new Rectangle().setColor(state.validationColor(index)));
            addPageWidget(builder, state, marker, Page.VALIDATION);
            TextWidget status = addClippedText(builder, state, Page.VALIDATION, 17, y + 3, 146,
                () -> state.getValidationRowStatus(index));
            TextWidget input = addClippedText(builder, state, Page.VALIDATION, 11, y + 15, 174,
                () -> state.getValidationInput(index));
            TextWidget output = addClippedText(builder, state, Page.VALIDATION, 11, y + 27, 174,
                () -> state.getResultText(Page.VALIDATION, index, true));
            status.dynamicTooltip(() -> state.getResultTooltip(Page.VALIDATION, index));
            input.dynamicTooltip(() -> state.getResultTooltip(Page.VALIDATION, index));
            output.dynamicTooltip(() -> state.getResultTooltip(Page.VALIDATION, index));
            ButtonWidget remove = button(() -> buttonBackground(false, state.showRemovedValidation ? "+" : "X", BUTTON_TEXT_COLOR));
            remove.setPos(169, y + 2);
            remove.setSize(16, 12);
            remove.dynamicTooltip(() -> java.util.Collections.singletonList(tr(state.showRemovedValidation
                ? "gui.composite_wildcardpattern.validation_restore" : "gui.composite_wildcardpattern.validation_remove")));
            remove.setOnClick((clickData, widget) -> state.toggleValidationRecipe(index));
            addPageWidget(builder, state, remove, Page.VALIDATION);
            remove.setEnabled(widget -> state.currentPage() == Page.VALIDATION && state.canEditValidationRow(index));
        }
        addPager(builder, state, Page.VALIDATION, 52, 233, () -> state.validationPageIndex,
            value -> state.validationPageIndex = value, state::getValidationPageCount);
    }

    private static void addResultPage(ModularWindow.Builder builder, WindowState state, Page page) {
        if (page == Page.PREVIEW) {
            addSearchField(builder, state, page, tr("gui.wildcardpattern.search"), () -> state.previewSearch, value -> {
                state.previewSearch = value == null ? "" : value;
                state.previewPageIndex = 0;
                state.filterPreview();
            }, 8, 18, 180);
        } else {
            addClippedText(builder, state, page, 8, 22, 180, state::getValidationStatus);
        }
        addClippedText(builder, state, page, 8, 39, 180, () -> page == Page.PREVIEW
            ? StatCollector.translateToLocalFormatted("gui.wildcardpattern.preview", Integer.valueOf(state.previewRows.size()))
            : StatCollector.translateToLocalFormatted("gui.composite_wildcardpattern.validation_count",
                Integer.valueOf(state.validationRows.size())));
        for (int i = 0; i < PREVIEW_LINES; i++) {
            final int index = i;
            int y = 50 + i * 36;
            addResultGroove(builder, state, page, 7, y, 181, 33);
            if (page == Page.PREVIEW) {
                DrawableWidget marker = new DrawableWidget();
                marker.setPos(11, y + 8);
                marker.setSize(3, 5);
                marker.setDrawable(new Rectangle().setColor(0xFF983333));
                addPageWidget(builder, state, marker, page);
                marker.setEnabled(widget -> state.currentPage() == page && state.getPreviewRow(index) != null
                    && state.getPreviewRow(index).hasDuplicateOutput());
            }
            int textX = page == Page.PREVIEW ? 17 : 11;
            int width = page == Page.PREVIEW ? 148 : 173;
            TextWidget input = addClippedText(builder, state, page, textX, y + 5, width,
                () -> state.getResultText(page, index, false));
            TextWidget output = addClippedText(builder, state, page, textX, y + 19, width,
                () -> state.getResultText(page, index, true));
            input.dynamicTooltip(() -> state.getResultTooltip(page, index));
            output.dynamicTooltip(() -> state.getResultTooltip(page, index));
            if (page == Page.PREVIEW) {
                ButtonWidget exclude = button("X");
                exclude.setPos(169, y + 8);
                exclude.setSize(16, 16);
                exclude.dynamicTooltip(() -> java.util.Collections.singletonList(tr("gui.wildcardpattern.exclude_short")));
                exclude.setOnClick((clickData, widget) -> state.excludePreviewRow(index));
                addPageWidget(builder, state, exclude, page);
            }
        }
        addPager(builder, state, page, 52, 233,
            () -> page == Page.PREVIEW ? state.previewPageIndex : state.validationPageIndex,
            value -> { if (page == Page.PREVIEW) state.previewPageIndex = value; else state.validationPageIndex = value; },
            () -> page == Page.PREVIEW ? state.getPreviewPageCount() : state.getValidationPageCount());
    }

    private static void addExcludePage(ModularWindow.Builder builder, WindowState state) {
        ButtonWidget clear = button("X");
        clear.setPos(169, 19);
        clear.setSize(18, 16);
        clear.dynamicTooltip(() -> java.util.Collections.singletonList(tr("gui.wildcardpattern.clear") + ": "
            + tr("gui.wildcardpattern.global_exclude")));
        clear.setOnClick((clickData, widget) -> { state.excludeDraft = ""; state.setCurrentExcludeValue(""); });
        addPageWidget(builder, state, clear, Page.EXCLUDE);
        addClippedText(builder, state, Page.EXCLUDE, 8, 22, 154,
            () -> tr("gui.wildcardpattern.exclude_tip1"));
        TextFieldWidget field = new CompositeSearchTextField(value -> state.excludeDraft = value == null ? "" : value)
            .setOnEnter(state::addCurrentExcludeDraft);
        field.setSynced(false, false);
        field.setGetter(() -> state.excludeDraft);
        field.setSetter(value -> state.excludeDraft = value == null ? "" : value);
        field.setText(state.excludeDraft);
        field.setTextColor(FIELD_TEXT_COLOR);
        field.setBackground(CompositeWildcardPatternWindow::fieldBackground);
        field.setTextAlignment(Alignment.CenterLeft);
        field.setMaxLength(256);
        field.setPos(8, 39);
        field.setSize(154, 16);
        addPageWidget(builder, state, field, Page.EXCLUDE);
        ButtonWidget add = button("+");
        add.setPos(166, 39);
        add.setSize(22, 16);
        add.setOnClick((clickData, widget) -> state.addCurrentExcludeDraft());
        addPageWidget(builder, state, add, Page.EXCLUDE);
        addClippedText(builder, state, Page.EXCLUDE, 8, 61, 180,
            () -> tr("gui.wildcardpattern.exclude_current"));
        for (int i = 0; i < EXCLUDE_LINES; i++) {
            final int index = i;
            int y = 76 + i * 25;
            addResultGroove(builder, state, Page.EXCLUDE, 7, y, 181, 22);
            addClippedText(builder, state, Page.EXCLUDE, 11, y + 6, 154,
                () -> state.getCurrentExcludeToken(index));
            ButtonWidget delete = button("X");
            delete.setPos(169, y + 3);
            delete.setSize(16, 16);
            delete.setOnClick((clickData, widget) -> state.removeCurrentExcludeToken(index));
            addPageWidget(builder, state, delete, Page.EXCLUDE);
        }
        addPager(builder, state, Page.EXCLUDE, 52, 233, () -> state.excludePageIndex,
            value -> state.excludePageIndex = value, state::getExcludePageCount);
    }

    private static void addDedupePage(ModularWindow.Builder builder, WindowState state) {
        addSearchField(builder, state, Page.DEDUPE, tr("gui.wildcardpattern.search"), () -> state.dedupeSearch, value -> {
            state.dedupeSearch = value == null ? "" : value;
            state.dedupePageIndex = 0;
            state.filterDedupe();
        }, 8, 18, 180);
        for (int i = 0; i < DEDUPE_LINES; i++) {
            final int index = i;
            int y = 50 + i * 60;
            addDedupeCard(builder, state, 7, y, 181, 54);
            for (int line = 0; line < 4; line++) {
                final int detailLine = line;
                int lineY = y + (line < 2 ? 4 + line * 11 : 29 + (line - 2) * 11);
                TextWidget detail = addClippedText(builder, state, Page.DEDUPE, 11, lineY, 154, () -> {
                    DedupeRow row = state.getDedupeRow(index);
                    return row == null ? "" : row.getDisplayLine(detailLine);
                });
                detail.dynamicTooltip(() -> {
                    DedupeRow row = state.getDedupeRow(index);
                    return row == null ? java.util.Collections.emptyList() : row.getTooltip();
                });
            }
            ButtonWidget input = button("<");
            input.setPos(169, y + 5);
            input.setSize(16, 16);
            input.dynamicTooltip(() -> {
                DedupeRow row = state.getDedupeRow(index);
                return row == null ? java.util.Collections.singletonList(tr("gui.wildcardpattern.dedupe_input")) : row.getTooltip();
            });
            input.setOnClick((clickData, widget) -> {
                DedupeRow row = state.getDedupeRow(index);
                if (row != null && row.inputDuplicate) state.cycleDedupeChoice(row.inputOreName);
            });
            addPageWidget(builder, state, input, Page.DEDUPE);
            input.setEnabled(widget -> state.currentPage() == Page.DEDUPE && state.getDedupeRow(index) != null
                && state.getDedupeRow(index).inputDuplicate);
            ButtonWidget output = button(">");
            output.setPos(169, y + 29);
            output.setSize(16, 16);
            output.dynamicTooltip(() -> {
                DedupeRow row = state.getDedupeRow(index);
                return row == null ? java.util.Collections.singletonList(tr("gui.wildcardpattern.dedupe_output")) : row.getTooltip();
            });
            output.setOnClick((clickData, widget) -> {
                DedupeRow row = state.getDedupeRow(index);
                if (row != null && row.outputDuplicate) state.cycleDedupeChoice(row.outputOreName);
            });
            addPageWidget(builder, state, output, Page.DEDUPE);
            output.setEnabled(widget -> state.currentPage() == Page.DEDUPE && state.getDedupeRow(index) != null
                && state.getDedupeRow(index).outputDuplicate);
        }
        addClippedText(builder, state, Page.DEDUPE, 8, 39, 180, () -> state.dedupeRows.isEmpty()
            ? tr("gui.wildcardpattern.preview_empty") : "");
        addPager(builder, state, Page.DEDUPE, 52, 233, () -> state.dedupePageIndex,
            value -> state.dedupePageIndex = value, state::getDedupePageCount);
    }

    private static TextWidget addClippedText(ModularWindow.Builder builder, WindowState state, Page page,
        int x, int y, int width, Supplier<String> text) {
        TextWidget widget = new TextWidget("");
        widget.setPos(x, y);
        widget.setSize(width, 10);
        widget.setDefaultColor(LABEL_COLOR);
        widget.setTextAlignment(Alignment.CenterLeft);
        widget.setScale(1f);
        widget.setStringSupplier(() -> fitText(text.get(), width));
        widget.dynamicTooltip(() -> tooltipLines(text.get()));
        addPageWidget(builder, state, widget, page);
        return widget;
    }

    private static void addSearchField(
        ModularWindow.Builder builder,
        WindowState state,
        Page page,
        String label,
        java.util.function.Supplier<String> getter,
        java.util.function.Consumer<String> setter,
        int x,
        int y,
        int width) {
        addClippedText(builder, state, page, x, y + 4, 26, () -> label);

        TextFieldWidget field = new CompositeSearchTextField(setter);
        field.setSynced(false, false);
        field.setText(getter.get());
        field.setSetter(setter);
        field.setTextColor(FIELD_TEXT_COLOR);
        field.setBackground(CompositeWildcardPatternWindow::fieldBackground);
        field.setTextAlignment(Alignment.CenterLeft);
        field.setMaxLength(256);
        field.setPos(x + 26, y);
        field.setSize(width - 26, 16);
        addPageWidget(builder, state, field, page);
    }

    private static void addPager(
        ModularWindow.Builder builder,
        WindowState state,
        Page page,
        int x,
        int y,
        java.util.function.Supplier<Integer> pageIndex,
        java.util.function.Consumer<Integer> pageSetter,
        java.util.function.Supplier<Integer> pageCount) {
        ButtonWidget prev = button("<");
        prev.setPos(x, y);
        prev.setSize(18, 14);
        prev.setOnClick((clickData, widget) -> {
            if (pageIndex.get() > 0) {
                pageSetter.accept(pageIndex.get() - 1);
            }
        });
        addPageWidget(builder, state, prev, page);

        TextWidget current = new TextWidget("");
        current.setPos(x + 18, y + 3);
        current.setSize(55, 10);
        current.setTextAlignment(Alignment.Center);
        Supplier<String> label = () -> StatCollector.translateToLocalFormatted(
            "gui.wildcardpattern.page", Integer.valueOf(pageIndex.get() + 1),
            Integer.valueOf(Math.max(1, pageCount.get())));
        current.setStringSupplier(() -> EnumChatFormatting.BLACK + fitText(label.get(), 55));
        current.dynamicTooltip(() -> java.util.Collections.singletonList(label.get()));
        addPageWidget(builder, state, current, page);

        ButtonWidget next = button(">");
        next.setPos(x + 73, y);
        next.setSize(18, 14);
        next.setOnClick((clickData, widget) -> {
            if (pageIndex.get() + 1 < pageCount.get()) {
                pageSetter.accept(pageIndex.get() + 1);
            }
        });
        addPageWidget(builder, state, next, page);
    }

    private static ButtonWidget button(String text) {
        return button(() -> buttonBackground(false, resolveButtonText(text), BUTTON_TEXT_COLOR));
    }

    private static ButtonWidget button(Supplier<IDrawable[]> backgroundSupplier) {
        ButtonWidget button = new AnimatedButtonWidget();
        button.setSynced(false, false);
        button.setBackground(backgroundSupplier);
        button.setPlayClickSound(true);
        return button;
    }

    private static IDrawable[] buttonBackground(boolean active, String text, int textColor) {
        if (active) {
            return new IDrawable[] { ModularUITextures.VANILLA_BUTTON_NORMAL, CompositeUiTextures.ACTIVE_BUTTON,
                new Text(text).color(textColor).shadow().alignment(Alignment.Center) };
        }
        return new IDrawable[] {
            ModularUITextures.VANILLA_BUTTON_NORMAL,
            new Text(text).color(textColor).shadow().alignment(Alignment.Center) };
    }

    private static IDrawable[] fieldBackground() {
        return CompositeUiTextures.FIELD_BACKGROUND;
    }

    private static String resolveButtonText(String text) {
        return text != null && text.contains(".") ? tr(text) : text;
    }

    private static void addDedupeCard(ModularWindow.Builder builder, WindowState state, int x, int y, int width, int height) {
        addResultGroove(builder, state, Page.DEDUPE, x, y, width, height);
    }

    private static void addResultGroove(ModularWindow.Builder builder, WindowState state, Page page,
        int x, int y, int width, int height) {
        DrawableWidget background = new DrawableWidget();
        background.setPos(x, y);
        background.setSize(width, height);
        background.setDrawable(CompositeUiTextures.CARD);
        addPageWidget(builder, state, background, page);
        background.setDebugLabel("composite:" + page.name() + "_GROOVE");
    }

    private static void addSeparator(ModularWindow.Builder builder, WindowState state, int x, int y, int width, int height, Page page) {
        DrawableWidget dark = new DrawableWidget();
        dark.setPos(x, y);
        dark.setSize(width, Math.max(1, height / 2));
        dark.setDrawable(new Rectangle().setColor(0x33000000));
        addPageWidget(builder, state, dark, page);

        DrawableWidget light = new DrawableWidget();
        light.setPos(x, y + Math.max(1, height / 2));
        light.setSize(width, Math.max(1, height - Math.max(1, height / 2)));
        light.setDrawable(new Rectangle().setColor(0x66FFFFFF));
        addPageWidget(builder, state, light, page);
    }

    private static void addPageText(ModularWindow.Builder builder, WindowState state, Page page, String text, int x, int y) {
        TextWidget widget = new TextWidget(EnumChatFormatting.DARK_GRAY + text);
        widget.setPos(x, y);
        addPageWidget(builder, state, widget, page);
    }

    private static void addPageWidget(ModularWindow.Builder builder, WindowState state, Widget widget, Page page) {
        widget.setPos(widget.getPos().x + BODY_X, widget.getPos().y);
        widget.setDebugLabel("composite:" + page.name());
        widget.setEnabled(w -> state.currentPage() == page && (!state.legacyConfiguration
            || !(widget instanceof ButtonWidget || widget instanceof TextFieldWidget)));
        builder.widget(widget);
    }

    private static List<String> tooltipLines(String value) {
        String text = value == null ? "" : value;
        Minecraft client = Minecraft.getMinecraft();
        net.minecraft.client.gui.FontRenderer font = client == null ? null : client.fontRenderer;
        return font == null ? java.util.Collections.singletonList(text)
            : font.listFormattedStringToWidth(text, 260);
    }

    private static String fitText(String value, int width) {
        String text = value == null ? "" : EnumChatFormatting.getTextWithoutFormattingCodes(value);
        Minecraft client = Minecraft.getMinecraft();
        net.minecraft.client.gui.FontRenderer font = client == null ? null : client.fontRenderer;
        if (font == null) return trim(text, Math.max(1, width / 9));
        if (font.getStringWidth(text) <= width) return text;
        return font.trimStringToWidth(text, Math.max(0, width - font.getStringWidth("..."))) + "...";
    }

    private static ItemStack singleIconStack(ItemStack source) {
        if (source == null) return null;
        ItemStack icon = source.copy();
        icon.stackSize = 1;
        return icon;
    }

    static NBTTagCompound normalizedGenerationConfig(NBTTagCompound configuration) {
        NBTTagCompound normalized = (NBTTagCompound) configuration.copy();
        normalized.removeTag("CompositeWildcardExpandedPatternCount");
        if (normalized.hasKey("CompositeMoltenInput", 10)) {
            normalized.getCompoundTag("CompositeMoltenInput").removeTag("Unit");
            normalized.getCompoundTag("CompositeMoltenInput").removeTag("Display");
        }
        NBTTagList fixed = normalized.getTagList("CompositeWildcardFixedInputs", 10);
        for (int i = 0; i < fixed.tagCount(); i++) fixed.getCompoundTagAt(i).removeTag("FluidUnit");
        if (normalized.hasKey("CompositeMoltenOutput", 10)) {
            normalized.getCompoundTag("CompositeMoltenOutput").removeTag("Unit");
            normalized.getCompoundTag("CompositeMoltenOutput").removeTag("Display");
        }
        return normalized;
    }

    static NBTTagCompound rawGenerationConfig(NBTTagCompound configuration) {
        if (configuration == null) return null;
        NBTTagCompound raw = (NBTTagCompound) configuration.copy();
        raw.removeTag(CompositeRecipeExclusions.KEY);
        return raw;
    }

    private static String summarize(List<ItemStack> inputStacks, ItemStack outputStack, List<String> units) {
        StringBuilder builder = new StringBuilder();
        if (inputStacks == null || inputStacks.isEmpty()) {
            builder.append("-");
        } else {
            int index = 0;
            for (ItemStack input : inputStacks) {
                if (builder.length() > 0) {
                    builder.append(" + ");
                }
                builder.append(formatPreviewStack(input, index < units.size() ? units.get(index) : "mB"));
                index++;
            }
        }
        builder.append(" -> ").append(formatPreviewStack(outputStack));
        return builder.toString();
    }

    private static String formatPreviewStack(ItemStack stack) {
        return formatPreviewStack(stack, "mB");
    }

    private static String formatPreviewStack(ItemStack stack, String unit) {
        if (stack == null) {
            return "-";
        }
        if (FixedFluidSupport.isFluid(stack)) {
            net.minecraftforge.fluids.FluidStack fluid = FixedFluidSupport.getFluid(stack);
            return fluid == null ? tr("gui.composite_wildcardpattern.fluid_missing")
                : fluid.getLocalizedName() + " " + FixedFluidSupport.formatAmount(fluid.amount, unit) + " " + unit;
        }
        return formatStackSize(Math.max(1, stack.stackSize)) + "x" + stack.getDisplayName();
    }

    private static Map<String, Integer> countOutputIdentities(List<PreviewRow> rows) {
        Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        if (rows == null) {
            return counts;
        }
        for (PreviewRow row : rows) {
            if (row == null || row.outputKey.isEmpty()) {
                continue;
            }
            Integer count = counts.get(row.outputKey);
            counts.put(row.outputKey, Integer.valueOf(count == null ? 1 : count.intValue() + 1));
        }
        return counts;
    }

    private static int getDuplicateCount(Map<String, Integer> counts, String outputKey) {
        if (counts == null || outputKey == null || outputKey.isEmpty()) {
            return 0;
        }
        Integer count = counts.get(outputKey);
        return count == null ? 0 : count.intValue();
    }

    private static void sortDuplicateOutputsFirst(List<PreviewRow> rows) {
        rows.sort((left, right) -> Boolean.compare(right.hasDuplicateOutput(), left.hasDuplicateOutput()));
    }

    private static void sortDuplicateDedupeRowsFirst(List<DedupeRow> rows) {
        rows.sort((left, right) -> Boolean.compare(right.hasDuplicateOutput(), left.hasDuplicateOutput()));
    }

    private static String getOutputIdentity(ItemStack stack) {
        if (stack == null || stack.getItem() == null) {
            return "";
        }
        String itemName = String.valueOf(net.minecraft.item.Item.itemRegistry.getNameForObject(stack.getItem()));
        if (itemName == null || itemName.isEmpty() || "null".equals(itemName)) {
            itemName = stack.getItem().getClass().getName();
        }
        NBTTagCompound tag = stack.getTagCompound();
        return itemName + "@" + stack.getItemDamage() + "x" + Math.max(1, stack.stackSize)
            + "#" + (tag == null ? "" : Integer.toHexString(tag.hashCode()));
    }

    private static String getOutputExcludeToken(ItemStack outputStack, String materialName) {
        String outputOre = getAssociatedOreNameStatic(outputStack);
        if (outputOre != null && !outputOre.isEmpty()) {
            return outputOre;
        }
        return materialName == null ? "" : materialName;
    }

    private static String getAssociatedOreNameStatic(ItemStack stack) {
        if (stack == null) {
            return null;
        }
        ItemData association = GTOreDictUnificator.getAssociation(stack);
        if (association != null && association.hasValidPrefixMaterialData()) {
            return getPrefixName(association.mPrefix) + association.mMaterial.mMaterial.mName;
        }
        int[] oreIds = OreDictionary.getOreIDs(stack);
        if (oreIds == null || oreIds.length == 0) {
            return null;
        }
        for (int oreId : oreIds) {
            String oreName = OreDictionary.getOreName(oreId);
            if (oreName == null || oreName.isEmpty()) continue;
            for (gregtech.api.enums.OrePrefixes prefix : GTCompat.orePrefixes()) {
                String prefixName = getPrefixName(prefix);
                if (!prefixName.isEmpty() && oreName.regionMatches(true, 0, prefixName, 0, prefixName.length())) {
                    return oreName;
                }
            }
        }
        return null;
    }

    private static String formatStackSize(long amount) {
        if (amount >= 100_000_000L) {
            return formatCompact(amount, 1_000_000_000L, "g");
        }
        if (amount >= 1_000_000L) {
            return formatCompact(amount, 1_000_000L, "m");
        }
        if (amount >= 1_000L) {
            return formatCompact(amount, 1_000L, "k");
        }
        return String.valueOf(Math.max(0L, amount));
    }

    private static String trim(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, Math.max(0, max - 3)) + "...";
    }

    private static String trimMiddle(String text, int max) {
        if (text == null) {
            return "";
        }
        if (text.length() <= max || max <= 3) {
            return trim(text, max);
        }
        int head = (max - 3) / 2;
        int tail = max - 3 - head;
        return text.substring(0, head) + "..." + text.substring(text.length() - tail);
    }

    private static String formatAmount(long amount) {
        return String.valueOf(Math.max(1L, amount));
    }

    private static String formatCompact(long amount, long unit, String suffix) {
        if (amount % unit == 0) {
            return (amount / unit) + suffix;
        }
        long scaled = Math.round((double) amount * 10D / unit);
        if (scaled % 10 == 0) {
            return (scaled / 10) + suffix;
        }
        return (scaled / 10) + "." + (scaled % 10) + suffix;
    }

    private static long parseAmount(String value) {
        String token = value == null ? "" : value.trim().toLowerCase(java.util.Locale.ROOT);
        if (token.isEmpty()) {
            return 1L;
        }
        long multiplier = 1L;
        if (token.endsWith("k")) {
            multiplier = 1_000L;
            token = token.substring(0, token.length() - 1).trim();
        } else if (token.endsWith("m")) {
            multiplier = 1_000_000L;
            token = token.substring(0, token.length() - 1).trim();
        } else if (token.endsWith("g")) {
            multiplier = 1_000_000_000L;
            token = token.substring(0, token.length() - 1).trim();
        }
        try {
            double parsed = Double.parseDouble(token);
            if (Double.isNaN(parsed) || Double.isInfinite(parsed)) {
                return 1L;
            }
            long result = Math.round(parsed * multiplier);
            return Math.max(1L, Math.min(WildcardPatternEntry.MAX_AMOUNT, result));
        } catch (NumberFormatException ignored) {
            return 1L;
        }
    }

    private static String getPrefixName(gregtech.api.enums.OrePrefixes prefix) {
        if (prefix == null) {
            return "";
        }
        try {
            return (String) prefix.getClass().getMethod("getName").invoke(prefix);
        } catch (Exception ignored) {}
        try {
            return (String) prefix.getClass().getMethod("name").invoke(prefix);
        } catch (Exception ignored) {}
        return prefix.toString();
    }

    private static String tr(String key) {
        return StatCollector.translateToLocal(key);
    }

    private enum Page {
        MAIN,
        PREVIEW,
        EXCLUDE,
        DEDUPE,
        VALIDATION
    }

    private interface EntryRef {

        WildcardPatternEntry get();

        void set(WildcardPatternEntry entry);
    }

    private static final class EntryCellRefs {
        private final TextFieldWidget textField;
        private final TextFieldWidget amountField;
        private final java.util.function.Supplier<String> amountSupplier;

        private EntryCellRefs(
            TextFieldWidget textField,
            TextFieldWidget amountField,
            java.util.function.Supplier<String> amountSupplier) {
            this.textField = textField;
            this.amountField = amountField;
            this.amountSupplier = amountSupplier;
        }

        private void clear() {
            this.textField.setText("");
            this.amountField.setText("1");
            this.textField.setTextColor(FIELD_TEXT_COLOR);
            this.amountField.setTextColor(FIELD_TEXT_COLOR);
            this.textField.markForUpdate();
            this.amountField.markForUpdate();
        }

        private void updateAmount() {
            this.amountField.setText(this.amountSupplier.get());
            this.amountField.markForUpdate();
        }
    }

    private static final class FixedCellRefs {
        private final ButtonWidget button;
        private final TextFieldWidget amountField;
        private final java.util.function.Supplier<String> amountSupplier;

        private FixedCellRefs(ButtonWidget button, TextFieldWidget amountField, java.util.function.Supplier<String> amountSupplier) {
            this.button = button;
            this.amountField = amountField;
            this.amountSupplier = amountSupplier;
        }

        private void clear() {
            this.amountField.setText("1");
            this.amountField.setTextColor(FIELD_TEXT_COLOR);
            this.amountField.markForUpdate();
            this.button.markForUpdate();
        }

        private void update() {
            this.amountField.setText(this.amountSupplier.get());
            this.amountField.markForUpdate();
            this.button.markForUpdate();
        }
    }

    private static final class AnimatedButtonWidget extends ButtonWidget {

        @Override
        public IDrawable[] getBackground() {
            IDrawable[] base = super.getBackground();
            if (base == null || base.length == 0 || base[0] != ModularUITextures.VANILLA_BUTTON_NORMAL) {
                return base;
            }
            IDrawable texture = !isEnabled() ? ModularUITextures.VANILLA_BUTTON_DISABLED
                : isHovering() ? ModularUITextures.VANILLA_BUTTON_HOVERED : ModularUITextures.VANILLA_BUTTON_NORMAL;
            if (base[0] == texture) return base;
            IDrawable[] result = base.clone();
            result[0] = texture;
            return result;
        }
    }

    private static final class PreviewRow {
        private final String materialName;
        private final String excludeToken;
        private final String outputExcludeToken;
        private final String line;
        private final String outputKey;
        private final String outputLabel;
        private final int duplicateOutputCount;
        private final List<ItemStack> machineTools;

        private PreviewRow(
            String materialName,
            String excludeToken,
            String outputExcludeToken,
            String line,
            String outputKey,
            String outputLabel,
            int duplicateOutputCount) {
            this(materialName, excludeToken, outputExcludeToken, line, outputKey, outputLabel, duplicateOutputCount,
                java.util.Collections.emptyList());
        }

        private PreviewRow(
            String materialName,
            String excludeToken,
            String outputExcludeToken,
            String line,
            String outputKey,
            String outputLabel,
            int duplicateOutputCount,
            List<ItemStack> machineTools) {
            this.materialName = materialName == null ? "" : materialName;
            this.excludeToken = excludeToken == null ? "" : excludeToken;
            this.outputExcludeToken = outputExcludeToken == null ? "" : outputExcludeToken;
            this.line = line == null ? "" : line;
            this.outputKey = outputKey == null ? "" : outputKey;
            this.outputLabel = outputLabel == null ? "" : outputLabel;
            this.duplicateOutputCount = duplicateOutputCount;
            this.machineTools = machineTools;
        }

        private boolean hasDuplicateOutput() {
            return this.duplicateOutputCount > 1;
        }
    }

    private static final class DedupeRow {
        private final String materialName;
        private final String inputOreName;
        private final String outputOreName;
        private final boolean inputDuplicate;
        private final boolean outputDuplicate;
        private final int duplicateOutputCount;
        private final String inputLabel;
        private String inputText = "";
        private String outputText = "";
        private String inputDetail = "";
        private String outputDetail = "";

        private DedupeRow(
            String materialName,
            String inputOreName,
            String outputOreName,
            boolean inputDuplicate,
            boolean outputDuplicate) {
            this(materialName, inputOreName, outputOreName, inputDuplicate, outputDuplicate, 0);
        }

        private DedupeRow(
            String materialName,
            String inputOreName,
            String outputOreName,
            boolean inputDuplicate,
            boolean outputDuplicate,
            int duplicateOutputCount) {
            this(materialName, inputOreName, outputOreName, inputDuplicate, outputDuplicate, duplicateOutputCount, inputOreName);
        }

        private DedupeRow(
            String materialName,
            String inputOreName,
            String outputOreName,
            boolean inputDuplicate,
            boolean outputDuplicate,
            int duplicateOutputCount,
            String inputLabel) {
            this.materialName = materialName == null ? "" : materialName;
            this.inputOreName = inputOreName;
            this.outputOreName = outputOreName;
            this.inputDuplicate = inputDuplicate;
            this.outputDuplicate = outputDuplicate;
            this.duplicateOutputCount = duplicateOutputCount;
            this.inputLabel = inputLabel;
        }

        private boolean matches(WindowState state, String filter) {
            String search = filter == null ? "" : filter.trim();
            return search.isEmpty()
                || NechSearchCompat.matches(getLine(), search)
                || NechSearchCompat.matches(getDuplicateLine(), search)
                || NechSearchCompat.matches(this.materialName, search)
                || NechSearchCompat.matches(this.inputText, search)
                || NechSearchCompat.matches(this.outputText, search)
                || NechSearchCompat.matches(this.inputDetail, search)
                || NechSearchCompat.matches(this.outputDetail, search)
                || NechSearchCompat.matches(this.inputOreName, search)
                || NechSearchCompat.matches(this.outputOreName, search);
        }

        private void prepareDisplay(WindowState state, CompositeWildcardPatternGenerator.GeneratedPattern pattern) {
            this.inputText = state.dedupeStackLabel(pattern == null ? null : pattern.inputStack, this.inputOreName,
                state.moltenMode ? state.moltenInput.getUnit() : "mB");
            this.outputText = state.dedupeStackLabel(pattern == null ? null : pattern.outputStack, this.outputOreName,
                state.moltenOutputMode ? state.moltenOutput.getUnit() : "mB");
            this.inputDetail = label(this.inputLabel) + state.dedupeSource(this.inputOreName,
                pattern == null ? null : pattern.inputStack);
            this.outputDetail = label(this.outputOreName) + state.dedupeSource(this.outputOreName,
                pattern == null ? null : pattern.outputStack);
            if (state.moltenOutputMode) this.outputDetail = "molten" + this.materialName;
        }

        private String getDisplayLine(int line) {
            return line == 0 ? this.inputText : line == 1 ? this.inputDetail
                : line == 2 ? this.outputText : this.outputDetail;
        }

        private List<String> getTooltip() {
            List<String> lines = new ArrayList<>();
            for (int i = 0; i < 4; i++) lines.addAll(tooltipLines(getDisplayLine(i)));
            if (hasDuplicateOutput()) lines.addAll(tooltipLines(getDuplicateLine()));
            return lines;
        }

        private String getLine() {
            return label(this.inputLabel) + " -> " + label(this.outputOreName);
        }

        private String getInputLine() {
            return label(this.inputLabel);
        }

        private String getOutputLine() {
            return label(this.outputOreName);
        }

        private String getChoiceLine(WindowState state) {
            if (state == null) {
                return "";
            }
            return label(state.getSelectedDedupeLabel(this.inputOreName))
                + " -> "
                + label(state.getSelectedDedupeLabel(this.outputOreName));
        }

        private String getInputChoiceLine(WindowState state) {
            return state.getSelectedDedupeLabel(this.inputOreName);
        }

        private String getOutputChoiceLine(WindowState state) {
            return state.getSelectedDedupeLabel(this.outputOreName);
        }

        private boolean hasDuplicateOutput() {
            return this.duplicateOutputCount > 1;
        }

        private EnumChatFormatting getTopColor() {
            return hasDuplicateOutput() ? EnumChatFormatting.RED : EnumChatFormatting.BLACK;
        }

        private EnumChatFormatting getDetailColor() {
            return hasDuplicateOutput() ? EnumChatFormatting.RED : EnumChatFormatting.DARK_GRAY;
        }

        private String getDuplicateLine() {
            if (!hasDuplicateOutput()) {
                return "";
            }
            return tr("gui.wildcardpattern.duplicate_output")
                + " x"
                + Math.max(2, this.duplicateOutputCount)
                + " "
                + label(this.outputOreName);
        }

        private static String label(String value) {
            return value == null || value.isEmpty() ? "-" : value;
        }
    }

    private static final class WindowState {
        private final EntityPlayer player;
        private final int slot;
        private final EntryRef wildcardInput;
        private final EntryRef wildcardOutput;
        private final List<ItemStack> fixedInputs;
        private final List<String> fixedUnits;
        private final boolean[] invalidFixedFluids = new boolean[FIXED_INPUTS];
        private final boolean[] invalidFixedAmounts = new boolean[FIXED_INPUTS];
        private final List<PreviewRow> previewRows = new ArrayList<>();
        private final List<PreviewRow> allPreviewRows = new ArrayList<>();
        private final List<DedupeRow> dedupeRows = new ArrayList<>();
        private final List<DedupeRow> allDedupeRows = new ArrayList<>();
        private NBTTagCompound dedupeConfiguration;
        private final java.util.Map<String, ItemStack> preferredOreStacks = new java.util.LinkedHashMap<>();
        private final Map<String, List<ItemStack>> moltenOutputOptions = new java.util.LinkedHashMap<>();
        private final Map<String, List<ItemStack>> moltenDedupeOptions = new java.util.LinkedHashMap<>();

        private WildcardPatternEntry inputEntry;
        private WildcardPatternEntry outputEntry;
        private CompositeMoltenInput moltenInput = CompositeMoltenInput.empty();
        private CompositeMoltenInput moltenOutput = CompositeMoltenInput.empty();
        private boolean moltenOutputMode;
        private boolean invalidMoltenOutputAmount;
        private String moltenOutputError = "";
        private final java.util.LinkedHashSet<NBTTagCompound> removedRecipes = new java.util.LinkedHashSet<>();
        private boolean showRemovedValidation;
        private boolean moltenMode;
        private boolean invalidMoltenAmount;
        private String moltenError = "";
        private ItemStack representativeInput;
        private ItemStack representativeOutput;
        private NBTTagCompound representativeIdentity;
        private NBTTagCompound representativeInputIdentity;
        private NBTTagCompound representativeOutputIdentity;
        private boolean representativeInputFromCache;
        private boolean representativeOutputFromCache;
        private final List<String> previewDiagnostics = new ArrayList<>();
        private String globalExclude = "";
        private String previewSearch = "";
        private String dedupeSearch = "";
        private String excludeDraft = "";
        private boolean previewPage;
        private boolean dedupePage;
        private boolean excludePage;
        private boolean excludeReturnPreview;
        private int previewPageIndex;
        private int dedupePageIndex;
        private int excludePageIndex;
        private boolean legacyConfiguration;
        private boolean draftReset;
        private NBTTagCompound observedConfiguration;
        private NBTTagCompound cachedConfiguration;
        private List<CompositeWildcardPatternGenerator.GeneratedPattern> cachedPatterns;
        private List<CompositeWildcardPatternGenerator.GeneratedPattern> cachedRawPatterns;
        private List<String> cachedDiagnostics = java.util.Collections.emptyList();
        private Map<String, List<ItemStack>> cachedOutputOptions = java.util.Collections.emptyMap();
        private final List<CompositeMoltenPatternValidator.ValidationRow> validationRows = new ArrayList<>();
        private final List<CompositeMoltenPatternValidator.ValidationRow> visibleValidationRows = new ArrayList<>();
        private final Map<CompositeWildcardPatternGenerator.GeneratedPattern, NBTTagCompound> validationKeys = new java.util.IdentityHashMap<>();
        private final List<NBTTagCompound> visibleValidationKeys = new ArrayList<>();
        private final Map<NBTTagCompound, CompositeWildcardPatternGenerator.GeneratedPattern> removedDisplayPatterns = new java.util.HashMap<>();
        private int removedValidationCount;
        private String exclusionError = "";
        private List<CompositeWildcardPatternGenerator.GeneratedPattern> pendingValidation;
        private NBTTagCompound pendingValidationConfiguration;
        private boolean validationPage;
        private boolean validationRunning;
        private boolean validationStale;
        private int validationPageIndex;
        private String validationFailure = "";

        private WindowState(EntityPlayer player, int slot) {
            this.player = player;
            this.slot = slot;
            this.wildcardInput = new EntryRef() {

                @Override
                public WildcardPatternEntry get() {
                    return WindowState.this.inputEntry;
                }

                @Override
                public void set(WildcardPatternEntry entry) {
                    WindowState.this.inputEntry = entry == null ? WildcardPatternEntry.fromStack(null) : entry;
                }
            };
            this.wildcardOutput = new EntryRef() {

                @Override
                public WildcardPatternEntry get() {
                    return WindowState.this.outputEntry;
                }

                @Override
                public void set(WildcardPatternEntry entry) {
                    WindowState.this.outputEntry = entry == null ? WildcardPatternEntry.fromStack(null) : entry;
                }
            };

            ItemStack stack = getHeldStack();
            this.legacyConfiguration = stack != null && !CompositeWildcardPatternState.isCurrentConfiguration(stack);
            if (stack != null && !this.legacyConfiguration) {
                this.inputEntry = CompositeWildcardPatternState.getWildcardInput(stack);
                this.outputEntry = CompositeWildcardPatternState.getWildcardOutput(stack);
                this.moltenMode = CompositeWildcardPatternState.hasMoltenInput(stack);
                this.moltenOutputMode = CompositeWildcardPatternState.hasMoltenOutput(stack);
                if (this.moltenOutputMode) {
                    this.moltenOutput = CompositeWildcardPatternState.getMoltenOutput(stack);
                    this.invalidMoltenOutputAmount = this.moltenOutput.getAmount() <= 0;
                }
                this.removedRecipes.addAll(CompositeRecipeExclusions.read(stack));
                if (this.moltenMode) {
                    this.moltenInput = CompositeWildcardPatternState.getMoltenInput(stack);
                    this.invalidMoltenAmount = this.moltenInput.getAmount() <= 0
                        || !("B".equals(this.moltenInput.getUnit()) || "mB".equals(this.moltenInput.getUnit()));
                    if (!Loader.isModLoaded("ae2fc")) {
                        this.moltenError = "gui.composite_wildcardpattern.molten_dependency_missing";
                    }
                }
                this.fixedInputs = new ArrayList<>(CompositeWildcardPatternState.getFixedInputs(stack));
                this.globalExclude = WildcardPatternConfig.getGlobalExcludeMaterials(stack);
                for (String oreName : WildcardPatternConfig.getPreferredOreNames(stack)) {
                    ItemStack preferred = WildcardPatternConfig.getPreferredOreStack(stack, oreName);
                    if (preferred != null) {
                        this.preferredOreStacks.put(oreName, preferred);
                    }
                }
            } else {
                this.inputEntry = WildcardPatternEntry.fromStack(null);
                this.outputEntry = WildcardPatternEntry.fromStack(null);
                this.fixedInputs = new ArrayList<>();
            }
            while (this.fixedInputs.size() < FIXED_INPUTS) {
                this.fixedInputs.add(null);
            }
            this.fixedUnits = this.legacyConfiguration
                ? new ArrayList<>(java.util.Collections.nCopies(FIXED_INPUTS, "mB"))
                : CompositeWildcardPatternState.getFixedInputUnits(stack);
            for (int i = 0; i < FIXED_INPUTS; i++) {
                this.invalidFixedFluids[i] = !this.legacyConfiguration && CompositeWildcardPatternState.isInvalidFixedFluidSlot(stack, i);
            }
            this.representativeIdentity = representativeIdentity();
            this.representativeInputIdentity = representativeRuleIdentity(true);
            this.representativeOutputIdentity = representativeRuleIdentity(false);
            this.representativeInput = this.moltenMode ? singleIconStack(this.moltenInput.getDisplayStack())
                : this.inputEntry.getMatcher().trim().isEmpty() ? null : singleIconStack(this.inputEntry.getDisplayStack());
            this.representativeOutput = this.moltenOutputMode ? singleIconStack(this.moltenOutput.getDisplayStack())
                : this.outputEntry.getMatcher().trim().isEmpty() ? null : singleIconStack(this.outputEntry.getDisplayStack());
        }

        private Page currentPage() {
            if (this.validationPage) return Page.VALIDATION;
            if (this.dedupePage) {
                return Page.DEDUPE;
            }
            if (this.excludePage) {
                return Page.EXCLUDE;
            }
            return this.previewPage ? Page.PREVIEW : Page.MAIN;
        }

        private void resetDraft() {
            this.legacyConfiguration = false;
            this.draftReset = true;
            this.inputEntry = WildcardPatternEntry.fromStack(null);
            this.outputEntry = WildcardPatternEntry.fromStack(null);
            this.moltenMode = false;
            this.moltenOutputMode = false;
            this.moltenInput = CompositeMoltenInput.empty();
            this.moltenOutput = CompositeMoltenInput.empty();
            this.invalidMoltenOutputAmount = false;
            this.moltenOutputError = "";
            this.removedRecipes.clear();
            this.showRemovedValidation = false;
            this.invalidMoltenAmount = false;
            this.moltenError = "";
            this.representativeInput = null;
            this.representativeOutput = null;
            this.representativeIdentity = null;
            this.representativeInputIdentity = null;
            this.representativeOutputIdentity = null;
            this.representativeInputFromCache = false;
            this.representativeOutputFromCache = false;
            this.globalExclude = "";
            this.preferredOreStacks.clear();
            for (int i = 0; i < FIXED_INPUTS; i++) {
                this.fixedInputs.set(i, null);
                resetFixedSlot(i);
            }
            this.cachedPatterns = null;
            this.cachedRawPatterns = null;
            this.cachedConfiguration = null;
            this.observedConfiguration = null;
            this.previewRows.clear();
            this.allPreviewRows.clear();
            this.dedupeRows.clear();
            this.allDedupeRows.clear();
            this.dedupeConfiguration = null;
            this.previewDiagnostics.clear();
            this.validationRows.clear();
            this.visibleValidationRows.clear();
            this.validationKeys.clear();
            this.visibleValidationKeys.clear();
            this.removedDisplayPatterns.clear();
            this.removedValidationCount = this.removedRecipes.size();
            this.exclusionError = "";
            this.pendingValidation = null;
            this.pendingValidationConfiguration = null;
            this.validationRunning = false;
            this.validationStale = false;
            this.validationFailure = "";
        }

        private void observeConfiguration() {
            ItemStack preview = buildStack();
            observeConfiguration(preview == null ? null
                : normalizedGenerationConfig(CompositeWildcardPatternState.exportConfig(preview)));
        }

        private NBTTagCompound representativeIdentity() {
            NBTTagCompound identity = new NBTTagCompound();
            identity.setBoolean("Molten", this.moltenMode);
            if (this.moltenMode) identity.setString("Input", this.moltenInput == null ? "" : this.moltenInput.getMatcher());
            else if (this.inputEntry != null) identity.setTag("Input", representativeEntry(this.inputEntry));
            identity.setBoolean("MoltenOutput", this.moltenOutputMode);
            if (this.moltenOutputMode) identity.setString("Output", this.moltenOutput.getMatcher());
            else if (this.outputEntry != null) identity.setTag("Output", representativeEntry(this.outputEntry));
            identity.setString("Exclude", this.globalExclude == null ? "" : this.globalExclude);
            NBTTagList fixed = new NBTTagList();
            if (this.fixedInputs != null) for (ItemStack stack : this.fixedInputs) {
                fixed.appendTag(representativeStackTag(stack));
            }
            identity.setTag("Fixed", fixed);
            NBTTagCompound preferred = new NBTTagCompound();
            if (this.preferredOreStacks != null) for (Map.Entry<String, ItemStack> entry : this.preferredOreStacks.entrySet()) {
                preferred.setTag(entry.getKey(), representativeStackTag(entry.getValue()));
            }
            identity.setTag("Preferred", preferred);
            return identity;
        }

        private static NBTTagCompound representativeEntry(WildcardPatternEntry entry) {
            NBTTagCompound tag = entry.toNbt();
            tag.removeTag("Amount");
            tag.getCompoundTag("Stack").removeTag("Count");
            tag.getCompoundTag("Display").removeTag("Count");
            return tag;
        }

        private static NBTTagCompound representativeStackTag(ItemStack stack) {
            if (stack == null) return new NBTTagCompound();
            NBTTagCompound tag = stack.writeToNBT(new NBTTagCompound());
            tag.removeTag("Count");
            return tag;
        }

        private NBTTagCompound representativeRuleIdentity(boolean input) {
            NBTTagCompound identity = new NBTTagCompound();
            if (input) {
                identity.setBoolean("Molten", this.moltenMode);
                if (this.moltenMode) identity.setString("Rule", this.moltenInput == null ? "" : this.moltenInput.getMatcher());
                else if (this.inputEntry != null) identity.setTag("Rule", representativeEntry(this.inputEntry));
            } else {
                identity.setBoolean("Molten", this.moltenOutputMode);
                if (this.moltenOutputMode) identity.setString("Rule", this.moltenOutput.getMatcher());
                else if (this.outputEntry != null) identity.setTag("Rule", representativeEntry(this.outputEntry));
            }
            return identity;
        }

        private void observeRepresentativeIdentity() {
            NBTTagCompound identity = representativeIdentity();
            NBTTagCompound inputIdentity = representativeRuleIdentity(true);
            NBTTagCompound outputIdentity = representativeRuleIdentity(false);
            boolean contextChanged = !identity.equals(this.representativeIdentity);
            if (!inputIdentity.equals(this.representativeInputIdentity)
                || contextChanged && this.representativeInputFromCache) {
                this.representativeInput = null;
                this.representativeInputFromCache = false;
                if (this.moltenInput != null) this.moltenInput = this.moltenInput.withDisplayStack(null);
            }
            if (!outputIdentity.equals(this.representativeOutputIdentity)
                || contextChanged && this.representativeOutputFromCache) {
                this.representativeOutput = null;
                this.representativeOutputFromCache = false;
                if (this.moltenOutput != null) this.moltenOutput = this.moltenOutput.withDisplayStack(null);
            }
            this.representativeIdentity = identity;
            this.representativeInputIdentity = inputIdentity;
            this.representativeOutputIdentity = outputIdentity;
        }

        private void setDroppedRepresentative(boolean input, ItemStack stack) {
            observeRepresentativeIdentity();
            if (input) {
                this.representativeInput = singleIconStack(stack);
                this.representativeInputFromCache = false;
                if (this.moltenMode) this.moltenInput = this.moltenInput.withDisplayStack(this.representativeInput);
            } else {
                this.representativeOutput = singleIconStack(stack);
                this.representativeOutputFromCache = false;
                if (this.moltenOutputMode) this.moltenOutput = this.moltenOutput.withDisplayStack(this.representativeOutput);
            }
        }

        private List<String> ruleRepresentativeTooltip(boolean input) {
            ItemStack stack = input ? this.representativeInput : this.representativeOutput;
            String rule = isFluidRule(input) ? getMoltenRule(input).getMatcher()
                : (input ? this.inputEntry : this.outputEntry).getMatcher();
            if (stack == null) return java.util.Collections.singletonList(rule);
            net.minecraftforge.fluids.FluidStack fluid = FixedFluidSupport.getFluid(stack);
            return java.util.Arrays.asList(rule, fluid == null ? stack.getDisplayName() : fluid.getLocalizedName());
        }

        private void observeConfiguration(NBTTagCompound configuration) {
            configuration = rawGenerationConfig(configuration);
            if (!java.util.Objects.equals(this.observedConfiguration, configuration)) {
                this.observedConfiguration = configuration == null ? null : (NBTTagCompound) configuration.copy();
                if (this.pendingValidationConfiguration != null || !this.validationRows.isEmpty()
                    || this.validationRunning) this.validationStale = true;
                this.pendingValidation = null;
                this.validationRunning = false;
            }
        }

        private boolean canValidate() {
            return (this.moltenMode ^ this.moltenOutputMode) && !this.legacyConfiguration && !this.validationRunning
                && (!this.moltenMode || this.moltenInput.isValid())
                && (!this.moltenOutputMode || this.moltenOutput.isValid()) && areInputAmountsValid();
        }

        private boolean canOpenValidation() {
            return !this.legacyConfiguration && !this.validationRunning && (canValidate() || !this.removedRecipes.isEmpty());
        }

        private void openValidation() {
            if (!canOpenValidation()) return;
            if (!canValidate()) {
                this.pendingValidation = null;
                this.validationRunning = false;
                this.validationPage = true;
                this.previewPage = false;
                this.dedupePage = false;
                this.excludePage = false;
                this.showRemovedValidation = true;
                this.validationPageIndex = 0;
                this.validationFailure = "gui.composite_wildcardpattern.validation_unsupported";
                refreshValidationView();
                return;
            }
            this.showRemovedValidation = false;
            ItemStack preview = buildStack();
            if (preview == null) return;
            generatePreview(preview);
            this.pendingValidation = new ArrayList<>(this.cachedRawPatterns);
            this.pendingValidationConfiguration = rawGenerationConfig(this.cachedConfiguration);
            this.validationRows.clear();
            this.visibleValidationRows.clear();
            this.validationKeys.clear();
            this.visibleValidationKeys.clear();
            this.removedDisplayPatterns.clear();
            this.removedValidationCount = this.removedRecipes.size();
            this.exclusionError = "";
            this.validationFailure = "";
            this.validationStale = false;
            this.validationRunning = true;
            this.previewPage = false;
            this.dedupePage = false;
            this.excludePage = false;
            this.validationPage = true;
            this.validationPageIndex = 0;
        }

        private void runPendingValidation() {
            if (this.pendingValidation == null) return;
            List<CompositeWildcardPatternGenerator.GeneratedPattern> patterns = this.pendingValidation;
            this.pendingValidation = null;
            ItemStack current = buildStack();
            if (current == null || !this.pendingValidationConfiguration.equals(
                rawGenerationConfig(normalizedGenerationConfig(CompositeWildcardPatternState.exportConfig(current))))) {
                this.validationStale = true;
                this.validationRunning = false;
                return;
            }
            try {
                this.validationRows.addAll(CompositeMoltenPatternValidator.validate(patterns).rows);
            } catch (LinkageError | RuntimeException e) {
                this.validationFailure = "gui.composite_wildcardpattern.molten_reason.recipes_unavailable";
            } finally {
                this.validationRunning = false;
                refreshValidationView();
            }
        }

        private String getValidationStatus() {
            if (this.validationRunning) return tr("gui.composite_wildcardpattern.validation_running");
            if (this.validationStale) return tr("gui.composite_wildcardpattern.validation_stale");
            if (!this.exclusionError.isEmpty()) return tr(this.exclusionError);
            if (!this.validationFailure.isEmpty()) return tr(this.validationFailure);
            if (this.validationRows.isEmpty()) return tr("gui.wildcardpattern.preview_empty");
            return tr("gui.composite_wildcardpattern.validation_ready");
        }

        private String getMainStatus() {
            String error = getInputError();
            if (!error.isEmpty()) return error;
            if (this.validationRunning) return tr("gui.composite_wildcardpattern.validation_running");
            if (!this.exclusionError.isEmpty()) return tr(this.exclusionError);
            return "";
        }

        private int getValidationPageCount() {
            return Math.max(1, (this.visibleValidationRows.size() + VALIDATION_LINES - 1) / VALIDATION_LINES);
        }

        private CompositeMoltenPatternValidator.ValidationRow getValidationRow(int index) {
            int absolute = this.validationPageIndex * VALIDATION_LINES + index;
            return absolute >= 0 && absolute < this.visibleValidationRows.size() ? this.visibleValidationRows.get(absolute) : null;
        }

        private void refreshValidationView() {
            this.visibleValidationRows.clear();
            this.visibleValidationKeys.clear();
            this.removedValidationCount = this.removedRecipes.size();
            Map<NBTTagCompound, CompositeMoltenPatternValidator.ValidationRow> checked = new java.util.HashMap<>();
            for (CompositeMoltenPatternValidator.ValidationRow row : this.validationRows) checked.put(validationKey(row), row);
            if (this.showRemovedValidation) {
                for (NBTTagCompound key : this.removedRecipes) {
                    this.visibleValidationKeys.add(key);
                    this.visibleValidationRows.add(checked.get(key));
                    if (!this.removedDisplayPatterns.containsKey(key)) {
                        this.removedDisplayPatterns.put(key, CompositeRecipeExclusions.patternForKey(key));
                    }
                }
            } else {
                for (CompositeMoltenPatternValidator.ValidationRow row : this.validationRows) {
                    NBTTagCompound key = validationKey(row);
                    if (!this.removedRecipes.contains(key)) {
                        this.visibleValidationKeys.add(key);
                        this.visibleValidationRows.add(row);
                    }
                }
            }
            this.validationPageIndex = Math.min(this.validationPageIndex, getValidationPageCount() - 1);
        }

        private NBTTagCompound visibleValidationKey(int index) {
            int absolute = this.validationPageIndex * VALIDATION_LINES + index;
            return absolute >= 0 && absolute < this.visibleValidationKeys.size() ? this.visibleValidationKeys.get(absolute) : null;
        }

        private CompositeWildcardPatternGenerator.GeneratedPattern validationPattern(int index) {
            CompositeMoltenPatternValidator.ValidationRow row = getValidationRow(index);
            return row != null ? row.pattern : this.removedDisplayPatterns.get(visibleValidationKey(index));
        }

        private String storedIngredientLabel(NBTTagCompound ingredient) {
            return ingredient.getString("Name") + " " + ingredient.getLong("Amount")
                + ("fluid".equals(ingredient.getString("Kind")) ? " mB" : "x @" + ingredient.getInteger("Damage"));
        }

        private String storedInputLabel(NBTTagCompound key) {
            if (key == null) return "";
            NBTTagList inputs = key.getTagList("Inputs", 10);
            List<String> labels = new ArrayList<>();
            for (int i = 0; i < inputs.tagCount(); i++) labels.add(storedIngredientLabel(inputs.getCompoundTagAt(i)));
            return String.join(" + ", labels);
        }

        private NBTTagCompound validationKey(CompositeMoltenPatternValidator.ValidationRow row) {
            if (row == null) return null;
            if (!this.validationKeys.containsKey(row.pattern)) {
                this.validationKeys.put(row.pattern, CompositeRecipeExclusions.keyFor(row.pattern));
            }
            return this.validationKeys.get(row.pattern);
        }

        private boolean canEditValidationRow(int index) {
            return !this.validationRunning && !this.legacyConfiguration && visibleValidationKey(index) != null
                && (this.showRemovedValidation || !this.validationStale && getValidationRow(index) != null);
        }

        private void toggleValidationRecipe(int index) {
            if (!canEditValidationRow(index)) return;
            ItemStack draft = buildStack();
            if (!this.showRemovedValidation && (draft == null || !java.util.Objects.equals(this.pendingValidationConfiguration,
                rawGenerationConfig(normalizedGenerationConfig(CompositeWildcardPatternState.exportConfig(draft)))))) {
                this.validationStale = true;
                return;
            }
            if (draft == null) {
                ItemStack held = getHeldStack();
                if (held == null) return;
                draft = held.copy();
            }
            NBTTagCompound key = visibleValidationKey(index);
            java.util.LinkedHashSet<NBTTagCompound> next = new java.util.LinkedHashSet<>(this.removedRecipes);
            if (!next.remove(key)) next.add(key);
            try {
                CompositeRecipeExclusions.set(draft, new ArrayList<>(next));
            } catch (IllegalArgumentException e) {
                this.exclusionError = "gui.composite_wildcardpattern.molten_reason." + e.getMessage();
                return;
            }
            this.removedRecipes.clear();
            this.removedRecipes.addAll(next);
            this.exclusionError = "";
            refreshValidationView();
            refreshActivePage();
        }

        private int validationColor(int index) {
            CompositeMoltenPatternValidator.ValidationRow row = getValidationRow(index);
            return row == null ? visibleValidationKey(index) == null ? 0 : 0xFFA26A17
                : row.status == CompositeMoltenPatternValidator.Status.MATCHED ? 0xFF236B3C
                : row.status == CompositeMoltenPatternValidator.Status.UNMATCHED ? 0xFF983333 : 0xFFA26A17;
        }

        private String getValidationRowStatus(int index) {
            CompositeMoltenPatternValidator.ValidationRow row = getValidationRow(index);
            return row == null ? visibleValidationKey(index) == null ? "" : tr("gui.composite_wildcardpattern.validation_pending")
                : tr("gui.composite_wildcardpattern.validation_"
                + row.status.name().toLowerCase(java.util.Locale.ROOT));
        }

        private String getValidationInput(int index) {
            CompositeWildcardPatternGenerator.GeneratedPattern pattern = validationPattern(index);
            if (pattern == null) return storedInputLabel(visibleValidationKey(index));
            String line = summarize(pattern.inputStacks, pattern.outputStack, java.util.Collections.emptyList());
            int arrow = line.lastIndexOf(" -> ");
            return arrow < 0 ? line : line.substring(0, arrow);
        }

        private String getResultText(Page page, int index, boolean output) {
            if (page == Page.VALIDATION) {
                CompositeMoltenPatternValidator.ValidationRow row = getValidationRow(index);
                if (row == null) {
                    NBTTagCompound stored = visibleValidationKey(index);
                    if (stored != null) {
                        CompositeWildcardPatternGenerator.GeneratedPattern pattern = validationPattern(index);
                        return output ? "-> " + (pattern == null ? storedIngredientLabel(stored.getCompoundTag("Output"))
                            : formatPreviewStack(pattern.outputStack)) : getValidationInput(index);
                    }
                    return index == 0 && !output ? !this.validationFailure.isEmpty() ? tr(this.validationFailure)
                        : this.validationRunning ? tr("gui.composite_wildcardpattern.validation_running")
                            : tr("gui.wildcardpattern.preview_empty") : "";
                }
                if (output) return "-> " + formatPreviewStack(row.pattern.outputStack, this.moltenOutputMode ? this.moltenOutput.getUnit() : "mB")
                    + (row.machineTools.isEmpty() ? "" : " [" + tr("gui.composite_wildcardpattern.machine_tools_short") + "]");
                String line = summarize(row.pattern.inputStacks, row.pattern.outputStack,
                    java.util.Collections.emptyList());
                int arrow = line.lastIndexOf(" -> ");
                String status = tr("gui.composite_wildcardpattern.validation_" + row.status.name().toLowerCase(java.util.Locale.ROOT));
                return status + ": " + (arrow < 0 ? line : line.substring(0, arrow));
            }
            PreviewRow row = getPreviewRow(index);
            if (row == null) return !output && this.previewRows.isEmpty()
                ? index < this.previewDiagnostics.size() ? tr(this.previewDiagnostics.get(index))
                    : index == 0 ? tr("gui.wildcardpattern.preview_empty") : "" : "";
            if (output) return "-> " + row.outputLabel;
            int arrow = row.line.lastIndexOf(" -> ");
            return arrow < 0 ? row.line : row.line.substring(0, arrow);
        }

        private List<String> getResultTooltip(Page page, int index) {
            List<String> lines = new ArrayList<>();
            if (page == Page.VALIDATION) {
                CompositeMoltenPatternValidator.ValidationRow row = getValidationRow(index);
                if (row == null) {
                    List<String> pending = new ArrayList<>();
                    pending.addAll(tooltipLines(getValidationRowStatus(index)));
                    pending.addAll(tooltipLines(getValidationInput(index)));
                    pending.addAll(tooltipLines(getResultText(page, index, true)));
                    return pending;
                }
                lines.add(summarize(row.pattern.inputStacks, row.pattern.outputStack, java.util.Collections.emptyList()));
                for (String diagnostic : row.diagnostics) lines.add(tr(diagnostic));
                if (!row.machineTools.isEmpty()) lines.add(tr("gui.composite_wildcardpattern.machine_tools"));
                for (ItemStack tool : row.machineTools) lines.add(formatPreviewStack(tool));
            } else {
                PreviewRow row = getPreviewRow(index);
                if (row != null) lines.add(row.line);
                else lines.add(getResultText(page, index, false));
            }
            List<String> wrapped = new ArrayList<>();
            for (String line : lines) wrapped.addAll(tooltipLines(line));
            return wrapped;
        }

        private void openPreview() {
            if (this.legacyConfiguration) return;
            this.validationPage = false;
            this.dedupePage = false;
            this.excludePage = false;
            this.previewPage = true;
            this.previewPageIndex = 0;
            rebuildPreview();
        }

        private void openExcludeEditor() {
            this.validationPage = false;
            this.excludeReturnPreview = this.previewPage;
            this.previewPage = false;
            this.dedupePage = false;
            this.excludeDraft = "";
            this.excludePageIndex = 0;
            this.excludePage = true;
        }

        private void closeExcludeEditor() {
            this.excludePage = false;
            if (this.excludeReturnPreview) {
                this.previewPage = true;
                rebuildPreview();
            }
            this.excludeReturnPreview = false;
        }

        private void openDedupe() {
            if (this.legacyConfiguration) return;
            this.validationPage = false;
            this.previewPage = false;
            this.excludePage = false;
            this.dedupePage = true;
            this.dedupePageIndex = 0;
            rebuildDedupe();
        }

        private void setCurrentExcludeValue(String value) {
            this.globalExclude = value == null ? "" : value;
            if (this.globalExclude.trim().isEmpty()) {
                this.excludePageIndex = 0;
            }
            refreshActivePage();
        }

        private String getExcludeSummary() {
            return this.globalExclude == null || this.globalExclude.trim().isEmpty()
                ? tr("gui.wildcardpattern.exclude_empty")
                : this.globalExclude;
        }

        private List<String> getCurrentExcludeTokens() {
            List<String> tokens = new ArrayList<>();
            if (this.globalExclude == null || this.globalExclude.trim().isEmpty()) {
                return tokens;
            }
            for (String token : this.globalExclude.split("[,;\\s]+")) {
                String trimmed = token == null ? "" : token.trim();
                if (!trimmed.isEmpty()) {
                    tokens.add(trimmed);
                }
            }
            return tokens;
        }

        private String getCurrentExcludeToken(int lineIndex) {
            int absolute = this.excludePageIndex * EXCLUDE_LINES + lineIndex;
            List<String> tokens = getCurrentExcludeTokens();
            return absolute >= 0 && absolute < tokens.size() ? tokens.get(absolute) : "";
        }

        private void addCurrentExcludeDraft() {
            addCurrentExcludeToken(this.excludeDraft);
            this.excludeDraft = "";
        }

        private void addCurrentExcludeToken(String value) {
            String token = value == null ? "" : value.trim();
            if (token.isEmpty()) {
                return;
            }
            List<String> tokens = getCurrentExcludeTokens();
            for (String existing : tokens) {
                if (existing.equalsIgnoreCase(token)) {
                    return;
                }
            }
            tokens.add(token);
            setCurrentExcludeValue(String.join(" ", tokens));
            this.excludePageIndex = Math.max(0, getExcludePageCount() - 1);
        }

        private void removeCurrentExcludeToken(int lineIndex) {
            int absolute = this.excludePageIndex * EXCLUDE_LINES + lineIndex;
            List<String> tokens = getCurrentExcludeTokens();
            if (absolute < 0 || absolute >= tokens.size()) {
                return;
            }
            tokens.remove(absolute);
            setCurrentExcludeValue(String.join(" ", tokens));
            if (this.excludePageIndex >= getExcludePageCount()) {
                this.excludePageIndex = Math.max(0, getExcludePageCount() - 1);
            }
        }

        private void multiplyAll() {
            scaleAll(true);
        }

        private void divideAll() {
            scaleAll(false);
        }

        private void scaleAll(boolean multiplying) {
            if (this.moltenMode || this.moltenOutputMode) {
                ItemStack scaled = buildStack();
                if (scaled == null) return;
                CompositeWildcardPatternState.applyBitModification(scaled, multiplying ? 1 : -1);
                this.moltenInput = CompositeWildcardPatternState.getMoltenInput(scaled);
                this.moltenOutput = CompositeWildcardPatternState.getMoltenOutput(scaled);
                this.inputEntry = CompositeWildcardPatternState.getWildcardInput(scaled);
                this.outputEntry = CompositeWildcardPatternState.getWildcardOutput(scaled);
                this.fixedInputs.clear();
                this.fixedInputs.addAll(CompositeWildcardPatternState.getFixedInputs(scaled));
            } else {
                scaleEntry(this.inputEntry, multiplying);
                scaleEntry(this.outputEntry, multiplying);
                for (ItemStack fixed : this.fixedInputs) {
                    scaleFixed(fixed, multiplying);
                }
            }
            refreshActivePage();
        }

        private static void scaleEntry(WildcardPatternEntry entry, boolean multiplying) {
            if (entry == null || entry.isEmpty()) {
                return;
            }
            if (multiplying) {
                entry.multiplyAmount(2);
            } else {
                entry.divideAmount(2);
            }
        }

        private static void scaleFixed(ItemStack fixed, boolean multiplying) {
            if (fixed == null || fixed.getItem() == null) {
                return;
            }
            if (multiplying) {
                fixed.stackSize = fixed.stackSize > Integer.MAX_VALUE / 2 ? Integer.MAX_VALUE : Math.max(1, fixed.stackSize * 2);
            } else {
                fixed.stackSize = Math.max(1, fixed.stackSize / 2);
            }
        }

        private void refreshActivePage() {
            observeRepresentativeIdentity();
            observeConfiguration();
            if (this.previewPage) {
                rebuildPreview();
            } else if (this.dedupePage) {
                rebuildDedupe();
            } else {
                this.previewDiagnostics.clear();
            }
        }

        private boolean isFluidRule(boolean input) { return input ? this.moltenMode : this.moltenOutputMode; }
        private CompositeMoltenInput getMoltenRule(boolean input) { return input ? this.moltenInput : this.moltenOutput; }
        private void setMoltenRule(boolean input, CompositeMoltenInput rule) {
            if (input) this.moltenInput = rule; else this.moltenOutput = rule;
        }
        private void setFluidRule(boolean input, boolean fluid) {
            if (input) this.moltenMode = fluid; else this.moltenOutputMode = fluid;
        }
        private boolean isInvalidMoltenAmount(boolean input) {
            return isFluidRule(input) && (input ? this.invalidMoltenAmount : this.invalidMoltenOutputAmount);
        }
        private void setInvalidMoltenAmount(boolean input, boolean invalid) {
            if (input) this.invalidMoltenAmount = invalid; else this.invalidMoltenOutputAmount = invalid;
        }
        private void setMoltenError(boolean input, String error) {
            if (input) this.moltenError = error; else this.moltenOutputError = error;
        }
        private String getEntryModeKey(boolean input) {
            boolean oreDict = isFluidRule(input) || (input ? this.inputEntry : this.outputEntry).isOreDict();
            return oreDict ? "gui.wildcardpattern.mode_oredict" : "gui.wildcardpattern.mode_name";
        }

        private boolean updateInputMatcher(String value) { return updateEntryMatcher(value, true); }

        /** Explicit molten rules stay within Ore mode, independently on either side. */
        private boolean updateEntryMatcher(String value, boolean input) {
            boolean wasMolten = isFluidRule(input);
            EntryRef ref = input ? this.wildcardInput : this.wildcardOutput;
            WildcardPatternEntry entry = ref.get();
            String matcher = value == null ? "" : value.trim();
            boolean oreDict = wasMolten || entry.isOreDict();
            boolean autoOreDict = entry.isEmpty() && WildcardPatternEntry.looksLikeOreDictPattern(matcher);
            if ((oreDict || autoOreDict) && CompositeWildcardRuleEditing.isMoltenMatcher(matcher)) {
                ref.set(CompositeWildcardRuleEditing.emptyEntry(entry, true));
                setFluidRule(input, true);
                setMoltenRule(input, getMoltenRule(input).withMatcher(matcher));
            } else {
                if (wasMolten) {
                    entry = CompositeWildcardRuleEditing.emptyEntry(entry, true);
                    setFluidRule(input, false);
                    setMoltenRule(input, getMoltenRule(input).withMatcher(""));
                    setInvalidMoltenAmount(input, false);
                }
                ref.set(CompositeWildcardRuleEditing.updateMatcher(entry, matcher));
            }
            setMoltenError(input, isFluidRule(input) && !Loader.isModLoaded("ae2fc")
                ? "gui.composite_wildcardpattern.molten_dependency_missing" : "");
            return wasMolten != isFluidRule(input);
        }

        private String getEntryText(EntryRef entry, boolean input) {
            return isFluidRule(input) ? getMoltenRule(input).getMatcher()
                : entry.get().isEmpty() ? "" : entry.get().getLabel();
        }

        private String getEntryAmount(EntryRef entry, boolean input) {
            CompositeMoltenInput rule = getMoltenRule(input);
            return isFluidRule(input) ? FixedFluidSupport.formatAmount(rule.getAmount(), rule.getUnit())
                : formatAmount(entry.get().getAmountLong());
        }

        private boolean areInputAmountsValid() {
            return !isInvalidMoltenAmount(true) && !isInvalidMoltenAmount(false) && areFixedInputsValid();
        }

        private void updateMoltenAmount(String value) { updateMoltenAmount(value, true); }
        private void updateMoltenAmount(String value, boolean input) {
            try {
                CompositeMoltenInput rule = getMoltenRule(input);
                setMoltenRule(input, rule.withAmount(FixedFluidSupport.parseAmount(value, rule.getUnit())));
                setInvalidMoltenAmount(input, false);
            } catch (IllegalArgumentException e) { setInvalidMoltenAmount(input, true); }
        }

        private String getInputError() {
            if (this.legacyConfiguration) return tr("tooltip.composite_wildcardpattern.legacy_config");
            if (!areInputAmountsValid()) return tr("gui.composite_wildcardpattern.invalid_fluid");
            if (this.moltenMode && this.moltenOutputMode) return tr("gui.composite_wildcardpattern.both_molten_unsupported");
            if (!this.moltenError.isEmpty()) return tr(this.moltenError);
            if (!this.moltenOutputError.isEmpty()) return tr(this.moltenOutputError);
            if (this.moltenOutputMode && !this.moltenOutput.isValid()) return tr("gui.composite_wildcardpattern.molten_rule_hint");
            if (this.moltenMode && !this.moltenInput.isValid()) {
                return tr("gui.composite_wildcardpattern.molten_rule_hint");
            }
            return this.previewDiagnostics.isEmpty() ? "" : tr(this.previewDiagnostics.get(0));
        }

        private List<CompositeWildcardPatternGenerator.GeneratedPattern> generatePreview(ItemStack preview) {
            observeRepresentativeIdentity();
            NBTTagCompound key = normalizedGenerationConfig(CompositeWildcardPatternState.exportConfig(preview));
            observeConfiguration(key);
            if (this.cachedRawPatterns == null
                || !java.util.Objects.equals(rawGenerationConfig(key), rawGenerationConfig(this.cachedConfiguration))) {
                if (this.moltenMode || this.moltenOutputMode) {
                    CompositeMoltenRecipeExpander.Result result = CompositeWildcardPatternGenerator.generateRawMoltenPreview(preview);
                    this.cachedRawPatterns = result.patterns;
                    this.cachedDiagnostics = result.diagnostics;
                    this.cachedOutputOptions = result.outputOptions;
                } else {
                    this.cachedRawPatterns = CompositeWildcardPatternGenerator.generateRawPreviewPatterns(preview);
                    this.cachedDiagnostics = java.util.Collections.emptyList();
                    this.cachedOutputOptions = java.util.Collections.emptyMap();
                }
            }
            if (this.cachedPatterns == null || !key.equals(this.cachedConfiguration)) {
                this.cachedPatterns = CompositeWildcardPatternGenerator.filterPreviewPatterns(preview, this.cachedRawPatterns);
            }
            this.cachedConfiguration = key;
            this.previewDiagnostics.clear();
            this.previewDiagnostics.addAll(this.cachedDiagnostics);
            this.moltenOutputOptions.clear();
            this.moltenOutputOptions.putAll(this.cachedOutputOptions);
            this.moltenDedupeOptions.clear();
            if (!this.cachedPatterns.isEmpty()) {
                if (this.representativeInput == null || this.representativeInputFromCache) {
                    this.representativeInput = singleIconStack(this.cachedPatterns.get(0).inputStack);
                    this.representativeInputFromCache = true;
                }
                if (this.representativeOutput == null || this.representativeOutputFromCache) {
                    this.representativeOutput = singleIconStack(this.cachedPatterns.get(0).outputStack);
                    this.representativeOutputFromCache = true;
                }
                if (this.moltenMode) this.moltenInput = this.moltenInput.withDisplayStack(this.representativeInput);
                if (this.moltenOutputMode) this.moltenOutput = this.moltenOutput.withDisplayStack(this.representativeOutput);
            } else {
                if (this.representativeInputFromCache) {
                    this.representativeInput = null;
                    this.representativeInputFromCache = false;
                    if (this.moltenMode) this.moltenInput = this.moltenInput.withDisplayStack(null);
                }
                if (this.representativeOutputFromCache) {
                    this.representativeOutput = null;
                    this.representativeOutputFromCache = false;
                    if (this.moltenOutputMode) this.moltenOutput = this.moltenOutput.withDisplayStack(null);
                }
            }
            return this.cachedPatterns;
        }

        private void addInvalidPreviewDiagnostic() {
            this.previewDiagnostics.add(!areFixedInputsValid() ? "gui.composite_wildcardpattern.molten_reason.invalid_fixed"
                : this.moltenMode && (this.invalidMoltenAmount || !this.moltenInput.isValid())
                    ? "gui.composite_wildcardpattern.molten_reason.invalid_input"
                    : this.moltenMode ? "gui.composite_wildcardpattern.molten_dependency_missing"
                        : "gui.wildcardpattern.preview_empty");
        }

        private void rebuildPreview() {
            this.previewRows.clear();
            this.allPreviewRows.clear();
            this.previewDiagnostics.clear();
            ItemStack preview = buildStack();
            if (preview == null) {
                addInvalidPreviewDiagnostic();
                return;
            }
            List<PreviewRow> rawRows = new ArrayList<>();
            for (CompositeWildcardPatternGenerator.GeneratedPattern pattern : generatePreview(preview)) {
                List<String> units = new ArrayList<>();
                units.add(this.moltenMode ? this.moltenInput.getUnit() : "mB");
                for (int i = 0; i < this.fixedInputs.size(); i++) {
                    if (this.fixedInputs.get(i) != null) units.add(this.fixedUnits.get(i));
                }
                String line = summarize(pattern.inputStacks, pattern.outputStack, units);
                String excludeToken = getPreviewExcludeToken(pattern.inputStack, pattern.outputStack, pattern.materialName);
                rawRows.add(
                    new PreviewRow(
                        pattern.materialName,
                        excludeToken,
                        getOutputExcludeToken(pattern.outputStack, pattern.materialName),
                        line,
                        getOutputIdentity(pattern.outputStack),
                        formatPreviewStack(pattern.outputStack, this.moltenOutputMode ? this.moltenOutput.getUnit() : "mB"),
                        0,
                        pattern.machineTools));
            }
            Map<String, Integer> outputCounts = countOutputIdentities(rawRows);
            for (PreviewRow row : rawRows) {
                int duplicateCount = getDuplicateCount(outputCounts, row.outputKey);
                PreviewRow displayRow = new PreviewRow(
                    row.materialName,
                    row.excludeToken,
                    row.outputExcludeToken,
                    row.line,
                    row.outputKey,
                    row.outputLabel,
                    duplicateCount,
                    row.machineTools);
                this.allPreviewRows.add(displayRow);
            }
            filterPreview();
        }

        private void filterPreview() {
            this.previewRows.clear();
            String filter = this.previewSearch == null ? "" : this.previewSearch.trim();
            for (PreviewRow row : this.allPreviewRows) {
                if (!filter.isEmpty() && !NechSearchCompat.matches(row.line, filter)
                    && !NechSearchCompat.matches(row.materialName, filter)
                    && !NechSearchCompat.matches(row.excludeToken, filter)
                    && !NechSearchCompat.matches(row.outputExcludeToken, filter)
                    && !NechSearchCompat.matches(row.outputLabel, filter)) continue;
                this.previewRows.add(row);
            }
            sortDuplicateOutputsFirst(this.previewRows);
            this.previewPageIndex = Math.min(this.previewPageIndex, getPreviewPageCount() - 1);
        }

        private void rebuildDedupe() {
            this.dedupeRows.clear();
            this.previewDiagnostics.clear();
            ItemStack preview = buildStack();
            if (preview == null) {
                this.allDedupeRows.clear();
                this.dedupeConfiguration = null;
                addInvalidPreviewDiagnostic();
                return;
            }
            NBTTagCompound configuration = CompositeWildcardPatternState.exportConfig(preview);
            configuration.removeTag("CompositeWildcardExpandedPatternCount");
            configuration.getCompoundTag("CompositeMoltenInput").removeTag("Display");
            configuration.getCompoundTag("CompositeMoltenOutput").removeTag("Display");
            if (!configuration.equals(this.dedupeConfiguration)) {
                List<DedupeRow> rows = new ArrayList<>();
                List<CompositeWildcardPatternGenerator.GeneratedPattern> patterns = generatePreview(preview);
                Map<String, Integer> duplicateOutputs = collectDuplicateOutputCounts(patterns);
                java.util.Set<String> materials = new java.util.LinkedHashSet<>();
                if (this.moltenMode) materials.addAll(this.moltenOutputOptions.keySet());
                else for (CompositeWildcardPatternGenerator.GeneratedPattern pattern : patterns) materials.add(pattern.materialName);
                for (String materialName : materials) collectDedupeRow(rows, materialName, duplicateOutputs);
                sortDuplicateDedupeRowsFirst(rows);
                this.allDedupeRows.clear();
                for (DedupeRow row : rows) {
                    row.prepareDisplay(this, findMaterialPattern(row.materialName));
                    this.allDedupeRows.add(row);
                }
                this.dedupeConfiguration = configuration;
            }
            filterDedupe();
        }

        private void filterDedupe() {
            this.dedupeRows.clear();
            String filter = this.dedupeSearch == null ? "" : this.dedupeSearch.trim();
            for (DedupeRow row : this.allDedupeRows) if (row.matches(this, filter)) this.dedupeRows.add(row);
            this.dedupePageIndex = Math.min(this.dedupePageIndex, getDedupePageCount() - 1);
        }

        private void collectDedupeRow(List<DedupeRow> rows, String materialName, Map<String, Integer> duplicateOutputs) {
            int duplicateCount = getDuplicateCount(duplicateOutputs, getDedupeDuplicateKey(materialName));
            if (this.moltenMode) {
                List<ItemStack> actualOutputs = this.moltenOutputOptions.get(materialName);
                if (actualOutputs == null || actualOutputs.isEmpty()) return;
                Map<String, List<ItemStack>> grouped = new java.util.LinkedHashMap<>();
                for (ItemStack output : actualOutputs) {
                    String oreName = CompositeMoltenRecipeExpander.getOutputOreName(output, materialName, this.outputEntry);
                    if (!oreName.isEmpty()) grouped.computeIfAbsent(oreName, ignored -> new ArrayList<>()).add(output);
                }
                for (Map.Entry<String, List<ItemStack>> group : grouped.entrySet()) {
                    String oreName = group.getKey();
                    List<ItemStack> options = group.getValue();
                    this.moltenDedupeOptions.put(oreName, options);
                    ItemStack preferred = this.preferredOreStacks.get(oreName);
                    boolean canSwitch = options.size() > 1 || preferred != null && !containsExactVariant(options, preferred);
                    if (canSwitch) rows.add(new DedupeRow(materialName, null, oreName, false, true, duplicateCount,
                        "molten" + materialName));
                }
                return;
            }
            String inputOreName = getOreName(this.inputEntry, materialName);
            String outputOreName = getOreName(this.outputEntry, materialName);
            boolean inputDuplicate = hasDuplicateOptions(inputOreName);
            boolean outputDuplicate = hasDuplicateOptions(outputOreName);
            if (!inputDuplicate && !outputDuplicate) {
                return;
            }
            rows.add(new DedupeRow(materialName, inputOreName, outputOreName, inputDuplicate, outputDuplicate, duplicateCount));
        }

        private Map<String, Integer> collectDuplicateOutputCounts(List<CompositeWildcardPatternGenerator.GeneratedPattern> patterns) {
            List<PreviewRow> generatedRows = new ArrayList<>();
            for (CompositeWildcardPatternGenerator.GeneratedPattern pattern : patterns) {
                String outputKey = getOutputIdentity(pattern.outputStack);
                if (outputKey.isEmpty()) {
                    continue;
                }
                generatedRows.add(
                    new PreviewRow(
                        pattern.materialName,
                        "",
                        getOutputExcludeToken(pattern.outputStack, pattern.materialName),
                        "",
                        outputKey,
                        "",
                        0));
            }
            Map<String, Integer> outputCounts = countOutputIdentities(generatedRows);
            Map<String, Integer> duplicateOutputs = new java.util.LinkedHashMap<>();
            for (PreviewRow row : generatedRows) {
                int duplicateCount = getDuplicateCount(outputCounts, row.outputKey);
                if (duplicateCount <= 1) {
                    continue;
                }
                String key = getDedupeDuplicateKey(row.materialName);
                Integer current = duplicateOutputs.get(key);
                if (current == null || duplicateCount > current.intValue()) {
                    duplicateOutputs.put(key, Integer.valueOf(duplicateCount));
                }
            }
            return duplicateOutputs;
        }

        private PreviewRow getPreviewRow(int lineIndex) {
            int absolute = this.previewPageIndex * PREVIEW_LINES + lineIndex;
            return absolute >= 0 && absolute < this.previewRows.size() ? this.previewRows.get(absolute) : null;
        }

        private DedupeRow getDedupeRow(int lineIndex) {
            int absolute = this.dedupePageIndex * DEDUPE_LINES + lineIndex;
            return absolute >= 0 && absolute < this.dedupeRows.size() ? this.dedupeRows.get(absolute) : null;
        }

        private int getPreviewPageCount() {
            return Math.max(1, (this.previewRows.size() + PREVIEW_LINES - 1) / PREVIEW_LINES);
        }

        private int getDedupePageCount() {
            return Math.max(1, (this.dedupeRows.size() + DEDUPE_LINES - 1) / DEDUPE_LINES);
        }

        private int getExcludePageCount() {
            return Math.max(1, (this.getCurrentExcludeTokens().size() + EXCLUDE_LINES - 1) / EXCLUDE_LINES);
        }

        private void excludeSelectedPreviewRow() {
            excludePreviewRow(0);
        }

        private void excludePreviewRow(int lineIndex) {
            PreviewRow row = getPreviewRow(lineIndex);
            if (row == null) {
                return;
            }
            String token = row.hasDuplicateOutput() && !row.outputExcludeToken.isEmpty()
                ? row.outputExcludeToken
                : row.excludeToken.isEmpty() ? row.materialName : row.excludeToken;
            if (token.isEmpty()) {
                return;
            }
            List<String> tokens = new ArrayList<>();
            if (this.globalExclude != null && !this.globalExclude.trim().isEmpty()) {
                for (String part : this.globalExclude.split("[,;\\s]+")) {
                    String trimmed = part == null ? "" : part.trim();
                    if (!trimmed.isEmpty()) {
                        tokens.add(trimmed);
                    }
                }
            }
            for (String existing : tokens) {
                if (existing.equalsIgnoreCase(token)) {
                    return;
                }
            }
            tokens.add(token);
            setCurrentExcludeValue(String.join(" ", tokens));
        }

        private String getFixedLabel(int index) {
            if (index < 0 || index >= this.fixedInputs.size()) {
                return tr("gui.composite_wildcardpattern.fixed_empty");
            }
            ItemStack fixed = this.fixedInputs.get(index);
            if (this.invalidFixedFluids[index]) return tr("gui.composite_wildcardpattern.fluid_missing");
            if (FixedFluidSupport.isFluid(fixed)) {
                net.minecraftforge.fluids.FluidStack fluid = FixedFluidSupport.getFluid(fixed);
                return fluid == null ? tr("gui.composite_wildcardpattern.fluid_missing") : fluid.getLocalizedName();
            }
            return fixed == null || fixed.getItem() == null
                ? tr("gui.composite_wildcardpattern.fixed_empty")
                : fixed.getDisplayName();
        }

        private int getFixedAmount(int index) {
            if (index < 0 || index >= this.fixedInputs.size()) {
                return 1;
            }
            ItemStack fixed = this.fixedInputs.get(index);
            return fixed == null ? 1 : Math.max(1, fixed.stackSize);
        }

        private String getFixedFormattedAmount(int index) {
            return FixedFluidSupport.isFluid(this.fixedInputs.get(index))
                ? FixedFluidSupport.formatAmount(getFixedAmount(index), this.fixedUnits.get(index))
                : formatAmount(getFixedAmount(index));
        }

        private void resetFixedSlot(int index) {
            this.fixedUnits.set(index, "mB");
            this.invalidFixedFluids[index] = false;
            this.invalidFixedAmounts[index] = false;
        }

        private boolean areFixedInputsValid() {
            for (int i = 0; i < FIXED_INPUTS; i++) {
                if (this.invalidFixedFluids[i] || this.invalidFixedAmounts[i]) return false;
            }
            return FixedFluidSupport.areValidInputs(this.fixedInputs);
        }

        private String getOreName(WildcardPatternEntry entry, String materialName) {
            if (entry == null || entry.isEmpty()) {
                return null;
            }
            ItemStack displayStack = entry.getDisplayStack();
            if (displayStack == null) {
                CompositeWildcardPatternGenerator.GeneratedPattern pattern = findMaterialPattern(materialName);
                ItemStack actual = pattern == null ? null : entry == this.inputEntry ? pattern.inputStack : pattern.outputStack;
                String key = CompositeMoltenRecipeExpander.getOutputOreName(actual, materialName, entry);
                return key.isEmpty() ? null : key;
            }
            ItemData association = GTOreDictUnificator.getAssociation(displayStack);
            if (association != null && association.hasValidPrefixMaterialData()) {
                return getPrefixName(association.mPrefix) + materialName;
            }
            int[] oreIds = OreDictionary.getOreIDs(displayStack);
            if (oreIds == null || oreIds.length == 0) {
                return null;
            }
            String bestPrefix = null;
            int bestPrefixLen = 0;
            for (int oreId : oreIds) {
                String oreName = OreDictionary.getOreName(oreId);
                if (oreName == null || oreName.isEmpty()) continue;
                for (gregtech.api.enums.OrePrefixes prefix : GTCompat.orePrefixes()) {
                    String prefixName = getPrefixName(prefix);
                    if (!prefixName.isEmpty()
                        && oreName.regionMatches(true, 0, prefixName, 0, prefixName.length())
                        && prefixName.length() > bestPrefixLen) {
                        bestPrefix = prefixName;
                        bestPrefixLen = prefixName.length();
                    }
                }
            }
            return bestPrefix == null ? null : bestPrefix + materialName;
        }

        private boolean hasDuplicateOptions(String oreName) {
            return oreName != null && OreDictionary.getOres(oreName, false).size() > 1;
        }

        private static boolean containsExactVariant(List<ItemStack> options, ItemStack target) {
            for (ItemStack option : options) {
                if (sameExactVariant(option, target)) return true;
            }
            return false;
        }

        private static boolean sameExactVariant(ItemStack left, ItemStack right) {
            return left != null && right != null && left.getItem() == right.getItem()
                && left.getItemDamage() == right.getItemDamage() && ItemStack.areItemStackTagsEqual(left, right);
        }

        private List<ItemStack> getDedupeOptions(String oreName) {
            if (this.moltenMode) {
                List<ItemStack> options = this.moltenDedupeOptions.get(oreName);
                return options == null ? java.util.Collections.emptyList() : options;
            }
            return OreDictionary.getOres(oreName, false);
        }

        private String getDedupeDuplicateKey(String materialName) {
            return materialName == null ? "" : materialName;
        }

        private String getSelectedDedupeLabel(String oreName) {
            if (oreName == null || oreName.isEmpty()) {
                return "";
            }
            java.util.List<ItemStack> options = getDedupeOptions(oreName);
            if (options == null || options.isEmpty()) {
                return tr("gui.wildcardpattern.preview_empty");
            }
            ItemStack current = this.preferredOreStacks.get(oreName);
            ItemStack target = current != null ? current : getDefaultDedupeChoice(options);
            return formatDedupeChoice(target);
        }

        private void cycleDedupeChoice(String oreName) {
            if (oreName == null || oreName.isEmpty()) {
                return;
            }
            java.util.List<ItemStack> options = getDedupeOptions(oreName);
            if (options == null || options.isEmpty()) {
                return;
            }
            ItemStack current = this.preferredOreStacks.get(oreName);
            int nextIndex = 0;
            if (current != null) {
                for (int index = 0; index < options.size(); index++) {
                    if (this.moltenMode ? sameExactVariant(options.get(index), current)
                        : OreDictionary.itemMatches(options.get(index), current, false)) {
                        nextIndex = (index + 1) % options.size();
                        break;
                    }
                }
            } else {
                ItemStack defaultChoice = getDefaultDedupeChoice(options);
                for (int index = 0; index < options.size(); index++) {
                    if (this.moltenMode ? sameExactVariant(options.get(index), defaultChoice)
                        : OreDictionary.itemMatches(options.get(index), defaultChoice, false)) {
                        nextIndex = (index + 1) % options.size();
                        break;
                    }
                }
            }
            ItemStack next = options.get(nextIndex);
            if (next != null) {
                this.preferredOreStacks.put(oreName, next.copy());
            }
            refreshActivePage();
        }

        private CompositeWildcardPatternGenerator.GeneratedPattern findMaterialPattern(String material) {
            if (this.cachedRawPatterns != null) for (CompositeWildcardPatternGenerator.GeneratedPattern pattern : this.cachedRawPatterns) {
                if (pattern.materialName.equalsIgnoreCase(material)) return pattern;
            }
            return null;
        }

        private ItemStack selectedDedupeStack(String oreName, ItemStack fallback) {
            if (oreName == null || oreName.isEmpty()) return fallback;
            ItemStack preferred = this.preferredOreStacks.get(oreName);
            if (preferred != null) return preferred;
            List<ItemStack> options = getDedupeOptions(oreName);
            return options == null || options.isEmpty() ? fallback : getDefaultDedupeChoice(options);
        }

        private String dedupeStackLabel(ItemStack actual, String oreName, String unit) {
            ItemStack selected = selectedDedupeStack(oreName, actual);
            if (selected == null) return "-";
            selected = selected.copy();
            if (actual != null) selected.stackSize = actual.stackSize;
            return formatPreviewStack(selected, unit);
        }

        private String dedupeSource(String oreName, ItemStack actual) {
            ItemStack selected = selectedDedupeStack(oreName, actual);
            if (selected == null || FixedFluidSupport.isFluid(selected)) return "";
            GameRegistry.UniqueIdentifier id = GameRegistry.findUniqueIdentifierFor(selected.getItem());
            return id == null ? "" : " [" + id.modId + "]";
        }

        private String formatDedupeChoice(ItemStack stack) {
            if (stack == null) {
                return "";
            }
            GameRegistry.UniqueIdentifier id = GameRegistry.findUniqueIdentifierFor(stack.getItem());
            String mod = id == null || id.modId == null || id.modId.isEmpty() ? "unknown" : id.modId;
            return "[" + mod + "] " + stack.getDisplayName();
        }

        private ItemStack getDefaultDedupeChoice(java.util.List<ItemStack> options) {
            for (ItemStack option : options) {
                if (option == null || option.getItem() == null) {
                    continue;
                }
                GameRegistry.UniqueIdentifier id = GameRegistry.findUniqueIdentifierFor(option.getItem());
                if (id != null && "gregtech".equalsIgnoreCase(id.modId)) {
                    return option;
                }
            }
            return options.get(0);
        }

        private String getPreviewExcludeToken(ItemStack inputStack, ItemStack outputStack, String materialName) {
            String inputOre = getAssociatedOreName(inputStack);
            if (inputOre != null && !inputOre.isEmpty()) {
                return inputOre;
            }
            String outputOre = getAssociatedOreName(outputStack);
            if (outputOre != null && !outputOre.isEmpty()) {
                return outputOre;
            }
            return materialName == null ? "" : materialName;
        }

        private String getAssociatedOreName(ItemStack stack) {
            if (stack == null) {
                return null;
            }
            ItemData association = GTOreDictUnificator.getAssociation(stack);
            if (association != null && association.hasValidPrefixMaterialData()) {
                return getPrefixName(association.mPrefix) + association.mMaterial.mMaterial.mName;
            }
            int[] oreIds = OreDictionary.getOreIDs(stack);
            if (oreIds == null || oreIds.length == 0) {
                return null;
            }
            for (int oreId : oreIds) {
                String oreName = OreDictionary.getOreName(oreId);
                if (oreName == null || oreName.isEmpty()) continue;
                for (gregtech.api.enums.OrePrefixes prefix : GTCompat.orePrefixes()) {
                    String prefixName = getPrefixName(prefix);
                    if (!prefixName.isEmpty() && oreName.regionMatches(true, 0, prefixName, 0, prefixName.length())) {
                        return oreName;
                    }
                }
            }
            return null;
        }

        private boolean save() {
            ItemStack preview = buildStack();
            ItemStack held = getHeldStack();
            if (preview == null || held == null) {
                return false;
            }
            CompositeWildcardPatternState.setExpandedPatternCount(preview, generatePreview(preview).size());
            // A preview may supply the first representative for a template without a UI hint.
            if (this.moltenMode) CompositeWildcardPatternState.setMoltenInput(preview, this.moltenInput);
            if (this.moltenOutputMode) CompositeWildcardPatternState.setMoltenOutput(preview, this.moltenOutput);
            NBTTagCompound configuration = CompositeWildcardPatternState.exportConfig(preview);
            if (!MessageUpdateCompositeWildcardConfig.fitsMessage(configuration)) {
                this.exclusionError = "gui.composite_wildcardpattern.molten_reason.exclusions_too_large";
                return false;
            }
            CompositeWildcardPatternGenerator.markAsCompositeWildcard(held);
            CompositeWildcardPatternState.applyConfig(held, configuration);
            WildcardNetwork.CHANNEL.sendToServer(new MessageUpdateCompositeWildcardConfig(this.slot, configuration));
            return true;
        }

        private ItemStack buildStack() {
            if (this.legacyConfiguration) return null;
            if (!areInputAmountsValid() || this.moltenMode && !this.moltenInput.isValid()
                || this.moltenOutputMode && !this.moltenOutput.isValid() || this.moltenMode && this.moltenOutputMode) return null;
            if ((this.moltenMode || this.moltenOutputMode) && !Loader.isModLoaded("ae2fc")) return null;
            ItemStack held = getHeldStack();
            if (held == null) {
                return null;
            }
            ItemStack preview = held.copy();
            if (this.draftReset) CompositeWildcardPatternState.resetConfiguration(preview);
            CompositeWildcardPatternGenerator.markAsCompositeWildcard(preview);
            CompositeWildcardPatternState.setWildcardInput(preview, this.inputEntry);
            if (this.moltenMode) CompositeWildcardPatternState.setMoltenInput(preview, this.moltenInput);
            CompositeWildcardPatternState.setWildcardOutput(preview, this.outputEntry);
            if (this.moltenOutputMode) CompositeWildcardPatternState.setMoltenOutput(preview, this.moltenOutput);
            else CompositeWildcardPatternState.clearMoltenOutput(preview);
            CompositeRecipeExclusions.set(preview, new ArrayList<>(this.removedRecipes));
            CompositeWildcardPatternState.setFixedInputs(preview, this.fixedInputs);
            CompositeWildcardPatternState.setFixedInputUnits(preview, this.fixedUnits);
            List<String> includes = new ArrayList<>();
            includes.add("");
            List<String> excludes = new ArrayList<>();
            excludes.add("");
            WildcardPatternConfig.apply(preview, this.globalExclude, includes, excludes);
            for (java.util.Map.Entry<String, ItemStack> entry : this.preferredOreStacks.entrySet()) {
                WildcardPatternConfig.setPreferredOreStack(preview, entry.getKey(), entry.getValue());
            }
            return preview;
        }

        private ItemStack getHeldStack() {
            return this.player.inventory.getStackInSlot(this.slot);
        }
    }
}
