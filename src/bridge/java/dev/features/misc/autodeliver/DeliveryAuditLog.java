package dev.features.misc.autodeliver;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;

/** Callers pass fixed event labels and transaction metadata, never HTTP bodies/headers. */
public final class DeliveryAuditLog {
   private final Path file;
   public DeliveryAuditLog(Path file) { this.file = file.toAbsolutePath().normalize(); }
   public Path file() { return this.file; }
   private static String safe(String value) {
      String text = value == null ? "-" : value.replaceAll("[\\r\\n\\t]", " ");
      text = text.replaceAll("(?i)(golden_key|cookie|authorization|token|csrf)[=: ]+[^ ;]+", "$1=[REDACTED]");
      return text.substring(0, Math.min(text.length(), 600));
   }
   public synchronized void write(String event, String order, String detail) throws IOException {
      Files.createDirectories(this.file.getParent());
      if (Files.exists(this.file) && Files.size(this.file) >= 8_000_000L) {
         Files.move(this.file, this.file.resolveSibling("autodelivery.prev.log"), StandardCopyOption.REPLACE_EXISTING);
      }
      Files.writeString(this.file, Instant.now() + " event=" + safe(event) + " order=" + safe(order) + " " + safe(detail) + System.lineSeparator(),
         StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
   }
}
