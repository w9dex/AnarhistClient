package dev.features.autosell;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** Deterministic prices and one confirmation repeat; no timing jitter or server-name rules. */
final class BindSalePolicy {
   private String pending;
   private boolean repeated;

   public void begin(String command) { this.pending=command; this.repeated=false; }
   public void clear() { this.pending=null; this.repeated=false; }

   public String confirmation(String message) {
      String text=message.replaceAll("§.","").toLowerCase(Locale.ROOT).replace('ё','е').replaceAll("\\s+"," ");
      if(pending==null || repeated || !text.contains("выстав") || !text.contains("дешев")
            || !text.contains("подтверд") || !(text.contains("еще раз") || text.contains("повтор"))) return null;
      this.repeated=true;
      return this.pending;
   }

   public static long adjustedUnit(long market,boolean higher,boolean percentage,String adjustment) {
      if(market<=0 || market==Long.MAX_VALUE) return 0;
      try {
         BigDecimal value=new BigDecimal(adjustment.trim());
         if(value.signum()<0) return 0;
         BigDecimal base=BigDecimal.valueOf(market);
         BigDecimal change=percentage?base.multiply(value).movePointLeft(2):value;
         BigDecimal result=higher?base.add(change):base.subtract(change);
         return result.max(BigDecimal.ONE).setScale(0,RoundingMode.DOWN).longValueExact();
      } catch(NumberFormatException | ArithmeticException invalid) { return 0; }
   }

   public static long listingPrice(long unit,int count) {
      if(unit<=0 || count<=0 || unit>Long.MAX_VALUE/count) return 0;
      return unit*count;
   }
}
