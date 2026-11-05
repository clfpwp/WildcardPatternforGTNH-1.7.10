package com.clfpwp.wildcardpattern.gui;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

class CompositeToolbarTextureTest {

    @Test
    void allSixForegroundIconsLeaveTheResourcePackButtonVisible() throws Exception {
        List<int[]> previousActions = new ArrayList<>();
        for (String action : new String[] { "exclude", "dedupe", "validate", "clear", "preview", "save" }) {
            BufferedImage icon = readTexture(action, "icon");
            int transparent = 0;
            int visible = 0;
            for (int y = 0; y < icon.getHeight(); y++) {
                for (int x = 0; x < icon.getWidth(); x++) {
                    int alpha = icon.getRGB(x, y) >>> 24;
                    if (alpha == 0) transparent++;
                    if (alpha >= 128) visible++;
                    if (x == 0 || y == 0 || x == icon.getWidth() - 1 || y == icon.getHeight() - 1) {
                        assertEquals(0, alpha, action + " must not paint over the common button's outer frame");
                    }
                }
            }
            assertTrue(transparent > icon.getWidth() * icon.getHeight() / 3,
                action + " needs transparent padding and cutouts rather than a baked-in button background");
            assertTrue(visible > 50, action + " still needs a visible action symbol");
            int[] pixels = icon.getRGB(0, 0, icon.getWidth(), icon.getHeight(), null, 0, icon.getWidth());
            for (int[] previous : previousActions) {
                assertFalse(Arrays.equals(pixels, previous), action + " must retain its own action symbol");
            }
            previousActions.add(pixels);
        }
    }

    @Test
    void allSixActionsShipDistinctSeventyTwoPixelNormalAndHoverTextures() throws Exception {
        List<int[]> previousActions = new ArrayList<>();
        for (String action : new String[] { "exclude", "dedupe", "validate", "clear", "preview", "save" }) {
            BufferedImage normal = readTexture(action, "normal");
            BufferedImage hover = readTexture(action, "hover");
            int[] normalPixels = normal.getRGB(0, 0, normal.getWidth(), normal.getHeight(), null, 0, normal.getWidth());
            int[] hoverPixels = hover.getRGB(0, 0, hover.getWidth(), hover.getHeight(), null, 0, hover.getWidth());
            assertFalse(Arrays.equals(normalPixels, hoverPixels), action + " must visibly change on hover");
            for (int[] previous : previousActions) {
                assertFalse(Arrays.equals(normalPixels, previous), action + " must have its own icon");
            }
            previousActions.add(normalPixels);
        }
    }

    private static BufferedImage readTexture(String action, String state) throws Exception {
        String path = "/assets/wildcardpattern/textures/gui/buttons/" + action + "_" + state + ".png";
        try (InputStream input = CompositeToolbarTextureTest.class.getResourceAsStream(path)) {
            assertNotNull(input, "Missing packaged button texture: " + path);
            BufferedImage image = ImageIO.read(input);
            assertNotNull(image, "Unreadable button texture: " + path);
            assertEquals(72, image.getWidth(), path);
            assertEquals(72, image.getHeight(), path);
            return image;
        }
    }
}
