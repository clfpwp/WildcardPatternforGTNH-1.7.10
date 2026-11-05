package com.clfpwp.wildcardpattern.crafting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;
import com.clfpwp.wildcardpattern.compat.GTCompat;
import com.clfpwp.wildcardpattern.compat.MoltenMaterialSupport;
import com.clfpwp.wildcardpattern.compat.MoltenMaterialSupport.MaterialFluid;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator.GeneratedPattern;
import com.clfpwp.wildcardpattern.item.CompositeMoltenInput;
import com.clfpwp.wildcardpattern.item.WildcardPatternConfig;

import gregtech.api.enums.OrePrefixes;
import gregtech.api.objects.ItemData;
import gregtech.api.util.GTOreDictUnificator;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

/** Material-based expansion. Machine recipes are read only by the separate, explicitly requested validator. */
public final class CompositeMoltenRecipeExpander {

    private static final String REASON = "gui.composite_wildcardpattern.molten_reason.";

    private CompositeMoltenRecipeExpander() {}

    public static MoltenMaterialSupport.Snapshot capture() {
        return MoltenMaterialSupport.capture();
    }

    public static Result expand(ItemStack template, CompositeMoltenInput input, WildcardPatternEntry output,
        List<ItemStack> fixedInputs, MoltenMaterialSupport.Snapshot snapshot) {
        if (input == null || !input.isValid() || !hasConcreteText(input.getMatcher())) return Result.invalid("invalid_input");
        if (output == null || output.isEmpty() || !hasConcreteText(output.getMatcher())
            || output.getAmountLong() <= 0 || output.getAmountLong() > Integer.MAX_VALUE) return Result.invalid("invalid_output");
        if (!FixedFluidSupport.areValidInputs(fixedInputs)) return Result.invalid("invalid_fixed");
        List<GeneratedPattern> patterns = new ArrayList<>();
        List<String> diagnostics = new ArrayList<>(snapshot.diagnostics);
        Map<String, List<ItemStack>> outputOptions = new LinkedHashMap<>();
        for (MaterialFluid candidate : snapshot.candidates) {
            String material = candidate.materialName;
            if (!input.matchesMaterial(material)) continue;
            // Keep exactly the ordinary rule's prefix, name matcher, quantity and preference semantics.
            ItemStack selected = output.createStackReadOnly(material, template);
            if (selected == null || selected.getItem() == null || selected.stackSize <= 0) continue;
            ItemStack wildcard = FixedFluidSupport.newDrop(new FluidStack(candidate.fluid, input.getAmount()));
            if (!WildcardPatternConfig.acceptsCandidate(template, 0, material, wildcard, selected)) continue;
            List<ItemStack> allInputs = new ArrayList<>();
            allInputs.add(wildcard);
            for (ItemStack fixed : fixedInputs) allInputs.add(fixed.copy());
            if (!FixedFluidSupport.areValidInputs(allInputs)) {
                diagnostics.add(REASON + "invalid_fixed");
                continue;
            }
            GeneratedPattern generated = new GeneratedPattern(material, allInputs, selected);
            if (!containsPattern(patterns, generated)) patterns.add(generated);

            List<ItemStack> options = outputOptions.computeIfAbsent(material, ignored -> new ArrayList<>());
            String oreName = getOutputOreName(selected, material, output);
            if (!oreName.isEmpty()) {
                for (ItemStack option : OreDictionary.getOres(oreName, false)) {
                    if (option == null || option.getItem() == null) continue;
                    if (!output.isOreDict() && !getOutputOreName(option, material, output).equals(oreName)) continue;
                    ItemStack copy = option.copy();
                    copy.stackSize = selected.stackSize;
                    if (!containsExactItem(options, copy)) options.add(copy);
                }
            }
            if (!containsExactItem(options, selected)) options.add(selected.copy());
        }
        if (patterns.isEmpty() && diagnostics.isEmpty()) diagnostics.add(REASON + "no_candidates");
        return new Result(patterns, diagnostics, outputOptions);
    }

