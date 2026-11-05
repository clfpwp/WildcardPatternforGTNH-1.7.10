package com.clfpwp.wildcardpattern.item;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator;
import com.clfpwp.wildcardpattern.crafting.WildcardPatternEntry;

import cpw.mods.fml.common.network.ByteBufUtils;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraftforge.common.util.Constants.NBT;

class CompositeWildcardPatternStateTest {

    private static final String FIXED_INPUTS = "CompositeWildcardFixedInputs";
    private static final int[] AMOUNTS = { 1, 127, 128, 255, 256, 257, 2_100_000_000, Integer.MAX_VALUE };
    private static Item patternItem;
    private static Item ingredientItem;

    @BeforeAll
    static void registerItems() throws Exception {
        // Populate only the item registry; these tests do not start an FML game or load mod registries.
        Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        int id = 30_000;
        while (Item.itemRegistry.getObjectById(id) != null || Item.itemRegistry.getObjectById(id + 1) != null) {
            id += 2;
        }
        patternItem = new Item();
        ingredientItem = new Item();
        register.invoke(Item.itemRegistry, id, "wildcard_count_test:pattern", patternItem);
        register.invoke(Item.itemRegistry, id + 1, "wildcard_count_test:ingredient", ingredientItem);
    }

    @Test
    void fixedAmountsSurviveSaveAndReload() throws Exception {
        for (int amount : AMOUNTS) {
            ItemStack pattern = pattern();
            CompositeWildcardPatternState.setFixedInputs(pattern, Collections.singletonList(ingredient(amount)));
            ItemStack reloaded = ItemStack.loadItemStackFromNBT(roundTrip(pattern.writeToNBT(new NBTTagCompound())));
            assertIngredient(CompositeWildcardPatternState.getFixedInputs(reloaded).get(0), amount);
        }
    }

    @Test
    void storesTheFullCountAsALong() {
        for (int amount : AMOUNTS) {
            ItemStack pattern = pattern();
            CompositeWildcardPatternState.setFixedInputs(pattern, Collections.singletonList(ingredient(amount)));
            NBTTagCompound entry = fixedTags(pattern).getCompoundTagAt(0);
            assertTrue(entry.hasKey("Cnt", NBT.TAG_LONG));
            assertEquals((long) amount, entry.getLong("Cnt"));
        }
    }

    @Test
    void fullAmountsSurviveConfigNetworkEncoding() {
        for (int amount : AMOUNTS) {
            ItemStack source = pattern();
            CompositeWildcardPatternState.setFixedInputs(source, Collections.singletonList(ingredient(amount)));
            ByteBuf buffer = Unpooled.buffer();
            try {
                // The configuration messages use this exact codec for their NBT payload.
                ByteBufUtils.writeTag(buffer, CompositeWildcardPatternState.exportConfig(source));
                NBTTagCompound received = ByteBufUtils.readTag(buffer);
                ItemStack destination = pattern();
                CompositeWildcardPatternState.applyConfig(destination, received);
                assertIngredient(CompositeWildcardPatternState.getFixedInputs(destination).get(0), amount);
            } finally {
                buffer.release();
            }
        }
    }

