package com.clfpwp.wildcardpattern.gui;

import java.lang.reflect.Method;
import java.util.function.Consumer;

import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/** Enables the installed lwjgl3ify text service without replacing MUI's cursor or selection handling. */
class CompositeSearchTextField extends WildcardFilterDropTextField {

    private boolean textInputActive;
    private static boolean apiChecked;
    private static Method beginMethod;
    private static Method endMethod;
    private final Consumer<String> listener;
    private final TextInputService textInputService;
    private String lastPublished = "";
    private Runnable enterHandler;
    private boolean inputPaused;
    private boolean inputDestroyed;

    interface TextInputService {
        boolean begin();
        void end();
    }

    CompositeSearchTextField(Consumer<String> listener) {
        this(listener, new OptionalTextInputService());
    }

    CompositeSearchTextField(Consumer<String> listener, TextInputService textInputService) {
        super(listener);
        this.listener = listener;
        this.textInputService = textInputService;
        renderer.setShadow(true);
    }

    @Override
    public boolean shouldGetFocus() {
        boolean focus = super.shouldGetFocus();
        if (focus && !this.inputPaused && !this.inputDestroyed) beginTextInput();
        return focus;
    }

    @Override
    public void onScreenUpdate() {
        super.onScreenUpdate();
        if (isFocused() && isEnabled() && !this.inputPaused && !this.inputDestroyed) beginTextInput();
        else endTextInput();
    }

    @Override
    public boolean onKeyPressed(char character, int keyCode) {
        if (!isFocused() || !isEnabled() || this.inputPaused || this.inputDestroyed) return false;
        if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
            publishChangedText();
            if (this.enterHandler != null) this.enterHandler.run();
            // Candidate confirmation can precede SDL's committed text event. Keep this field focused.
            return true;
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            removeFocus();
            return true;
        }
        if (textInputActive && suppressPhysicalText(character, keyCode, hasTextControlDown())) {
            return true;
        }
        boolean handled = super.onKeyPressed(character, keyCode);
        publishChangedText();
        return handled;
    }

    protected boolean hasTextControlDown() {
        return GuiScreen.isCtrlKeyDown();
    }

    @Override
    public CompositeSearchTextField setOnEnter(Runnable action) {
        this.enterHandler = action;
        return this;
    }

    @Override
    public void setText(String text) {
        super.setText(text);
        this.lastPublished = text;
    }

    @Override
    public boolean handleDragAndDrop(net.minecraft.item.ItemStack stack, int button) {
        boolean handled = super.handleDragAndDrop(stack, button);
        this.lastPublished = getText();
        return handled;
    }

    private void publishChangedText() {
        String text = getText();
        if (!text.equals(this.lastPublished)) {
            this.lastPublished = text;
            if (this.listener != null) this.listener.accept(text);
        }
    }

    // lwjgl3ify also sends physical ASCII keys. Committed SDL text arrives once with KEY_NONE.
    static boolean suppressPhysicalText(char character, int keyCode, boolean control) {
        return keyCode != Keyboard.KEY_NONE && character >= 32 && character != 127 && !control;
    }

    private void beginTextInput() {
        if (textInputActive) return;
        textInputActive = this.textInputService.begin();
    }

    private void endTextInput() {
        if (!textInputActive) return;
        textInputActive = false;
        this.textInputService.end();
    }

    private static final class OptionalTextInputService implements TextInputService {
        @Override
        public boolean begin() {
          try {
            if (!apiChecked) {
                apiChecked = true;
                Class<?> api = Class.forName("me.eigenraven.lwjgl3ify.api.InputEvents");
                beginMethod = api.getMethod("beginTextInput");
                endMethod = api.getMethod("endTextInput");
            }
            if (beginMethod == null || endMethod == null) return false;
            beginMethod.invoke(null);
            return true;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // Optional integration; legacy installations retain their normal keyboard path.
            return false;
        }
        }
        @Override
        public void end() {
            try { endMethod.invoke(null); }
            catch (ReflectiveOperationException | LinkageError ignored) {}
        }
    }

    @Override
    public void onRemoveFocus() {
        endTextInput();
        super.onRemoveFocus();
    }

    @Override
    public void onPause() {
        this.inputPaused = true;
        endTextInput();
        super.onPause();
    }

    @Override
    public void onResume() {
        this.inputPaused = false;
        super.onResume();
    }

    @Override
    public void onDestroy() {
        this.inputDestroyed = true;
        endTextInput();
        super.onDestroy();
    }
}
