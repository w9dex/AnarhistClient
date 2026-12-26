package dev.features.misc.autodeliver;

import java.util.regex.Pattern;

/** Strict server receipt from the supplied screenshot; never accept a chat substring. */
public final class PayProtocol {
   private static final Pattern COLORS = Pattern.compile("(?i)§[0-9a-fk-or]");
   private static final Pattern RECEIPT = Pattern.compile(
      "^(?:\\[(?:✓|✔|√|v)\\]\\s*)?Успешно!\\s+Игроку\\s+([a-zA-Z0-9_]{3,16})\\s+отправлено\\s+\\$([0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\\.00)?[.!]?$",
      Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

   private PayProtocol() {}
   public record Receipt(String nickname, long amount) {}

   public static boolean validNickname(String nickname) {
      return nickname != null && nickname.matches("[a-zA-Z0-9_]{3,16}");
   }

   public static long amount(int millions) {
      if (millions < 1) throw new IllegalArgumentException("Сумма должна быть положительной");
      return Math.multiplyExact((long)millions, 1_000_000L);
   }

   public static Receipt parseReceipt(String text) {
      if (text == null) return null;
      var matcher = RECEIPT.matcher(COLORS.matcher(text).replaceAll("").strip());
      if (!matcher.matches()) return null;
      try {
         long amount = Long.parseLong(matcher.group(2).replace(",", ""));
         return amount > 0L ? new Receipt(matcher.group(1), amount) : null;
      } catch (NumberFormatException invalid) { return null; }
   }

   public static boolean matches(String message, String nickname, long amount) {
      Receipt receipt = parseReceipt(message);
      return receipt != null && receipt.nickname().equalsIgnoreCase(nickname) && receipt.amount() == amount;
   }

   /** Exact known system failures only; never use arbitrary chat substrings. */
   public static boolean paymentRejected(String message) {
      if (message == null) return false;
      String clean = COLORS.matcher(message).replaceAll("").strip()
         .replaceAll("^\\[[!✘✖×]\\]\\s*", "").toLowerCase(java.util.Locale.ROOT)
         .replace('ё', 'е').replaceAll("[.!]+$", "").replaceAll("\\s+", " ");
      return java.util.Set.of("недостаточно средств", "у вас недостаточно средств", "недостаточно денег",
         "у вас недостаточно денег", "игрок не найден", "этот игрок не в сети", "игрок не в сети",
         "нельзя переводить деньги самому себе", "вы не можете отправить деньги самому себе").contains(clean);
   }
}
