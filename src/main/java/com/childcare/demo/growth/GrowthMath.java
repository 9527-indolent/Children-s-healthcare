package com.childcare.demo.growth;

public final class GrowthMath {
    public static final double Z_P3 = -1.881;
    public static final double Z_P97 = 1.881;

    private GrowthMath() {
    }

    public static double zScore(double value, double l, double m, double s) {
        if (value <= 0 || m <= 0 || s == 0) {
            return 0;
        }
        if (Math.abs(l) < 1e-9) {
            return Math.log(value / m) / s;
        }
        return (Math.pow(value / m, l) - 1) / (l * s);
    }

    public static double percentileFromZ(double z) {
        if (z <= Z_P3) {
            return 3.0;
        }
        if (z >= Z_P97) {
            return 97.0;
        }
        if (z <= 0) {
            return 3.0 + (z - Z_P3) / (-Z_P3) * 47.0;
        }
        return 50.0 + z / Z_P97 * 47.0;
    }

    public static int band(double z) {
        if (z < Z_P3) {
            return 0;
        }
        if (z < 0) {
            return 1;
        }
        if (z <= Z_P97) {
            return 2;
        }
        return 3;
    }

    public static String level(double z) {
        if (z < Z_P3) {
            return "LOW";
        }
        if (z > Z_P97) {
            return "HIGH";
        }
        return "NORMAL";
    }

    public static String levelLabel(String level) {
        return switch (level) {
            case "LOW" -> "偏低";
            case "HIGH" -> "偏高";
            default -> "正常";
        };
    }
}
