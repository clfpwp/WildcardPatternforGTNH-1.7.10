package com.clfpwp.wildcardpattern.gui;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;

import com.gtnewhorizons.modularui.api.drawable.AdaptableUITexture;
import com.gtnewhorizons.modularui.api.drawable.IDrawable;
import com.gtnewhorizons.modularui.api.drawable.UITexture;
import com.gtnewhorizons.modularui.api.screen.ModularWindow;
import com.gtnewhorizons.modularui.api.widget.Widget;
import com.gtnewhorizons.modularui.common.widget.DrawableWidget;
import com.gtnewhorizons.modularui.common.widget.textfield.TextFieldWidget;
import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;
import com.clfpwp.wildcardpattern.item.CompositeMoltenInput;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

/** Checks resource-pack replacement at the configured drawable boundary, without a GL context. */
class CompositeResourceThemeTest {

    @Test
    void bodyAndFieldsUseReplaceableNineSliceResourcesWithoutChangingHeldConfiguration() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "replaceableSurfaces");
    }

    @Test
    void representativeAndFixedSlotsFollowTheirItemOrFluidKind() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "slotKinds");
    }

    @Test
    void toolbarKeepsReplaceableNormalHoverAndDisabledBasesBelowItsIcon() throws Exception {
        CompositeOreQueryTest.runProbe(Probe.class, "toolbarLayers");
    }

    public static class Probe extends CompositeRuleIconLifecycleTest.Probe {
        public static void replaceableSurfaces() throws Exception {
            ItemStack held = pattern();
            NBTTagCompound before = (NBTTagCompound) held.getTagCompound().copy();
            ModularWindow window = window(held);
            assertEquals(219, window.getSize().width);
            assertEquals(250, window.getSize().height);
            assertEquals(0, window.getBackground().length, "The toolbar gutter must stay transparent");
            Widget body = labelled(window, "composite:BODY");
            assertEquals(24, body.getPos().x);
            assertEquals(195, body.getSize().width);
            assertReplaceable(((DrawableWidget) body).getDrawable(), "gui/background/vanilla_background");
            int fields = 0;
            int cards = 0;
            for (Widget widget : window.getChildren()) {
                if (widget instanceof DrawableWidget && widget.getDebugLabel() != null
                    && widget.getDebugLabel().endsWith("_GROOVE")) {
                    assertReplaceable(((DrawableWidget) widget).getDrawable(), "gui/slot/item");
                    cards++;
                }
                if (!(widget instanceof TextFieldWidget)) continue;
                IDrawable[] backgrounds = backgrounds(widget);
                assertTrue(Arrays.stream(backgrounds).anyMatch(UITexture.class::isInstance),
                    "Input fields must contain a pack-replaceable texture rather than an opaque drawn rectangle");
                for (IDrawable drawable : backgrounds) {
                    if (drawable instanceof UITexture) {
                        UITexture texture = (UITexture) drawable;
                        assertTrue(texture instanceof AdaptableUITexture);
                        assertEquals("appliedenergistics2", texture.location.getResourceDomain());
                        assertEquals("textures/guis/newinterfaceterminal.png", texture.location.getResourcePath());
                        assertEquals(32 / 256f, texture.u0);
                        assertEquals(25 / 256f, texture.v0);
                        assertEquals(118 / 256f, texture.u1);
                        assertEquals(37 / 256f, texture.v1);
                    }
                }
                fields++;
            }
            assertTrue(fields >= 8, "Check the real rule, amount and auxiliary page fields");
            assertTrue(cards >= 5, "Preview and option cards must also follow the resource pack");
            assertEquals(before, held.getTagCompound(), "Selecting skin resources cannot rewrite the template");
        }

        public static void slotKinds() throws Exception {
            ItemStack items = pattern();
            CompositeWildcardPatternState.setFixedInputs(items, Collections.singletonList(items.copy()));
            ModularWindow itemWindow = window(items);
            assertRuleSlot(itemWindow, 19, false);
            assertRuleSlot(itemWindow, 61, false);
            assertFixedSlot(itemWindow, false);

            ItemStack fluids = pattern();
            CompositeWildcardPatternState.setMoltenInput(fluids, CompositeMoltenInput.of("molten*", 144, "mB"));
            CompositeWildcardPatternState.setFixedInputs(fluids,
                Collections.singletonList(FixedFluidSupport.newDrop(new FluidStack(water(), 1000))));
            ModularWindow fluidWindow = window(fluids);
            assertRuleSlot(fluidWindow, 19, true);
            assertRuleSlot(fluidWindow, 61, false);
            assertFixedSlot(fluidWindow, true);
        }

        public static void toolbarLayers() {
            for (CompositeToolbarTextures action : CompositeToolbarTextures.values()) {
                IDrawable[] normal = action.background(false, true);
                IDrawable[] hover = action.background(true, true);
                IDrawable[] disabled = action.background(false, false);
                assertTrue(normal.length >= 2, "Separate replaceable base and transparent icon: " + action);
                assertTrue(hover.length >= 2);
                assertTrue(disabled.length >= 2);
                assertReplaceable(normal[0], "gui/widgets/vanilla_button_normal");
                assertReplaceable(hover[0], "gui/widgets/vanilla_button_hovered");
                assertReplaceable(disabled[0], "gui/widgets/vanilla_button_disabled");
                for (IDrawable[] layers : new IDrawable[][] { normal, hover, disabled }) {
                    assertTrue(Arrays.stream(layers).filter(UITexture.class::isInstance).map(UITexture.class::cast)
                        .anyMatch(texture -> texture.location.getResourceDomain().equals("wildcardpattern")),
                        "Preserve the approved action symbol above each common button base");
                }
            }
        }

        private static void assertRuleSlot(ModularWindow window, int y, boolean fluid) {
            Widget slot = window.getChildren().stream().filter(widget -> "composite:RULE_SLOT".equals(widget.getDebugLabel())
                && widget.getPos().y == y).findFirst().orElseThrow(AssertionError::new);
            assertReplaceable(((DrawableWidget) slot).getDrawable(), "gui/slot/" + (fluid ? "fluid" : "item"));
        }

        private static void assertFixedSlot(ModularWindow window, boolean fluid) throws Exception {
            Widget slot = labelled(window, "composite:FIXED_SLOT");
            assertReplaceable(backgrounds(slot)[0], "gui/slot/" + (fluid ? "fluid" : "item"));
        }

        private static void assertReplaceable(IDrawable drawable, String path) {
            assertTrue(drawable instanceof AdaptableUITexture, "Resizable skins must retain their corners");
            UITexture texture = (UITexture) drawable;
            assertEquals("modularui", texture.location.getResourceDomain(), "Use the namespace covered by existing packs");
            if (path != null) assertEquals("textures/" + path + ".png", texture.location.getResourcePath());
        }

        @SuppressWarnings("unchecked")
        private static IDrawable[] backgrounds(Widget widget) throws Exception {
            Field field = Widget.class.getDeclaredField("background");
            field.setAccessible(true);
            return ((Supplier<IDrawable[]>) field.get(widget)).get();
        }

        private static Widget labelled(ModularWindow window, String label) {
            return window.getChildren().stream().filter(widget -> label.equals(widget.getDebugLabel()))
                .findFirst().orElseThrow(AssertionError::new);
        }

        private static ModularWindow window(ItemStack held) throws Exception {
            Class<?> factoryType = Class.forName("sun.reflect.ReflectionFactory");
            Object factory = factoryType.getMethod("getReflectionFactory").invoke(null);
            Constructor<?> constructor = (Constructor<?>) factoryType.getMethod(
                "newConstructorForSerialization", Class.class, Constructor.class)
                .invoke(factory, EntityPlayerMP.class, Object.class.getDeclaredConstructor());
            constructor.setAccessible(true);
            EntityPlayerMP player = (EntityPlayerMP) constructor.newInstance();
            player.inventory = new InventoryPlayer(player);
            player.inventory.mainInventory[0] = held;
            return CompositeWildcardPatternWindow.createWindow(null, player, 0);
        }

        private static ItemStack pattern() throws Exception {
            Item item = new Item();
            Method register = Item.itemRegistry.getClass().getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
            register.setAccessible(true);
            register.invoke(Item.itemRegistry, 32050, "resource_theme_test:pattern", item);
            ItemStack pattern = new ItemStack(item);
            CompositeWildcardPatternState.resetConfiguration(pattern);
            return pattern;
        }

        private static Fluid water() throws Exception {
            Field field = CompositeFixedFluidTest.Probe.class.getDeclaredField("water");
            field.setAccessible(true);
            return (Fluid) field.get(null);
        }
    }
}
