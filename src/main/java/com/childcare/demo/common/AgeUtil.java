package com.childcare.demo.common;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

public final class AgeUtil {
    private AgeUtil() {
    }

    public static int monthsBetween(LocalDate birth, LocalDate on) {
        if (birth == null || on == null || on.isBefore(birth)) {
            return 0;
        }
        int months = (on.getYear() - birth.getYear()) * 12 + (on.getMonthValue() - birth.getMonthValue());
        if (on.getDayOfMonth() < birth.getDayOfMonth()) {
            months--;
        }
        return Math.max(0, months);
    }

    public static int effectiveAgeMonths(LocalDate birth, Integer birthWeek, LocalDate on) {
        int actual = monthsBetween(birth, on);
        if (birthWeek != null && birthWeek > 0 && birthWeek < 37 && actual < 24) {
            double corrected = actual - (40 - birthWeek) / 4.0;
            return Math.max(0, (int) Math.floor(corrected));
        }
        return actual;
    }

    public static long daysBetween(LocalDate earlier, LocalDate later) {
        return Math.abs(ChronoUnit.DAYS.between(earlier, later));
    }

    public static String ageText(LocalDate birth, LocalDate on) {
        int total = monthsBetween(birth, on);
        int years = total / 12;
        int months = total % 12;
        if (years > 0) {
            return years + "岁" + (months > 0 ? months + "个月" : "");
        }
        return total + "个月";
    }

    public static String sexLabel(String sex) {
        return "F".equalsIgnoreCase(sex) ? "女" : "男";
    }

    public static String statusLabel(int status) {
        return switch (status) {
            case 0 -> "待完善";
            case 1 -> "已建档";
            case 2 -> "已归档";
            default -> "未知";
        };
    }

    public static String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) {
            return phone == null || phone.isEmpty() ? "" : "****";
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }
}