    @Test
    void preservesFourSlotsAndCopiesItemDataAndRejectsExtras() {
        ItemStack source = ingredient(257);
        List<ItemStack> inputs = new ArrayList<>(Collections.nCopies(4, null));
        inputs.set(0, source);
        inputs.set(2, ingredient(128));
        inputs.set(3, ingredient(Integer.MAX_VALUE));
        ItemStack pattern = pattern();
        CompositeWildcardPatternState.setFixedInputs(pattern, inputs);
        assertIngredient(source, 257);
        assertEquals(4, inputs.size());
        source.stackSize = 1;
        source.getTagCompound().setString("marker", "changed");

        List<ItemStack> restored = CompositeWildcardPatternState.getFixedInputs(pattern);
        assertEquals(4, restored.size());
        assertEquals(4, fixedTags(pattern).tagCount());
        assertIngredient(restored.get(0), 257);
        assertIngredient(restored.get(2), 128);
        assertIngredient(restored.get(3), Integer.MAX_VALUE);
        assertNull(restored.get(1));
        restored.get(0).stackSize = 2;
        restored.get(0).getTagCompound().setString("marker", "changed again");
        assertIngredient(CompositeWildcardPatternState.getFixedInputs(pattern).get(0), 257);

        NBTTagCompound before = (NBTTagCompound) pattern.getTagCompound().copy();
        assertThrows(IllegalArgumentException.class,
            () -> CompositeWildcardPatternState.setFixedInputs(pattern, Collections.nCopies(5, null)));
        assertEquals(before, pattern.getTagCompound());

        CompositeWildcardPatternState.setFixedInputs(pattern, null);
        restored = CompositeWildcardPatternState.getFixedInputs(pattern);
        assertEquals(4, restored.size());
        for (ItemStack stack : restored) {
            assertNull(stack);
        }
    }

    @Test
    void legacyConfigurationCannotBeReadOrSilentlyUpgraded() {
        ItemStack pattern = pattern();
        NBTTagList tags = new NBTTagList();
        for (int amount : new int[] { 127, 128, 255, 256, 257 }) {
            tags.appendTag(ingredient(amount).writeToNBT(new NBTTagCompound()));
        }
        pattern.setTagCompound(new NBTTagCompound());
        pattern.getTagCompound().setTag(FIXED_INPUTS, tags);
        pattern.getTagCompound().setInteger("CompositeWildcardExpandedPatternCount", 19);
        pattern.getTagCompound().setTag("in", tags.copy());
        NBTTagCompound before = (NBTTagCompound) pattern.getTagCompound().copy();
        List<ItemStack> restored = CompositeWildcardPatternState.getFixedInputs(pattern);
        assertEquals(4, restored.size());
        assertTrue(restored.stream().allMatch(value -> value == null));
        CompositeWildcardPatternState.setFixedInputs(pattern, restored);
        CompositeWildcardPatternState.setMoltenInput(pattern, CompositeMoltenInput.of("moltenIron", 144, "mB"));
        CompositeWildcardPatternState.applyBitModification(pattern, 1);
        assertTrue(CompositeWildcardPatternState.getWildcardInput(pattern).isEmpty());
        assertTrue(CompositeWildcardPatternState.getWildcardOutput(pattern).isEmpty());
        assertEquals(0, CompositeWildcardPatternState.getExpandedPatternCount(pattern));
        assertFalse(CompositeWildcardPatternState.isCurrentConfiguration(pattern));
        assertEquals(before, pattern.getTagCompound());
    }

    @Test
    void invalidFullCountsDoNotFallBackToLegacyCount() {
        NBTTagList tags = new NBTTagList();
        for (long amount : new long[] { 0L, -1L, (long) Integer.MAX_VALUE + 1L, Long.MAX_VALUE }) {
            NBTTagCompound tag = ingredient(7).writeToNBT(new NBTTagCompound());
            tag.setLong("Cnt", amount);
            tags.appendTag(tag);
        }
        NBTTagCompound wrongType = ingredient(7).writeToNBT(new NBTTagCompound());
        wrongType.setInteger("Cnt", 128);
        tags.appendTag(wrongType);
        NBTTagCompound wrongString = ingredient(7).writeToNBT(new NBTTagCompound());
        wrongString.setString("Cnt", "128");
        tags.appendTag(wrongString);
        NBTTagCompound unknownItem = new NBTTagCompound();
        unknownItem.setShort("id", (short) -1);
        unknownItem.setLong("Cnt", 128L);
        tags.appendTag(unknownItem);
        tags.appendTag(new NBTTagCompound());
        for (int i = 0; i < tags.tagCount(); i++) {
            ItemStack pattern = pattern();
            CompositeWildcardPatternState.ensureInitialized(pattern);
            NBTTagList one = new NBTTagList();
            one.appendTag(tags.getCompoundTagAt(i).copy());
            pattern.getTagCompound().setTag(FIXED_INPUTS, one);
            assertEquals(tags.getCompoundTagAt(i).hasNoTags(), CompositeWildcardPatternState.isCurrentConfiguration(pattern));
            assertNull(CompositeWildcardPatternState.getFixedInputs(pattern).get(0));
        }
    }

