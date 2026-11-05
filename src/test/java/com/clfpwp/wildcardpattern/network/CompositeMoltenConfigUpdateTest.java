package com.clfpwp.wildcardpattern.network;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import com.clfpwp.wildcardpattern.item.CompositeMoltenInput;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

class CompositeMoltenConfigUpdateTest {

    @Test
    void invalidMoltenPayloadNeverMutatesTheHeldPattern() {
        ItemStack held = pattern();
        CompositeWildcardPatternState.setMoltenInput(held, CompositeMoltenInput.of("moltenIron", 144, "mB"));
        NBTTagCompound before = (NBTTagCompound) held.getTagCompound().copy();
        for (int version : new int[] { 0, 2 }) {
            NBTTagCompound config = CompositeWildcardPatternState.exportConfig(held);
            config.getCompoundTag("CompositeMoltenInput").setInteger("Version", version);
            assertNull(MessageUpdateCompositeWildcardConfig.prepareUpdate(held, config));
            assertEquals(before, held.getTagCompound());
        }
        NBTTagCompound config = CompositeWildcardPatternState.exportConfig(held);
        config.setString("CompositeMoltenInput", "not a compound");
        assertNull(MessageUpdateCompositeWildcardConfig.prepareUpdate(held, config));
        assertEquals(before, held.getTagCompound());
        config = CompositeWildcardPatternState.exportConfig(held);
        config.getCompoundTag("CompositeMoltenInput").setLong("Amount", Integer.MAX_VALUE + 1L);
        assertNull(MessageUpdateCompositeWildcardConfig.prepareUpdate(held, config));
        assertEquals(before, held.getTagCompound());
    }

    @Test
    void emptyAndPureWildcardRulesMayBeSavedButCannotTrustTheClientExpansionCount() {
        for (String matcher : new String[] { "", "*", "?*?", "moltenNonexistentTestMaterial" }) {
            ItemStack held = pattern();
            NBTTagCompound before = (NBTTagCompound) held.getTagCompound().copy();
            ItemStack draft = pattern();
            CompositeWildcardPatternState.setMoltenInput(draft, CompositeMoltenInput.of(matcher, 144, "mB"));
            CompositeWildcardPatternState.setExpandedPatternCount(draft, 123456);
            ItemStack accepted = MessageUpdateCompositeWildcardConfig.prepareUpdate(held,
                CompositeWildcardPatternState.exportConfig(draft));
            assertNotNull(accepted);
            assertTrue(CompositeWildcardPatternState.hasMoltenInput(accepted));
            assertEquals(matcher, CompositeWildcardPatternState.getMoltenInput(accepted).getMatcher());
            assertEquals(0, CompositeWildcardPatternState.getExpandedPatternCount(accepted));
            assertEquals(before, held.getTagCompound());
        }
    }

    @Test
    void currentItemPayloadRecalculatesItsCountAndClearsMoltenMode() {
        ItemStack held = pattern();
        CompositeWildcardPatternState.setMoltenInput(held, CompositeMoltenInput.of("moltenIron", 144, "mB"));
        ItemStack legacy = pattern();
        CompositeWildcardPatternState.setExpandedPatternCount(legacy, 7);
        ItemStack accepted = MessageUpdateCompositeWildcardConfig.prepareUpdate(held,
            CompositeWildcardPatternState.exportConfig(legacy));
        assertNotNull(accepted);
        assertFalse(CompositeWildcardPatternState.hasMoltenInput(accepted));
        assertEquals(0, CompositeWildcardPatternState.getExpandedPatternCount(accepted));
        assertTrue(CompositeWildcardPatternState.hasMoltenInput(held));
    }

    @Test
    void obsoleteAndOversizedPayloadsAreRejectedWithoutChangingHeldData() {
        ItemStack held = pattern();
        CompositeWildcardPatternState.setMoltenInput(held, CompositeMoltenInput.of("moltenIron", 144, "mB"));
        NBTTagCompound before = (NBTTagCompound) held.getTagCompound().copy();
        for (int version : new int[] { 0, 1, 4 }) {
            NBTTagCompound config = CompositeWildcardPatternState.exportConfig(held);
            config.setInteger("CompositeConfigVersion", version);
            assertNull(MessageUpdateCompositeWildcardConfig.prepareUpdate(held, config));
            assertEquals(before, held.getTagCompound());
        }
        NBTTagCompound legacy = CompositeWildcardPatternState.exportConfig(held);
        legacy.removeTag("CompositeConfigVersion");
        assertNull(MessageUpdateCompositeWildcardConfig.prepareUpdate(held, legacy));
        NBTTagCompound malformed = CompositeWildcardPatternState.exportConfig(held);
        malformed.setString("CompositeConfigVersion", "2");
        assertNull(MessageUpdateCompositeWildcardConfig.prepareUpdate(held, malformed));
        NBTTagList five = new NBTTagList();
        for (int i = 0; i < 5; i++) five.appendTag(new NBTTagCompound());
        NBTTagCompound tooMany = CompositeWildcardPatternState.exportConfig(held);
        tooMany.setTag("CompositeWildcardFixedInputs", five);
        assertNull(MessageUpdateCompositeWildcardConfig.prepareUpdate(held, tooMany));
        NBTTagList wrongType = new NBTTagList();
        wrongType.appendTag(new NBTTagString("wrong"));
        malformed = CompositeWildcardPatternState.exportConfig(held);
        malformed.setTag("CompositeWildcardFixedInputs", wrongType);
        assertNull(MessageUpdateCompositeWildcardConfig.prepareUpdate(held, malformed));
        assertEquals(before, held.getTagCompound());
    }

