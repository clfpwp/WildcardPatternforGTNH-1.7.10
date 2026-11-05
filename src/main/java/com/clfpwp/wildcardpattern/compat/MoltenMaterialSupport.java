package com.clfpwp.wildcardpattern.compat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import bartworks.system.material.Werkstoff;
import bartworks.system.material.WerkstoffLoader;
import gregtech.api.enums.Materials;
import gtPlusPlus.core.material.Material;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

/** Read-only identities supplied by the material registries, never inferred from fluid-name suffixes. */
public final class MoltenMaterialSupport {

    private MoltenMaterialSupport() {}

    public static boolean isMolten(FluidStack fluid) {
        return fluid != null && fluid.getFluid() != null && capture().contains(fluid.getFluid());
    }

    /** A new snapshot is intentional: material and recipe registration can finish late or be reloaded. */
    public static Snapshot capture() {
        List<MaterialFluid> materials = new ArrayList<>();
        List<String> diagnostics = new ArrayList<>();
        try {
            for (Materials material : new ArrayList<>(Materials.getAll())) {
                if (material != null && material != Materials._NULL && material != Materials.Empty) {
                    add(materials, material.mName, material.mStandardMoltenFluid, 0);
                }
            }
        } catch (LinkageError | RuntimeException e) {
            diagnostics.add("gui.composite_wildcardpattern.molten_reason.registry_gt");
        }
        try {
            if (WerkstoffLoader.molten != null) {
                for (Map.Entry<Werkstoff, Fluid> entry : new ArrayList<>(WerkstoffLoader.molten.entrySet())) {
                    add(materials, entry.getKey().getVarName(), entry.getValue(), 1);
                }
            }
        } catch (LinkageError | RuntimeException e) {
            diagnostics.add("gui.composite_wildcardpattern.molten_reason.registry_bw");
        }
        try {
            for (Material material : new ArrayList<>(Material.mMaterialMap)) {
                Fluid fluid = material.getFluid();
                // GT++ stores ordinary fluids and melts in the same field. Its registered molten
                // name is a type check only; the material name always comes from the material object.
                if (fluid != null && (fluid.getName().startsWith("molten.") || hasFluid(materials, fluid))) {
                    add(materials, material.getUnlocalizedName(), fluid, 2);
                }
            }
        } catch (LinkageError | RuntimeException e) {
            diagnostics.add("gui.composite_wildcardpattern.molten_reason.registry_gtpp");
        }
        return new Snapshot(materials, diagnostics);
    }

    private static void add(List<MaterialFluid> result, String name, Fluid fluid, int sourcePriority) {
        if (name == null || name.isEmpty() || fluid == null || fluid.isGaseous()
            || FluidRegistry.getFluid(fluid.getName()) != fluid) return;
        for (MaterialFluid existing : result) {
            if (existing.fluid == fluid && existing.materialName.equals(name)) return;
        }
        result.add(new MaterialFluid(name, fluid, sourcePriority));
    }

    private static boolean hasFluid(List<MaterialFluid> materials, Fluid fluid) {
        for (MaterialFluid candidate : materials) if (candidate.fluid == fluid) return true;
        return false;
    }

    public static final class MaterialFluid {
        public final String materialName;
        public final Fluid fluid;
        private final int sourcePriority;

        public MaterialFluid(String materialName, Fluid fluid) {
            this(materialName, fluid, 3);
        }

        private MaterialFluid(String materialName, Fluid fluid, int sourcePriority) {
            this.materialName = materialName;
            this.fluid = fluid;
            this.sourcePriority = sourcePriority;
        }
    }

    public static final class Snapshot {
        private final Map<Fluid, Set<String>> names = new IdentityHashMap<>();
        public final List<MaterialFluid> candidates;
        public final List<String> diagnostics;

        /** Also accepts fixture registry identities without booting an FML game. */
        public Snapshot(List<MaterialFluid> materials, List<String> diagnostics) {
            Map<Fluid, Map<String, MaterialFluid>> byFluid = new IdentityHashMap<>();
            Map<String, MaterialFluid> canonicalNames = new LinkedHashMap<>();
            Comparator<MaterialFluid> canonicalOrder = Comparator.comparingInt((MaterialFluid value) -> value.sourcePriority)
                .thenComparing(value -> value.materialName);
            for (MaterialFluid material : materials) {
                if (material != null && material.fluid != null && material.materialName != null
                    && !material.materialName.isEmpty()) {
                    Map<String, MaterialFluid> aliases = byFluid.computeIfAbsent(material.fluid, ignored -> new LinkedHashMap<>());
                    String key = material.materialName.toLowerCase(Locale.ROOT);
                    MaterialFluid current = aliases.get(key);
                    if (current == null || canonicalOrder.compare(material, current) < 0) aliases.put(key, material);
                    MaterialFluid canonical = canonicalNames.get(key);
                    if (canonical == null || canonicalOrder.compare(material, canonical) < 0) canonicalNames.put(key, material);
                }
            }
            List<MaterialFluid> ordered = new ArrayList<>();
            for (Map<String, MaterialFluid> aliases : byFluid.values()) {
                for (Map.Entry<String, MaterialFluid> alias : aliases.entrySet()) {
                    MaterialFluid binding = alias.getValue();
                    // Ore preferences are keyed by material spelling, independently of the fluid.
                    // Keep every distinct fluid binding while sharing its canonical material name.
                    String name = canonicalNames.get(alias.getKey()).materialName;
                    ordered.add(new MaterialFluid(name, binding.fluid, binding.sourcePriority));
                }
            }
            ordered.sort(Comparator.comparing((MaterialFluid value) -> value.materialName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(value -> value.materialName).thenComparing(value -> value.fluid.getName()));
            for (MaterialFluid material : ordered) {
                names.computeIfAbsent(material.fluid, ignored -> new LinkedHashSet<>()).add(material.materialName);
            }
            this.candidates = Collections.unmodifiableList(ordered);
            this.diagnostics = Collections.unmodifiableList(new ArrayList<>(diagnostics));
        }

        public boolean contains(Fluid fluid) {
            return names.containsKey(fluid);
        }

        public Set<String> getMaterialNames(Fluid fluid) {
            Set<String> found = names.get(fluid);
            return found == null ? Collections.emptySet() : Collections.unmodifiableSet(found);
        }
    }
}