    @Test
    void resetIsExplicitAndRetainsItemIdentityAndCustomName() {
        ItemStack old = pattern();
        old.setStackDisplayName("My pattern");
        old.setItemDamage(7);
        NBTTagCompound tag = old.getTagCompound();
        tag.setBoolean("CompositeWildcardPattern", true);
        tag.setBoolean("WildcardPattern", true);
        for (String key : Arrays.asList("in", "out", "WildcardGeneratedPatternId", "WildcardOreDictPreferences",
            "WildcardGlobalExcludeMaterials", "WildcardRuleIncludeMaterials", "WildcardRuleExcludeMaterials",
            "WildcardSelectedMaterial", "CompositeMoltenInput", "CompositeWildcardExpandedPatternCount")) {
            tag.setString(key, "old");
        }
        CompositeWildcardPatternState.resetConfiguration(old);
        assertSame(patternItem, old.getItem());
        assertEquals(7, old.getItemDamage());
        assertEquals("My pattern", old.getDisplayName());
        assertTrue(tag.getBoolean("CompositeWildcardPattern"));
        assertTrue(tag.getBoolean("WildcardPattern"));
        assertTrue(CompositeWildcardPatternState.isCurrentConfiguration(old));
        assertEquals(3, tag.getInteger("CompositeConfigVersion"));
        assertEquals(4, fixedTags(old).tagCount());
        assertFalse(tag.hasKey("in"));
        assertFalse(tag.hasKey("out"));
        assertFalse(tag.hasKey("WildcardGeneratedPatternId"));
        assertFalse(tag.hasKey("WildcardOreDictPreferences"));
        assertFalse(tag.hasKey("WildcardGlobalExcludeMaterials"));
        assertFalse(tag.hasKey("WildcardRuleIncludeMaterials"));
        assertFalse(tag.hasKey("WildcardRuleExcludeMaterials"));
        assertFalse(tag.hasKey("WildcardSelectedMaterial"));
        assertFalse(tag.hasKey("CompositeMoltenInput"));
        assertEquals(0, CompositeWildcardPatternState.getExpandedPatternCount(old));
    }

    @Test
    void schemaValidationIsReadOnlyAndRejectsUnknownVersionsAndMalformedOrExtraSlots() {
        ItemStack source = pattern();
        assertFalse(CompositeWildcardPatternState.isCurrentConfiguration(source));
        assertFalse(source.hasTagCompound());
        CompositeWildcardPatternState.setWildcardOutput(source, WildcardPatternEntry.fromStack(ingredient(1)));
        assertTrue(CompositeWildcardPatternState.isCurrentConfiguration(source));
        for (int version : new int[] { 0, 1, 4 }) {
            ItemStack invalid = source.copy();
            invalid.getTagCompound().setInteger("CompositeConfigVersion", version);
            assertInvalidAndUnchanged(invalid);
        }
        ItemStack wrongVersionType = source.copy();
        wrongVersionType.getTagCompound().setString("CompositeConfigVersion", "2");
        assertInvalidAndUnchanged(wrongVersionType);
        ItemStack extra = source.copy();
        NBTTagList five = new NBTTagList();
        for (int i = 0; i < 5; i++) five.appendTag(new NBTTagCompound());
        extra.getTagCompound().setTag(FIXED_INPUTS, five);
        assertInvalidAndUnchanged(extra);
        ItemStack wrongEntries = source.copy();
        NBTTagList strings = new NBTTagList();
        strings.appendTag(new NBTTagString("wrong"));
        wrongEntries.getTagCompound().setTag(FIXED_INPUTS, strings);
        assertInvalidAndUnchanged(wrongEntries);
        ItemStack wrongList = source.copy();
        wrongList.getTagCompound().setString(FIXED_INPUTS, "wrong");
        assertInvalidAndUnchanged(wrongList);
    }

