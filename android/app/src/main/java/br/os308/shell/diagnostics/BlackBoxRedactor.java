package br.os308.shell.diagnostics;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Removes common personal and device identifiers before diagnostic export. */
public final class BlackBoxRedactor {
    private static final Pattern MAC_COLON = Pattern.compile("(?i)(?<![0-9a-f])(?:[0-9a-f]{2}:){4}([0-9a-f]{2}):([0-9a-f]{2})(?![0-9a-f])");
    private static final Pattern MAC_FLAT = Pattern.compile("(?i)(?<![0-9a-f])[0-9a-f]{12}(?![0-9a-f])");
    private static final Pattern EMAIL = Pattern.compile("(?i)[a-z0-9._%+\\-]+@[a-z0-9.\\-]+\\.[a-z]{2,}");
    private static final Pattern VIN = Pattern.compile("(?i)(?<![a-z0-9])[a-hj-npr-z0-9]{17}(?![a-z0-9])");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(?:\\+?\\d[\\d().\\-\\s]{6,}\\d)(?!\\d)");
    private static final Pattern NAME_VALUE = Pattern.compile("(?i)(\\b(?:name|nome)\\d*\\b\\s*(?:[:=]\\s*|\\s+value\\s*:\\s*|\\s+))([^,;\\r\\n&}\\]]+)");

    private BlackBoxRedactor() { }

    public static String redact(String value) {
        if (value == null || value.length() == 0) return "";
        String result = value;
        Matcher m = MAC_COLON.matcher(result);
        StringBuffer out = new StringBuffer();
        while (m.find()) m.appendReplacement(out, "**:**:**:**:" + m.group(1).toUpperCase() + ":" + m.group(2).toUpperCase());
        m.appendTail(out);
        result = out.toString();
        result = MAC_FLAT.matcher(result).replaceAll("[redacted]");
        result = EMAIL.matcher(result).replaceAll("[redacted]");
        result = VIN.matcher(result).replaceAll("[vin]");
        result = PHONE.matcher(result).replaceAll("[redacted]");
        m = NAME_VALUE.matcher(result);
        out = new StringBuffer();
        while (m.find()) m.appendReplacement(out, Matcher.quoteReplacement(m.group(1) + "[redacted]"));
        m.appendTail(out);
        return out.toString();
    }
}