    /** Reverse material binding: an ordinary item form is melted into its registered molten fluid. */
    public static Result expandOutput(ItemStack template, WildcardPatternEntry input, CompositeMoltenInput output,
        List<ItemStack> fixedInputs, MoltenMaterialSupport.Snapshot snapshot) {
        if (input == null || input.isEmpty() || !hasConcreteText(input.getMatcher())
            || input.getAmountLong() <= 0 || input.getAmountLong() > Integer.MAX_VALUE) return Result.invalid("invalid_input");
        if (output == null || !output.isValid() || !hasConcreteText(output.getMatcher())) return Result.invalid("invalid_output");
        if (!FixedFluidSupport.areValidInputs(fixedInputs)) return Result.invalid("invalid_fixed");
        List<GeneratedPattern> patterns = new ArrayList<>();
        List<String> diagnostics = new ArrayList<>(snapshot.diagnostics);
        for (MaterialFluid candidate : snapshot.candidates) {
            String material = candidate.materialName;
            if (!output.matchesMaterial(material)) continue;
            ItemStack wildcard = input.createStackReadOnly(material, template);
            if (wildcard == null || wildcard.getItem() == null || wildcard.stackSize <= 0) continue;
            ItemStack selected = FixedFluidSupport.newDrop(new FluidStack(candidate.fluid, output.getAmount()));
            if (!FixedFluidSupport.areValidInputs(Collections.singletonList(selected))) {
                diagnostics.add(REASON + "invalid_output");
                continue;
            }
            if (!WildcardPatternConfig.acceptsCandidate(template, 0, material, wildcard, selected)) continue;
            List<ItemStack> allInputs = new ArrayList<>();
            allInputs.add(wildcard);
            for (ItemStack fixed : fixedInputs) allInputs.add(fixed.copy());
            if (!FixedFluidSupport.areValidInputs(allInputs)) {
                diagnostics.add(REASON + "invalid_fixed");
                continue;
            }
            GeneratedPattern generated = new GeneratedPattern(material, allInputs, selected);
            if (!containsPattern(patterns, generated)) patterns.add(generated);
        }
        if (patterns.isEmpty() && diagnostics.isEmpty()) diagnostics.add(REASON + "no_candidates");
        // Molten outputs have material identities, not interchangeable ore-dictionary item variants.
        return new Result(patterns, diagnostics);
    }

    /** Returns a real output ore name suitable for storing a variant preference, without registering names. */
    public static String getOutputOreName(ItemStack actualOutput, String material, WildcardPatternEntry rule) {
        if (rule == null || actualOutput == null) return "";
        if (!rule.isOreDict()) {
            try {
                if (!matchesName(actualOutput.getDisplayName(), rule.getMatcher())) return "";
            } catch (RuntimeException e) {
                return "";
            }
        }
        for (String oreName : materialOreNames(actualOutput, material)) {
            if (!rule.isOreDict() || matchesOre(oreName, material, rule.getMatcher())) return oreName;
        }
        return "";
    }

    private static List<String> materialOreNames(ItemStack output, String material) {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        List<String> registered = new ArrayList<>();
        for (int oreId : OreDictionary.getOreIDs(output)) {
            String name = OreDictionary.getOreName(oreId);
            int prefixLength = name.length() - material.length();
            if (prefixLength > 0 && name.regionMatches(true, prefixLength, material, 0, material.length())
                && findPrefix(name.substring(0, prefixLength)) != null) registered.add(name);
        }
        Collections.sort(registered);
        ItemData association = GTOreDictUnificator.getAssociation(output);
        if (association != null && association.hasValidPrefixMaterialData()
            && material.equalsIgnoreCase(association.mMaterial.mMaterial.mName)) {
            // Preserve the real material spelling. A lowercase fluid alias must not create a
            // nonexistent preference key and bypass the user's preference for ingotCopper.
            String canonical = association.mPrefix.get(association.mMaterial.mMaterial.mName).toString();
            if (registered.isEmpty() || registered.contains(canonical)) names.add(canonical);
        }
        names.addAll(registered);
        return new ArrayList<>(names);
    }

    private static OrePrefixes findPrefix(String token) {
        OrePrefixes exact = OrePrefixes.getPrefix(token);
        if (exact != null) return exact;
        for (OrePrefixes prefix : GTCompat.orePrefixes()) {
            if (prefix.get("").toString().equalsIgnoreCase(token)) return prefix;
        }
        return null;
    }