    private static void assertInvalidAndUnchanged(ItemStack invalid) {
        NBTTagCompound before = (NBTTagCompound) invalid.getTagCompound().copy();
        assertFalse(CompositeWildcardPatternState.isCurrentConfiguration(invalid));
        CompositeWildcardPatternState.ensureInitialized(invalid);
        assertTrue(CompositeWildcardPatternState.getWildcardOutput(invalid).isEmpty());
        assertTrue(CompositeWildcardPatternState.getFixedInputs(invalid).stream().allMatch(value -> value == null));
        assertEquals(before, invalid.getTagCompound());
    }

    @Test
    void doublingAcrossByteBoundaryPreservesTheFixedIngredient() {
        ItemStack pattern = pattern();
        CompositeWildcardPatternState.setFixedInputs(pattern, Collections.singletonList(ingredient(64)));
        for (int expected : new int[] { 128, 256 }) {
            CompositeWildcardPatternState.applyBitModification(pattern, 1);
            assertIngredient(CompositeWildcardPatternState.getFixedInputs(pattern).get(0), expected);
            assertEquals((long) expected, fixedTags(pattern).getCompoundTagAt(0).getLong("Cnt"));
        }
        CompositeWildcardPatternState.applyBitModification(pattern, -1);
        assertIngredient(CompositeWildcardPatternState.getFixedInputs(pattern).get(0), 128);
    }

    @Test
    @SuppressWarnings("unchecked")
    void generatedInputNbtKeepsTheRestoredFixedAmount() throws Exception {
        // Exercise the real generator's filtering and encoding without bootstrapping GT's material registry.
        Method normalize = CompositeWildcardPatternGenerator.class.getDeclaredMethod("normalizeFixedInputs", List.class);
        Method generate = CompositeWildcardPatternGenerator.class.getDeclaredMethod(
            "createPatternStack",
            ItemStack.class,
            String.class,
            List.class,
            ItemStack.class);
        normalize.setAccessible(true);
        generate.setAccessible(true);
        for (int amount : AMOUNTS) {
            ItemStack pattern = pattern();
            CompositeWildcardPatternState.setFixedInputs(pattern, Arrays.asList(null, ingredient(amount)));
            List<ItemStack> fixed = (List<ItemStack>) normalize.invoke(
                null,
                CompositeWildcardPatternState.getFixedInputs(pattern));
            assertEquals(1, fixed.size());
            List<ItemStack> inputs = new ArrayList<>();
            inputs.add(new ItemStack(patternItem, 1, 0));
            inputs.addAll(fixed);
            ItemStack generated = (ItemStack) generate.invoke(
                null,
                pattern,
                "Iron",
                inputs,
                new ItemStack(patternItem, 1, 0));
            assertNotNull(generated);
            NBTTagList encoded = generated.getTagCompound().getTagList("in", NBT.TAG_COMPOUND);
            assertEquals(2, encoded.tagCount());
            NBTTagCompound encodedFixed = encoded.getCompoundTagAt(0);
            assertEquals(amount, encodedFixed.getInteger("Count"));
            assertTrue(encodedFixed.hasKey("Cnt", NBT.TAG_LONG));
            assertEquals((long) amount, encodedFixed.getLong("Cnt"));
            assertEquals("original", encodedFixed.getCompoundTag("tag").getString("marker"));
            assertSame(patternItem, ItemStack.loadItemStackFromNBT(encoded.getCompoundTagAt(1)).getItem());
        }
    }

