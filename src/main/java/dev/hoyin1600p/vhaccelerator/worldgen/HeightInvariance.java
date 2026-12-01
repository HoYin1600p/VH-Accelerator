package dev.hoyin1600p.vhaccelerator.worldgen;

import java.lang.reflect.Field;
import java.util.IdentityHashMap;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

/**
 * Conservative structural analyzer that detects {@link DensityFunction} graphs
 * whose output is guaranteed independent of {@code blockY} (2D-only). Any
 * unrecognized or modded {@link DensityFunction} returns {@code false}.
 */
public final class HeightInvariance {
    public static final int BIT_TEMPERATURE = 1;
    public static final int BIT_HUMIDITY = 1 << 1;
    public static final int BIT_CONTINENTALNESS = 1 << 2;
    public static final int BIT_EROSION = 1 << 3;
    public static final int BIT_DEPTH = 1 << 4;
    public static final int BIT_WEIRDNESS = 1 << 5;

    private static final Class<?> CONSTANT_CLASS = DensityFunctions.zero().getClass();
    private static final String NOISE_CHUNK_FLAT_CACHE =
            "net.minecraft.world.level.levelgen.NoiseChunk$FlatCache";
    private static final String NOISE_CHUNK_BLEND_ALPHA =
            "net.minecraft.world.level.levelgen.NoiseChunk$BlendAlpha";
    private static final String NOISE_CHUNK_BLEND_OFFSET =
            "net.minecraft.world.level.levelgen.NoiseChunk$BlendOffset";
    private static final String DF_BLEND_ALPHA =
            "net.minecraft.world.level.levelgen.DensityFunctions$BlendAlpha";
    private static final String DF_BLEND_OFFSET =
            "net.minecraft.world.level.levelgen.DensityFunctions$BlendOffset";
    private static final String SHIFT_A =
            "net.minecraft.world.level.levelgen.DensityFunctions$ShiftA";
    private static final String SHIFT_B =
            "net.minecraft.world.level.levelgen.DensityFunctions$ShiftB";
    private static final String END_ISLAND =
            "net.minecraft.world.level.levelgen.DensityFunctions$EndIslandDensityFunction";
    private static final String NOISE =
            "net.minecraft.world.level.levelgen.DensityFunctions$Noise";
    private static final String SHIFTED_NOISE =
            "net.minecraft.world.level.levelgen.DensityFunctions$ShiftedNoise";
    private static final String MAPPED =
            "net.minecraft.world.level.levelgen.DensityFunctions$Mapped";
    private static final String CLAMP =
            "net.minecraft.world.level.levelgen.DensityFunctions$Clamp";
    private static final String AP2 =
            "net.minecraft.world.level.levelgen.DensityFunctions$Ap2";
    private static final String MUL_OR_ADD =
            "net.minecraft.world.level.levelgen.DensityFunctions$MulOrAdd";
    private static final String RANGE_CHOICE =
            "net.minecraft.world.level.levelgen.DensityFunctions$RangeChoice";

    private static volatile Field noiseYScaleField;
    private static volatile Field shiftedYScaleField;
    private static volatile Field shiftedXField;
    private static volatile Field shiftedYField;
    private static volatile Field shiftedZField;
    private static volatile Field mappedInputField;
    private static volatile Field clampInputField;
    private static volatile Field ap2Arg1Field;
    private static volatile Field ap2Arg2Field;
    private static volatile Field mulOrAddInputField;
    private static volatile Field rangeInputField;
    private static volatile Field rangeInField;
    private static volatile Field rangeOutField;

    private HeightInvariance() {
    }

    public static int computeMask(
            DensityFunction temperature,
            DensityFunction humidity,
            DensityFunction continentalness,
            DensityFunction erosion,
            DensityFunction depth,
            DensityFunction weirdness
    ) {
        IdentityHashMap<DensityFunction, Boolean> memo = new IdentityHashMap<>();
        int mask = 0;
        if (isHeightInvariant(temperature, memo)) mask |= BIT_TEMPERATURE;
        if (isHeightInvariant(humidity, memo)) mask |= BIT_HUMIDITY;
        if (isHeightInvariant(continentalness, memo)) mask |= BIT_CONTINENTALNESS;
        if (isHeightInvariant(erosion, memo)) mask |= BIT_EROSION;
        if (isHeightInvariant(depth, memo)) mask |= BIT_DEPTH;
        if (isHeightInvariant(weirdness, memo)) mask |= BIT_WEIRDNESS;
        return mask;
    }

    public static boolean isHeightInvariant(DensityFunction fn) {
        return isHeightInvariant(fn, new IdentityHashMap<>());
    }

    private static boolean isHeightInvariant(
            DensityFunction fn,
            IdentityHashMap<DensityFunction, Boolean> memo
    ) {
        if (fn == null) {
            return false;
        }
        Boolean cached = memo.get(fn);
        if (cached != null) {
            return cached;
        }
        memo.put(fn, Boolean.FALSE);
        boolean result = evaluate(fn, memo);
        memo.put(fn, result);
        return result;
    }

