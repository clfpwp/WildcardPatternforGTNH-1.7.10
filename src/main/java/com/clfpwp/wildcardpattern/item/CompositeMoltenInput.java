package com.clfpwp.wildcardpattern.item;

import java.util.Locale;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.Constants.NBT;

/** A composite-only molten-material rule. Its canonical amount is always integer millibuckets. */
public final class CompositeMoltenInput {

    private static final int VERSION = 1;
    private static final int MAX_MATCHER_LENGTH = 80;

    private final String matcher;
    private final int amount;
    private final String unit;
    private final boolean validEncoding;
    private final ItemStack displayStack;

    private CompositeMoltenInput(String matcher, int amount, String unit, boolean validEncoding) {
        this(matcher, amount, unit, validEncoding, null);
    }

    private CompositeMoltenInput(String matcher, int amount, String unit, boolean validEncoding, ItemStack displayStack) {
        this.matcher = matcher == null ? "" : matcher.trim();
        this.amount = amount;
        this.unit = unit == null ? "" : unit;
        this.validEncoding = validEncoding;
        this.displayStack = copyDisplay(displayStack);
    }

    public static CompositeMoltenInput empty() {
        return of("", 144, "mB");
    }

    public static CompositeMoltenInput of(String matcher, int amount, String unit) {
        return new CompositeMoltenInput(matcher, amount, unit, true);
    }

    public static CompositeMoltenInput fromNbt(NBTTagCompound tag) {
        if (tag == null) return new CompositeMoltenInput("", 0, "", false);
        long amount = tag.getLong("Amount");
        boolean valid = tag.hasKey("Version", NBT.TAG_INT) && tag.getInteger("Version") == VERSION
            && tag.hasKey("Matcher", NBT.TAG_STRING)
            && tag.hasKey("Amount", NBT.TAG_LONG) && amount > 0 && amount <= Integer.MAX_VALUE
            && tag.hasKey("Unit", NBT.TAG_STRING);
        return new CompositeMoltenInput(tag.getString("Matcher"), valid ? (int) amount : 0,
            tag.getString("Unit"), valid, readDisplay(tag));
    }

    public NBTTagCompound toNbt() {
        NBTTagCompound tag = new NBTTagCompound();
        // Never turn malformed or future data into a valid version merely by round-tripping it.
        tag.setInteger("Version", this.validEncoding ? VERSION : 0);
        tag.setString("Matcher", this.matcher);
        tag.setLong("Amount", this.amount);
        tag.setString("Unit", this.unit);
        if (this.displayStack != null) tag.setTag("Display", this.displayStack.writeToNBT(new NBTTagCompound()));
        return tag;
    }

    public boolean isValid() {
        return this.validEncoding && this.amount > 0 && ("mB".equals(this.unit) || "B".equals(this.unit))
            && this.matcher.length() <= MAX_MATCHER_LENGTH;
    }

    private boolean hasConcreteMatcher() {
        for (int i = 0; i < this.matcher.length(); i++) {
            char value = this.matcher.charAt(i);
            if (value != '*' && value != '?' && !Character.isWhitespace(value)) return true;
        }
        return false;
    }

    public String getMatcher() { return this.matcher; }

    public int getAmount() { return this.amount; }

    public String getUnit() { return this.unit; }

    /** UI hint only: never used by matching, validity or recipe encoding. */
    public ItemStack getDisplayStack() { return copyDisplay(this.displayStack); }

    public CompositeMoltenInput withDisplayStack(ItemStack stack) {
        return new CompositeMoltenInput(this.matcher, this.amount, this.unit, this.validEncoding, stack);
    }

    public CompositeMoltenInput withMatcher(String matcher) {
        String normalized = matcher == null ? "" : matcher.trim();
        return new CompositeMoltenInput(normalized, this.amount, this.unit, true,
            this.matcher.equals(normalized) ? this.displayStack : null);
    }

    public CompositeMoltenInput withAmount(int amount) {
        return new CompositeMoltenInput(this.matcher, amount, this.unit, true, this.displayStack);
    }

    public CompositeMoltenInput withUnit(String unit) {
        return new CompositeMoltenInput(this.matcher, this.amount, unit, true, this.displayStack);
    }

    private static ItemStack readDisplay(NBTTagCompound tag) {
        if (!tag.hasKey("Display", NBT.TAG_COMPOUND)) return null;
        NBTTagCompound display = tag.getCompoundTag("Display");
        if (!(display.hasKey("id", NBT.TAG_SHORT) || display.hasKey("id", NBT.TAG_STRING))
            || !display.hasKey("Count", NBT.TAG_BYTE) || display.getByte("Count") <= 0
            || !display.hasKey("Damage", NBT.TAG_SHORT)
            || display.hasKey("tag") && !display.hasKey("tag", NBT.TAG_COMPOUND)) return null;
        return ItemStack.loadItemStackFromNBT(display);
    }

    private static ItemStack copyDisplay(ItemStack stack) {
        if (stack == null || stack.getItem() == null || stack.stackSize <= 0) return null;
        ItemStack copy = stack.copy();
        copy.stackSize = 1;
        return copy;
    }

    public boolean matchesMaterial(String materialName) {
        if (!isValid() || !hasConcreteMatcher() || materialName == null || materialName.trim().isEmpty()) return false;
        String pattern = this.matcher.toLowerCase(Locale.ROOT);
        String value = "molten" + materialName.trim().toLowerCase(Locale.ROOT);
        int patternIndex = 0;
        int valueIndex = 0;
        int starIndex = -1;
        int retryIndex = 0;
        while (valueIndex < value.length()) {
            if (patternIndex < pattern.length()
                && (pattern.charAt(patternIndex) == '?' || pattern.charAt(patternIndex) == value.charAt(valueIndex))) {
                patternIndex++;
                valueIndex++;
            } else if (patternIndex < pattern.length() && pattern.charAt(patternIndex) == '*') {
                starIndex = patternIndex++;
                retryIndex = valueIndex;
            } else if (starIndex >= 0) {
                patternIndex = starIndex + 1;
                valueIndex = ++retryIndex;
            } else {
                return false;
            }
        }
        while (patternIndex < pattern.length() && pattern.charAt(patternIndex) == '*') patternIndex++;
        return patternIndex == pattern.length();
    }
}