    @Test
    void multipleFixedInputsAreEncodedFirstWithoutReorderingThePreview() throws Exception {
        ItemStack wildcard = new ItemStack(patternItem, 5, 2);
        ItemStack first = ingredient(257);
        ItemStack second = ingredient(128);
        second.setItemDamage(7);
        second.getTagCompound().setString("marker", "second");
        Constructor<CompositeWildcardPatternGenerator.GeneratedPattern> constructor =
            CompositeWildcardPatternGenerator.GeneratedPattern.class.getDeclaredConstructor(
                String.class, List.class, ItemStack.class);
        constructor.setAccessible(true);
        CompositeWildcardPatternGenerator.GeneratedPattern preview = constructor.newInstance(
            "Iron", Arrays.asList(wildcard, first, second), new ItemStack(patternItem));
        List<NBTTagCompound> before = new ArrayList<>();
        for (ItemStack input : preview.inputStacks) {
            before.add(input.writeToNBT(new NBTTagCompound()));
        }

        ItemStack generated = generatePattern(Collections.unmodifiableList(preview.inputStacks));
        NBTTagList encoded = generated.getTagCompound().getTagList("in", NBT.TAG_COMPOUND);
        assertEquals(3, encoded.tagCount());
        assertEquals(257, encoded.getCompoundTagAt(0).getInteger("Count"));
        assertEquals(257L, encoded.getCompoundTagAt(0).getLong("Cnt"));
        assertEquals("original", encoded.getCompoundTagAt(0).getCompoundTag("tag").getString("marker"));
        assertEquals(128, encoded.getCompoundTagAt(1).getInteger("Count"));
        assertEquals(128L, encoded.getCompoundTagAt(1).getLong("Cnt"));
        assertEquals(7, ItemStack.loadItemStackFromNBT(encoded.getCompoundTagAt(1)).getItemDamage());
        assertEquals("second", encoded.getCompoundTagAt(1).getCompoundTag("tag").getString("marker"));
        assertSame(patternItem, ItemStack.loadItemStackFromNBT(encoded.getCompoundTagAt(2)).getItem());
        assertEquals(5L, encoded.getCompoundTagAt(2).getLong("Cnt"));

        assertSame(patternItem, preview.inputStack.getItem());
        assertSame(patternItem, preview.inputStacks.get(0).getItem());
        for (int index = 0; index < preview.inputStacks.size(); index++) {
            assertEquals(before.get(index), preview.inputStacks.get(index).writeToNBT(new NBTTagCompound()));
        }
        assertEquals(257, preview.inputStacks.get(1).stackSize);
        assertEquals(128, preview.inputStacks.get(2).stackSize);
    }

    @Test
    void encodingWithoutFixedInputsKeepsTheOnlyInputAndStableIdentity() throws Exception {
        ItemStack wildcard = new ItemStack(patternItem, 257, 2);
        List<ItemStack> inputs = Collections.singletonList(wildcard);
        ItemStack generated = generatePattern(inputs);
        ItemStack repeated = generatePattern(inputs);
        NBTTagList encoded = generated.getTagCompound().getTagList("in", NBT.TAG_COMPOUND);
        assertEquals(1, encoded.tagCount());
        assertSame(patternItem, ItemStack.loadItemStackFromNBT(encoded.getCompoundTagAt(0)).getItem());
        assertEquals(2, ItemStack.loadItemStackFromNBT(encoded.getCompoundTagAt(0)).getItemDamage());
        assertEquals(257, encoded.getCompoundTagAt(0).getInteger("Count"));
        assertEquals(257L, encoded.getCompoundTagAt(0).getLong("Cnt"));
        assertEquals(257, wildcard.stackSize);
        assertEquals(generated.getTagCompound().getString("WildcardGeneratedPatternId"),
            repeated.getTagCompound().getString("WildcardGeneratedPatternId"));
        NBTTagList outputs = generated.getTagCompound().getTagList("out", NBT.TAG_COMPOUND);
        assertEquals(1, outputs.tagCount());
        assertEquals(1L, outputs.getCompoundTagAt(0).getLong("Cnt"));
    }