    private static boolean evaluate(
            DensityFunction fn,
            IdentityHashMap<DensityFunction, Boolean> memo
    ) {
        Class<?> cls = fn.getClass();
        if (cls == CONSTANT_CLASS) {
            return true;
        }
        String name = cls.getName();
        if (NOISE_CHUNK_FLAT_CACHE.equals(name)
                || NOISE_CHUNK_BLEND_ALPHA.equals(name)
                || NOISE_CHUNK_BLEND_OFFSET.equals(name)
                || DF_BLEND_ALPHA.equals(name)
                || DF_BLEND_OFFSET.equals(name)
                || SHIFT_A.equals(name)
                || SHIFT_B.equals(name)
                || END_ISLAND.equals(name)) {
            return true;
        }
        if (fn instanceof HolderHolderView holder) {
            return holder.vha$function() != null
                    && holder.vha$function().isBound()
                    && isHeightInvariant(holder.vha$function().value(), memo);
        }
        if (fn instanceof DensityFunctions.MarkerOrMarked marked) {
            return isHeightInvariant(marked.wrapped(), memo);
        }
        if (NOISE.equals(name)) {
            Field f = noiseYScaleField;
            if (f == null) {
                f = resolveField(cls, "f_208789_", "yScale");
                noiseYScaleField = f;
            }
            return readDouble(fn, f, 1.0) == 0.0;
        }
        if (SHIFTED_NOISE.equals(name)) {
            Field fy = shiftedYScaleField;
            if (fy == null) {
                fy = resolveField(cls, "f_208928_", "yScale");
                shiftedYScaleField = fy;
                shiftedXField = resolveField(cls, "f_208924_", "shiftX");
                shiftedYField = resolveField(cls, "f_208925_", "shiftY");
                shiftedZField = resolveField(cls, "f_208926_", "shiftZ");
            }
            return readDouble(fn, fy, 1.0) == 0.0
                    && isHeightInvariant(readDensity(fn, shiftedXField), memo)
                    && isHeightInvariant(readDensity(fn, shiftedYField), memo)
                    && isHeightInvariant(readDensity(fn, shiftedZField), memo);
        }
        if (MAPPED.equals(name)) {
            Field f = mappedInputField;
            if (f == null) {
                f = resolveField(cls, "f_208655_", "input");
                mappedInputField = f;
            }
            return isHeightInvariant(readDensity(fn, f), memo);
        }
        if (CLAMP.equals(name)) {
            Field f = clampInputField;
            if (f == null) {
                f = resolveField(cls, "f_208584_", "input");
                clampInputField = f;
            }
            return isHeightInvariant(readDensity(fn, f), memo);
        }
        if (AP2.equals(name)) {
            Field f1 = ap2Arg1Field;
            if (f1 == null) {
                f1 = resolveField(cls, "f_208398_", "argument1");
                ap2Arg1Field = f1;
                ap2Arg2Field = resolveField(cls, "f_208399_", "argument2");
            }
            return isHeightInvariant(readDensity(fn, f1), memo)
                    && isHeightInvariant(readDensity(fn, ap2Arg2Field), memo);
        }
        if (MUL_OR_ADD.equals(name)) {
            Field f = mulOrAddInputField;
            if (f == null) {
                f = resolveField(cls, "f_208747_", "input");
                mulOrAddInputField = f;
            }
            return isHeightInvariant(readDensity(fn, f), memo);
        }
        if (RANGE_CHOICE.equals(name)) {
            Field fi = rangeInputField;
            if (fi == null) {
                fi = resolveField(cls, "f_208823_", "input");
                rangeInputField = fi;
                rangeInField = resolveField(cls, "f_208826_", "whenInRange");
                rangeOutField = resolveField(cls, "f_208827_", "whenOutOfRange");
            }
            return isHeightInvariant(readDensity(fn, fi), memo)
                    && isHeightInvariant(readDensity(fn, rangeInField), memo)
                    && isHeightInvariant(readDensity(fn, rangeOutField), memo);
        }
        if (fn instanceof DensityFunctions.TerrainShaperSpline spline) {
            return isHeightInvariant(spline.continentalness(), memo)
                    && isHeightInvariant(spline.erosion(), memo)
                    && isHeightInvariant(spline.weirdness(), memo);
        }
        return false;
    }

    private static Field resolveField(Class<?> cls, String srgName, String devName) {
        for (String candidate : new String[] {srgName, devName}) {
            try {
                Field f = cls.getDeclaredField(candidate);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }

    private static double readDouble(Object target, Field field, double fallback) {
        if (field == null) {
            return fallback;
        }
        try {
            return field.getDouble(target);
        } catch (IllegalAccessException ignored) {
            return fallback;
        }
    }

    private static DensityFunction readDensity(Object target, Field field) {
        if (field == null) {
            return null;
        }
        try {
            Object val = field.get(target);
            return val instanceof DensityFunction df ? df : null;
        } catch (IllegalAccessException ignored) {
            return null;
        }
    }
}
