package dev.attilatorok.radar.api.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads price, floor area and settlement out of scraper text fields.
 * Listings do not store a numeric area, property type or energy rating.
 */
public final class ListingFacts {

    private static final Pattern SQM = Pattern.compile(
            "(\\d+(?:[.,]\\d+)?)\\s*(m²|m2|négyzetméter)", Pattern.CASE_INSENSITIVE);

    private ListingFacts() {}

    public static BigDecimal parsePrice(String raw) {
        if (raw == null || raw.isBlank()) return null;
        Matcher millions = Pattern.compile("([\\d\\s\\u00a0]+[,.]?\\d*)\\s*M\\s*Ft", Pattern.CASE_INSENSITIVE)
                .matcher(raw);
        if (millions.find()) {
            String num = millions.group(1).replace(" ", "").replace("\u00a0", "").replace(',', '.');
            return new BigDecimal(num).multiply(new BigDecimal("1000000")).setScale(0, RoundingMode.HALF_UP);
        }
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return null;
        return new BigDecimal(digits);
    }

    public static Integer parseSqm(String size) {
        if (size == null || size.isBlank()) return null;
        Matcher matcher = SQM.matcher(size);
        if (!matcher.find()) return null;
        double value = Double.parseDouble(matcher.group(1).replace(',', '.'));
        int sqm = (int) Math.round(value);
        return sqm > 0 ? sqm : null;
    }

    public static String city(String location) {
        if (location == null || location.isBlank()) return null;
        int comma = location.indexOf(',');
        String city = (comma >= 0 ? location.substring(0, comma) : location).strip();
        return city.isEmpty() ? null : city;
    }
}