    private static ItemStack generatePattern(List<ItemStack> inputs) throws Exception {
        Method generate = CompositeWildcardPatternGenerator.class.getDeclaredMethod(
            "createPatternStack", ItemStack.class, String.class, List.class, ItemStack.class);
        generate.setAccessible(true);
        ItemStack template = pattern();
        CompositeWildcardPatternState.resetConfiguration(template);
        return (ItemStack) generate.invoke(null, template, "Iron", inputs, new ItemStack(patternItem));
    }

    @Test
    void moltenConfigSurvivesPersistenceAndNetworkAndLegacyReplacementClearsItsMode() throws Exception {
        ItemStack source = pattern();
        CompositeWildcardPatternState.setMoltenInput(source, CompositeMoltenInput.of("molten*", Integer.MAX_VALUE, "B"));
        CompositeWildcardPatternState.setFixedInputs(source, Collections.singletonList(ingredient(257)));
        ItemStack saved = ItemStack.loadItemStackFromNBT(roundTrip(source.writeToNBT(new NBTTagCompound())));
        ByteBuf buffer = Unpooled.buffer();
        ItemStack received = pattern();
        try {
            ByteBufUtils.writeTag(buffer, CompositeWildcardPatternState.exportConfig(saved));
            CompositeWildcardPatternState.applyConfig(received, ByteBufUtils.readTag(buffer));
        } finally {
            buffer.release();
        }
        assertTrue(CompositeWildcardPatternState.hasMoltenInput(received));
        assertEquals(Integer.MAX_VALUE, CompositeWildcardPatternState.getMoltenInput(received).getAmount());
        assertEquals("B", CompositeWildcardPatternState.getMoltenInput(received).getUnit());
        assertIngredient(CompositeWildcardPatternState.getFixedInputs(received).get(0), 257);
        NBTTagCompound sentinel = received.getTagCompound().getCompoundTag("CompositeWildcardInput");
        assertEquals("", sentinel.getString("Matcher"));
        assertFalse(sentinel.hasKey("Stack"));
        assertFalse(sentinel.hasKey("Display"));

        ItemStack legacy = pattern();
        CompositeWildcardPatternState.setWildcardInput(legacy, WildcardPatternEntry.fromStack(ingredient(3)));
        CompositeWildcardPatternState.applyConfig(received, CompositeWildcardPatternState.exportConfig(legacy));
        assertFalse(CompositeWildcardPatternState.hasMoltenInput(received));
        assertEquals(3, CompositeWildcardPatternState.getWildcardInput(received).getAmountLong());
        CompositeWildcardPatternState.setMoltenInput(received, CompositeMoltenInput.of("moltenIron", 144, "mB"));
        CompositeWildcardPatternState.setWildcardInput(received, WildcardPatternEntry.fromStack(ingredient(5)));
        assertFalse(CompositeWildcardPatternState.hasMoltenInput(received));
        assertEquals(5, CompositeWildcardPatternState.getWildcardInput(received).getAmountLong());
    }

