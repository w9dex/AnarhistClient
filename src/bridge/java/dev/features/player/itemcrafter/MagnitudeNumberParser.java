package dev.features.player.itemcrafter;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MagnitudeNumberParser {
   private static final Pattern NUMBER_PATTERN = Pattern.compile("(\\d[\\d\\s\\u00A0\\u202F\\u2009\\u2007\\u200A'.,]*)\\s*(кк|kk|млрд|млн|к|k|m|м|b|б)?(?!\\p{L})", 66);
   private static final Pattern GROUPED_INTEGER_PATTERN = Pattern.compile("\\d{1,3}([.,]\\d{3})+");
   private static final long INVALID_RESULT = Long.MIN_VALUE;
   private static final long MISSING_NUMBER = Long.MIN_VALUE;
   private static final long EMPTY_NUMBER = Long.MIN_VALUE;
   private static final long EMPTY_DECIMAL = Long.MIN_VALUE;
   private static final double MAX_DECIMAL_RESULT = 9.223372E18F;
   private static final long DECIMAL_OVERFLOW_RESULT = Long.MAX_VALUE;
   private static final long INVALID_DECIMAL = Long.MIN_VALUE;
   private static final long MILLION_MULTIPLIER = 1000000L;
   private static final long THOUSAND_MULTIPLIER = 1000L;
   private static final long BILLION_MULTIPLIER = 1000000000L;
   private static final long EMPTY_INTEGER = Long.MIN_VALUE;
   private static final long LONG_INTEGER_SATURATION = Long.MAX_VALUE;
   private static final long INVALID_INTEGER = Long.MIN_VALUE;
   private static final long INVALID_MULTIPLICAND = Long.MIN_VALUE;
   private static final long INVALID_PRODUCT = Long.MIN_VALUE;
   private static final long SATURATED_MULTIPLICAND = Long.MAX_VALUE;
   private static final long PRODUCT_OVERFLOW_RESULT = Long.MAX_VALUE;

   private static long parseMatch(Matcher match) {
      String numberPart = match.group(1);
      String suffix = match.group(2);
      if (numberPart == null) {
         return MISSING_NUMBER;
      }

      long multiplier = suffixMultiplier(suffix);
      String number = numberPart.replaceAll("[\\s\\u00A0\\u202F\\u2009\\u2007\\u200A']", "");
      if (number.isEmpty()) {
         return EMPTY_NUMBER;
      }

      boolean hasSeparator = number.indexOf(46) >= 0 || number.indexOf(44) >= 0;
      if (!hasSeparator) {
         return multiplySaturating(parseInteger(number), multiplier);
      }

      if (multiplier == 1L && GROUPED_INTEGER_PATTERN.matcher(number).matches()) {
         return multiplySaturating(parseInteger(number.replaceAll("[.,]", "")), multiplier);
      }

      int decimalIndex = Math.max(number.lastIndexOf(46), number.lastIndexOf(44));
      String integerPart = number.substring(0, decimalIndex).replaceAll("[.,]", "");
      String fractionPart = number.substring(decimalIndex + 1).replaceAll("[^\\d]", "");
      if (integerPart.isEmpty() && fractionPart.isEmpty()) {
         return EMPTY_DECIMAL;
      }

      try {
         double decimal = Double.parseDouble(
            (integerPart.isEmpty() ? "0" : integerPart)
               + "."
               + (fractionPart.isEmpty() ? "0" : fractionPart)
         );
         double result = decimal * multiplier;
         return result > MAX_DECIMAL_RESULT ? DECIMAL_OVERFLOW_RESULT : Math.round(result);
      } catch (NumberFormatException invalidDecimal) {
         return INVALID_DECIMAL;
      }
   }

   private static long suffixMultiplier(String suffix) {
      if (suffix != null && !suffix.isEmpty()) {
         String normalizedSuffix = suffix.toLowerCase();

         return switch (normalizedSuffix) {
            case "кк", "kk", "млн", "m", "м" -> MILLION_MULTIPLIER;
            case "к", "k" -> THOUSAND_MULTIPLIER;
            case "млрд", "b", "б" -> BILLION_MULTIPLIER;
            default -> 1L;
         };
      } else {
         return 1L;
      }
   }

   public static long parseFirst(String text, long fallback) {
      if (text != null && !text.isEmpty()) {
         Matcher match = NUMBER_PATTERN.matcher(text);

         while (match.find()) {
            long value = parseMatch(match);
            if (value != INVALID_RESULT) {
               return value;
            }
         }

         return fallback;
      } else {
         return fallback;
      }
   }

   private static long parseInteger(String text) {
      String digits = text.replaceAll("[^\\d]", "");
      if (digits.isEmpty()) {
         return EMPTY_INTEGER;
      }

      if (digits.length() > 18) {
         return LONG_INTEGER_SATURATION;
      }

      try {
         return Long.parseLong(digits);
      } catch (NumberFormatException invalidInteger) {
         return INVALID_INTEGER;
      }
   }

   private MagnitudeNumberParser() {
   }

   public static long parseOrDefault(String text, long fallback) {
      return parseFirst(text, fallback);
   }

   private static long multiplySaturating(long value, long multiplier) {
      if (value == INVALID_MULTIPLICAND) {
         return INVALID_PRODUCT;
      } else if (value != SATURATED_MULTIPLICAND && multiplier != 1L) {
         long product = value * multiplier;
         return multiplier != 0L && product / multiplier != value ? PRODUCT_OVERFLOW_RESULT : product;
      } else {
         return value;
      }
   }
}
