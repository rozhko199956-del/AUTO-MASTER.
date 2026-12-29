package ru.automaster.diagnostics;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure Java OBD-II response parser. Safe to unit-test without Android or a vehicle. */
public final class ObdParser {
    private static final Pattern BYTE = Pattern.compile("(?i)(?<![0-9A-F])[0-9A-F]{2}(?![0-9A-F])");
    private static final String[] DTC_FAMILY = {"P", "C", "B", "U"};

    private ObdParser() {}

    public static List<Integer> responseBytes(String response) {
        List<Integer> out = new ArrayList<>();
        if (response == null) return out;
        String cleaned = response.toUpperCase(Locale.ROOT)
                .replace("SEARCHING...", "")
                .replace("SEARCHING", "")
                .replace("NO DATA", "")
                .replace("UNABLE TO CONNECT", "")
                .replace("BUS INIT: ERROR", "")
                .replace("CAN ERROR", "")
                .replace("STOPPED", "")
                .replace("OK", "")
                .replace(">", "")
                .replaceAll("[^0-9A-F]", "");
        // ATS0 may remove all spaces, so decode the compact byte stream in pairs.
        for (int i = 0; i + 1 < cleaned.length(); i += 2) {
            out.add(Integer.parseInt(cleaned.substring(i, i + 2), 16));
        }
        return out;
    }

    public static int[] pidData(String response, int mode, int pid, int length) {
        List<Integer> bytes = responseBytes(response);
        int markerMode = mode + 0x40;
        for (int i = 0; i + 2 + length <= bytes.size(); i++) {
            if (bytes.get(i) == markerMode && bytes.get(i + 1) == pid) {
                int[] data = new int[length];
                for (int j = 0; j < length; j++) data[j] = bytes.get(i + 2 + j);
                return data;
            }
        }
        throw new IllegalArgumentException("Ответ не содержит PID " + String.format(Locale.ROOT, "%02X", pid));
    }

    public static List<String> dtcs(String response) {
        return dtcs(response, 0x03);
    }

    public static List<String> dtcs(String response, int mode) {
        List<Integer> bytes = responseBytes(response);
        Set<String> result = new LinkedHashSet<>();
        int start = -1;
        int marker = mode + 0x40;
        for (int i = 0; i < bytes.size(); i++) {
            if (bytes.get(i) == marker) { start = i + 1; break; }
        }
        if (start < 0) return new ArrayList<>();
        for (int i = start; i + 1 < bytes.size(); i += 2) {
            int a = bytes.get(i);
            int b = bytes.get(i + 1);
            if (a == 0 && b == 0) continue;
            char family = DTC_FAMILY[(a >> 6) & 3].charAt(0);
            int second = (a >> 4) & 3;
            result.add(String.format(Locale.ROOT, "%c%d%X%X%X",
                    family, second, a & 0x0F, (b >> 4) & 0x0F, b & 0x0F));
        }
        return new ArrayList<>(result);
    }

    public static String formatPid(int pid, int[] d) {
        switch (pid) {
            case 0x01:
                return String.format(Locale.ROOT, "MIL: %s · подтверждённых DTC: %d",
                        (d[0] & 0x80) != 0 ? "горит" : "не горит", d[0] & 0x7F);
            case 0x03:
                return String.format(Locale.ROOT, "Топливная система: %02X %02X", d[0], d[1]);
            case 0x04:
                return String.format(Locale.ROOT, "%.1f %%", d[0] * 100.0 / 255.0);
            case 0x05:
                return (d[0] - 40) + " °C";
            case 0x06:
                return String.format(Locale.ROOT, "%.1f %%", (d[0] - 128) * 100.0 / 128.0);
            case 0x07:
                return String.format(Locale.ROOT, "%.1f %%", (d[0] - 128) * 100.0 / 128.0);
            case 0x0B:
                return d[0] + " кПа";
            case 0x0C:
                return (((d[0] * 256) + d[1]) / 4) + " об/мин";
            case 0x0D:
                return d[0] + " км/ч";
            case 0x0F:
                return (d[0] - 40) + " °C";
            case 0x10:
                return String.format(Locale.ROOT, "%.2f г/с", ((d[0] * 256) + d[1]) / 100.0);
            case 0x11:
                return String.format(Locale.ROOT, "%.1f %%", d[0] * 100.0 / 255.0);
            case 0x1F:
                return ((d[0] * 256) + d[1]) + " с";
            case 0x2F:
                return String.format(Locale.ROOT, "%.1f %%", d[0] * 100.0 / 255.0);
            case 0x42:
                return String.format(Locale.ROOT, "%.2f В", ((d[0] * 256) + d[1]) / 1000.0);
            default:
                return "PID не поддержан в интерфейсе";
        }
    }

    public static boolean[] supportedPids(String response, int basePid) {
        int[] d = pidData(response, 1, basePid, 4);
        boolean[] supported = new boolean[32];
        for (int bit = 0; bit < 32; bit++) {
            supported[bit] = (d[bit / 8] & (1 << (7 - (bit % 8)))) != 0;
        }
        return supported;
    }
}