    @Test
    void malformedMoltenModeCannotFallBackToAnItemOrReimportGeneratedInputs() {
        ItemStack source = pattern();
        CompositeWildcardPatternState.setWildcardInput(source, WildcardPatternEntry.fromStack(ingredient(3)));
        source.getTagCompound().setString("CompositeMoltenInput", "not a compound");
        NBTTagList encoded = new NBTTagList();
        encoded.appendTag(ingredient(3).writeToNBT(new NBTTagCompound()));
        source.getTagCompound().setTag("in", encoded);
        source.getTagCompound().setString("WildcardGeneratedPatternId", "preserve-generated");
        CompositeWildcardPatternState.ensureInitialized(source);
        assertTrue(CompositeWildcardPatternState.hasMoltenInput(source));
        assertFalse(CompositeWildcardPatternState.getMoltenInput(source).isValid());
        assertTrue(CompositeWildcardPatternState.getWildcardInput(source).isEmpty());
        assertEquals(1, source.getTagCompound().getTagList("in", NBT.TAG_COMPOUND).tagCount());
        ItemStack received = pattern();
        CompositeWildcardPatternState.applyConfig(received, CompositeWildcardPatternState.exportConfig(source));
        assertTrue(CompositeWildcardPatternState.hasMoltenInput(received));
        assertFalse(CompositeWildcardPatternState.getMoltenInput(received).isValid());
        assertTrue(CompositeWildcardPatternState.getWildcardInput(received).isEmpty());
    }

    @Test
    void moltenMultiplierKeepsTheRuleAndScalesAllAmountsOrRejectsTheEntireChange() {
        ItemStack source = pattern();
        CompositeWildcardPatternState.setMoltenInput(source, CompositeMoltenInput.of("molten*", 144, "B"));
        CompositeWildcardPatternState.setWildcardOutput(source, WildcardPatternEntry.fromStack(ingredient(1)));
        CompositeWildcardPatternState.setFixedInputs(source, Collections.singletonList(ingredient(1)));
        assertEquals(0, CompositeWildcardPatternState.getMaxBitDivider(source));
        CompositeWildcardPatternState.applyBitModification(source, 1);
        assertEquals(288, CompositeWildcardPatternState.getMoltenInput(source).getAmount());
        assertEquals("B", CompositeWildcardPatternState.getMoltenInput(source).getUnit());
        assertEquals(2, CompositeWildcardPatternState.getWildcardOutput(source).getAmountLong());
        assertIngredient(CompositeWildcardPatternState.getFixedInputs(source).get(0), 2);
        assertEquals(1, CompositeWildcardPatternState.getMaxBitDivider(source));
        CompositeWildcardPatternState.applyBitModification(source, -1);
        assertEquals(144, CompositeWildcardPatternState.getMoltenInput(source).getAmount());
        assertEquals(1, CompositeWildcardPatternState.getWildcardOutput(source).getAmountLong());
        assertIngredient(CompositeWildcardPatternState.getFixedInputs(source).get(0), 1);

        CompositeWildcardPatternState.setMoltenInput(source, CompositeMoltenInput.of("molten*", Integer.MAX_VALUE, "mB"));
        assertEquals(0, CompositeWildcardPatternState.getMaxBitMultiplier(source));
        NBTTagCompound before = (NBTTagCompound) source.getTagCompound().copy();
        CompositeWildcardPatternState.applyBitModification(source, 1);
        assertEquals(before, source.getTagCompound());
        CompositeWildcardPatternState.applyBitModification(source, -1);
        assertEquals(before, source.getTagCompound());
    }

    private static ItemStack pattern() {
        return new ItemStack(patternItem, 1, 0);
    }

    private static ItemStack ingredient(int amount) {
        ItemStack stack = new ItemStack(ingredientItem, amount, 3);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("marker", "original");
        stack.setTagCompound(tag);
        return stack;
    }

    private static NBTTagList fixedTags(ItemStack pattern) {
        return pattern.getTagCompound().getTagList(FIXED_INPUTS, NBT.TAG_COMPOUND);
    }

    private static NBTTagCompound roundTrip(NBTTagCompound tag) throws Exception {
        return CompressedStreamTools.func_152457_a(CompressedStreamTools.compress(tag), NBTSizeTracker.field_152451_a);
    }

    private static void assertIngredient(ItemStack stack, int amount) {
        assertNotNull(stack);
        assertSame(ingredientItem, stack.getItem());
        assertEquals(amount, stack.stackSize);
        assertEquals(3, stack.getItemDamage());
        assertEquals("original", stack.getTagCompound().getString("marker"));
    }
}