    private static boolean matchesOre(String oreName, String material, String matcher) {
        String pattern = matcher == null ? "" : matcher.trim();
        if (!hasConcreteText(pattern)) return false;
        // Match WildcardPatternEntry's normalizeOreToken/findPrefix fast path: plate* is
        // the plate form, not plateDouble/plateDense; gearGt* must not include gearGtSmall.
        String token = pattern.endsWith("*") ? pattern.substring(0, pattern.length() - 1).trim() : pattern;
        OrePrefixes exactPrefix = findPrefix(token);
        if (exactPrefix != null) return oreName.equalsIgnoreCase(exactPrefix.get(material).toString());
        return wildcardPattern(pattern).matcher(oreName).matches();
    }

    private static boolean matchesName(String name, String matcher) {
        String pattern = matcher == null ? "" : matcher.trim();
        if (name == null || !hasConcreteText(pattern)) return false;
        if (pattern.indexOf('*') >= 0 || pattern.indexOf('?') >= 0) return wildcardPattern(pattern).matcher(name).find();
        boolean regex = false;
        for (int i = 0; i < pattern.length(); i++) if ("\\.^$|()[]{}+".indexOf(pattern.charAt(i)) >= 0) regex = true;
        if (!regex) return name.equalsIgnoreCase(pattern);
        try {
            return Pattern.compile(pattern, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(name).find();
        } catch (PatternSyntaxException e) {
            return wildcardPattern(pattern).matcher(name).find();
        }
    }

    private static boolean hasConcreteText(String pattern) {
        for (int i = 0; i < pattern.length(); i++) {
            char value = pattern.charAt(i);
            if (value != '*' && value != '?' && !Character.isWhitespace(value)) return true;
        }
        return false;
    }

    private static Pattern wildcardPattern(String pattern) {
        StringBuilder regex = new StringBuilder("^");
        for (int i = 0; i < pattern.length(); i++) {
            char value = pattern.charAt(i);
            regex.append(value == '*' ? ".*" : value == '?' ? "." : Pattern.quote(String.valueOf(value)));
        }
        return Pattern.compile(regex.append('$').toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    private static boolean containsExactItem(List<ItemStack> items, ItemStack actual) {
        for (ItemStack item : items) if (sameItem(item, actual)) return true;
        return false;
    }

    private static boolean sameItem(ItemStack left, ItemStack right) {
        return left != null && right != null && left.getItem() == right.getItem()
            && left.getItemDamage() == right.getItemDamage() && ItemStack.areItemStackTagsEqual(left, right);
    }

    private static boolean containsPattern(List<GeneratedPattern> patterns, GeneratedPattern candidate) {
        for (GeneratedPattern old : patterns) {
            if (!sameItem(old.outputStack, candidate.outputStack)
                || old.outputStack.stackSize != candidate.outputStack.stackSize
                || old.inputStacks.size() != candidate.inputStacks.size()) continue;
            boolean same = true;
            for (int i = 0; i < old.inputStacks.size(); i++) {
                ItemStack left = old.inputStacks.get(i);
                ItemStack right = candidate.inputStacks.get(i);
                if (!sameItem(left, right) || left.stackSize != right.stackSize) { same = false; break; }
            }
            if (same) return true;
        }
        return false;
    }

    private static List<ItemStack> copyItems(List<ItemStack> items) {
        List<ItemStack> copy = new ArrayList<>();
        for (ItemStack item : items) if (item != null) copy.add(item.copy());
        return Collections.unmodifiableList(copy);
    }

    public static final class Result {
        public final List<GeneratedPattern> patterns;
        public final List<String> diagnostics;
        public final Map<String, List<ItemStack>> outputOptions;

        public Result(List<GeneratedPattern> patterns, List<String> diagnostics) {
            this(patterns, diagnostics, Collections.emptyMap());
        }

        public Result(List<GeneratedPattern> patterns, List<String> diagnostics, Map<String, List<ItemStack>> outputOptions) {
            this.patterns = Collections.unmodifiableList(new ArrayList<>(patterns));
            this.diagnostics = Collections.unmodifiableList(new ArrayList<>(new LinkedHashSet<>(diagnostics)));
            Map<String, List<ItemStack>> copied = new LinkedHashMap<>();
            for (Map.Entry<String, List<ItemStack>> entry : outputOptions.entrySet()) {
                copied.put(entry.getKey(), copyItems(entry.getValue()));
            }
            this.outputOptions = Collections.unmodifiableMap(copied);
        }

        public static Result invalid(String reason) {
            return new Result(Collections.emptyList(), Collections.singletonList(REASON + reason));
        }
    }

}