    @Test
    void explicitNewConfigurationReplacesLegacyHeldDataIncludingHiddenFilters() {
        ItemStack held = pattern();
        held.getTagCompound().removeTag("CompositeConfigVersion");
        held.setStackDisplayName("Keep my name");
        for (String key : new String[] { "in", "out", "WildcardGeneratedPatternId", "WildcardSelectedMaterial",
            "WildcardGlobalExcludeMaterials", "WildcardRuleIncludeMaterials", "WildcardRuleExcludeMaterials",
            "WildcardOreDictPreferences", "CompositeWildcardExpandedPatternCount" }) {
            held.getTagCompound().setString(key, "old");
        }
        NBTTagCompound before = (NBTTagCompound) held.getTagCompound().copy();
        ItemStack draft = pattern();
        ItemStack accepted = MessageUpdateCompositeWildcardConfig.prepareUpdate(held,
            CompositeWildcardPatternState.exportConfig(draft));
        assertNotNull(accepted);
        assertTrue(CompositeWildcardPatternState.isCurrentConfiguration(accepted));
        assertEquals("Keep my name", accepted.getDisplayName());
        for (String key : new String[] { "in", "out", "WildcardGeneratedPatternId", "WildcardSelectedMaterial",
            "WildcardGlobalExcludeMaterials", "WildcardRuleIncludeMaterials", "WildcardRuleExcludeMaterials",
            "WildcardOreDictPreferences" }) {
            assertFalse(accepted.getTagCompound().hasKey(key), key);
        }
        assertEquals(0, CompositeWildcardPatternState.getExpandedPatternCount(accepted));
        assertEquals(before, held.getTagCompound());
    }

    @Test
    void outputFluidPayloadAndMessageBudgetsAreCheckedBeforeApplying() {
        ItemStack held = pattern();
        NBTTagCompound before = (NBTTagCompound) held.getTagCompound().copy();
        ItemStack draft = pattern();
        CompositeWildcardPatternState.setMoltenOutput(draft, CompositeMoltenInput.of("moltenIron", 144, "mB"));
        ItemStack accepted = MessageUpdateCompositeWildcardConfig.prepareUpdate(held,
            CompositeWildcardPatternState.exportConfig(draft));
        assertNotNull(accepted);
        assertTrue(CompositeWildcardPatternState.hasMoltenOutput(accepted));
        assertEquals(0, CompositeWildcardPatternState.getExpandedPatternCount(accepted));
        NBTTagCompound invalid = CompositeWildcardPatternState.exportConfig(draft);
        invalid.getCompoundTag("CompositeMoltenOutput").setLong("Amount", 0);
        assertNull(MessageUpdateCompositeWildcardConfig.prepareUpdate(held, invalid));
        CompositeWildcardPatternState.setMoltenInput(draft, CompositeMoltenInput.of("moltenIron", 144, "mB"));
        assertNull(MessageUpdateCompositeWildcardConfig.prepareUpdate(held, CompositeWildcardPatternState.exportConfig(draft)));
        NBTTagCompound oversized = CompositeWildcardPatternState.exportConfig(held);
        byte[] random = new byte[40_000];
        new java.util.Random(7).nextBytes(random);
        oversized.setByteArray("extra", random);
        assertFalse(MessageUpdateCompositeWildcardConfig.fitsMessage(oversized));
        oversized.setByteArray("extra", new byte[2 * 1024 * 1024 + 1]);
        assertFalse(MessageUpdateCompositeWildcardConfig.fitsMessage(oversized), "a small GZIP must not hide an oversized NBT");
        assertNull(MessageUpdateCompositeWildcardConfig.prepareUpdate(held, oversized));
        assertEquals(before, held.getTagCompound());
    }

    private static ItemStack pattern() {
        ItemStack stack = new ItemStack(new Item());
        CompositeWildcardPatternState.ensureInitialized(stack);
        return stack;
    }
}
