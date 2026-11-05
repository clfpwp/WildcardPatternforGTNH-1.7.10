package com.clfpwp.wildcardpattern.item;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import net.minecraft.nbt.NBTTagCompound;

class CompositeMoltenInputTest {

    @Test
    void matchesOnlyExplicitMoltenMaterialGlobsWithoutRegexExpansion() {
        assertTrue(CompositeMoltenInput.of("molten*", 144, "mB").matchesMaterial("Glass"));
        assertTrue(CompositeMoltenInput.of("MOLTEN*RUBBER", 144, "B").matchesMaterial("SiliconeRubber"));
        assertTrue(CompositeMoltenInput.of("molten?r?n", 144, "mB").matchesMaterial("Iron"));
        assertFalse(CompositeMoltenInput.of("molten?r?n", 144, "mB").matchesMaterial("Bronze"));
        assertFalse(CompositeMoltenInput.of("molten(Iron|Gold)", 144, "mB").matchesMaterial("Iron"));
        assertFalse(CompositeMoltenInput.of("molten.*", 144, "mB").matchesMaterial("Iron"));
        assertFalse(CompositeMoltenInput.of("Iron", 144, "mB").matchesMaterial("Iron"));
        for (String matcher : new String[] { "", " ", "*", "?*?", " * ? " }) {
            assertTrue(CompositeMoltenInput.of(matcher, 144, "mB").isValid());
            assertFalse(CompositeMoltenInput.of(matcher, 144, "mB").matchesMaterial("Iron"));
        }
    }

    @Test
    void canonicalMillibucketsRoundTripWithoutByteTruncationOrUnitConversion() {
        for (int amount : new int[] { 1, 127, 128, 144, 255, 256, 257, 1000, Integer.MAX_VALUE }) {
            for (String unit : new String[] { "mB", "B" }) {
                CompositeMoltenInput original = CompositeMoltenInput.of("moltenIron", amount, unit);
                CompositeMoltenInput restored = CompositeMoltenInput.fromNbt(original.toNbt());
                assertTrue(restored.isValid());
                assertEquals(amount, restored.getAmount());
                assertEquals(unit, restored.getUnit());
                assertEquals("moltenIron", restored.getMatcher());
                assertEquals(amount, original.withUnit("B").getAmount());
            }
        }
        CompositeMoltenInput empty = CompositeMoltenInput.empty();
        assertEquals(144, empty.getAmount());
        assertEquals("mB", empty.getUnit());
        assertTrue(empty.isValid());
        assertEquals("", empty.getMatcher());
        CompositeMoltenInput edited = empty.withMatcher("molten*").withAmount(288);
        assertEquals("molten*", edited.getMatcher());
        assertEquals(288, edited.getAmount());
        assertEquals("", empty.getMatcher());
        assertEquals(144, empty.getAmount());
    }

    @Test
    void malformedFutureAndOutOfRangeDataFailClosedAndNeverHealOnRoundTrip() {
        NBTTagCompound valid = CompositeMoltenInput.of("molten*", 144, "mB").toNbt();
        for (String missing : new String[] { "Version", "Matcher", "Amount", "Unit" }) {
            NBTTagCompound invalid = (NBTTagCompound) valid.copy();
            invalid.removeTag(missing);
            assertInvalid(invalid);
        }
        for (long amount : new long[] { 0, -1, Integer.MAX_VALUE + 1L, Long.MAX_VALUE }) {
            NBTTagCompound invalid = (NBTTagCompound) valid.copy();
            invalid.setLong("Amount", amount);
            assertInvalid(invalid);
        }
        NBTTagCompound invalid = (NBTTagCompound) valid.copy();
        invalid.setInteger("Amount", 144);
        assertInvalid(invalid);
        invalid = (NBTTagCompound) valid.copy();
        invalid.setString("Amount", "144");
        assertInvalid(invalid);
        invalid = (NBTTagCompound) valid.copy();
        invalid.setInteger("Version", 2);
        assertInvalid(invalid);
        invalid = (NBTTagCompound) valid.copy();
        invalid.setByte("Version", (byte) 1);
        assertInvalid(invalid);
        assertFalse(CompositeMoltenInput.of("molten*", 144, "bucket").isValid());
        assertFalse(CompositeMoltenInput.of("molten*", 0, "mB").isValid());
    }

    private static void assertInvalid(NBTTagCompound tag) {
        NBTTagCompound before = (NBTTagCompound) tag.copy();
        CompositeMoltenInput input = CompositeMoltenInput.fromNbt(tag);
        assertFalse(input.isValid());
        assertFalse(input.matchesMaterial("Iron"));
        assertFalse(CompositeMoltenInput.fromNbt(input.toNbt()).isValid());
        assertEquals(before, tag);
    }
}
