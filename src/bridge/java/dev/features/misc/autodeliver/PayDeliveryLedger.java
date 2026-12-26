package dev.features.misc.autodeliver;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Durable write-ahead intent. SENT is never automatically returned to QUEUED. */
public final class PayDeliveryLedger {
   public enum Stage { QUEUED, SENT, CONFIRM_REQUIRED, CONFIRM_SENT, COMPLETED, REVIEW, CANCELLED }
   public record Entry(String id, String conversation, String seller, String nickname, long amount,
                       String account, String server, Stage stage, long updatedAt, boolean notified) {
      public Entry state(Stage next) {
         return new Entry(id, conversation, seller, nickname, amount, account, server, next, System.currentTimeMillis(), notified);
      }
      public boolean belongsTo(String owner, String host) { return account.equals(owner) && server.equals(host); }
   }

   private final Path file;
   private Map<String, Entry> entries;
   private java.nio.channels.FileChannel leaseChannel;
   private java.nio.channels.FileLock lease;
   public PayDeliveryLedger(Path file) { this.file = file.toAbsolutePath().normalize(); }
   public Path file() { return this.file; }

   public synchronized boolean hasLease() { return this.lease != null && this.lease.isValid(); }
   public synchronized void acquire() throws IOException {
      if (this.hasLease()) throw new IOException("Ledger already in use");
      Files.createDirectories(this.file.getParent());
      var channel = java.nio.channels.FileChannel.open(this.file.resolveSibling("orders.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
      try {
         var lock = channel.tryLock();
         if (lock == null) throw new IOException("Другой клиент уже выполняет выдачу");
         this.leaseChannel = channel; this.lease = lock; this.entries = null;
      } catch (Exception busy) { channel.close(); throw new IOException("Журнал занят другим процессом/модулем", busy); }
   }
   public synchronized void release() throws IOException {
      try { if (this.lease != null) this.lease.release(); }
      finally { this.lease = null; if (this.leaseChannel != null) this.leaseChannel.close(); this.leaseChannel = null; this.entries = null; }
   }

   private void load() throws IOException {
      if (this.entries != null) return;
      Map<String, Entry> loaded = new LinkedHashMap<>();
      if (Files.exists(this.file)) {
         try {
            if (!Files.isRegularFile(this.file) || Files.size(this.file) > 8_000_000L) throw new IOException("Invalid ledger size/type");
            JsonObject root = JsonParser.parseString(Files.readString(this.file, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.get("version").getAsInt() != 1) throw new IOException("Unsupported ledger version");
            for (JsonElement element : root.getAsJsonArray("entries")) {
               JsonObject json = element.getAsJsonObject();
               Entry entry = new Entry(json.get("id").getAsString(), json.get("conversation").getAsString(), json.get("seller").getAsString(),
                  json.get("nickname").getAsString(), positiveLong(json.get("amount")), json.get("account").getAsString(),
                  json.get("server").getAsString(), Stage.valueOf(json.get("stage").getAsString()), positiveLong(json.get("updatedAt")), json.get("notified").getAsBoolean());
               validate(entry);
               if (loaded.put(entry.id(), entry) != null || loaded.size() > 10000) throw new IOException("Duplicate/excess ledger entries");
            }
         } catch (Exception invalid) { throw new IOException("Журнал выдач не читается; автоматическая перезапись запрещена", invalid); }
      }
      this.entries = loaded;
   }

   private static long positiveLong(JsonElement value) {
      String number = value.getAsString();
      if (!number.matches("[0-9]+")) throw new IllegalArgumentException("Invalid number");
      long parsed = Long.parseLong(number);
      if (parsed <= 0L) throw new IllegalArgumentException("Nonpositive number");
      return parsed;
   }

   private static void validate(Entry entry) {
      if (!entry.id().matches("[a-zA-Z0-9-]{1,64}") || !entry.conversation().matches("[a-zA-Z0-9_-]{1,100}")
         || !entry.seller().matches("[0-9]{1,30}") || !PayProtocol.validNickname(entry.nickname()) || entry.amount() <= 0L
         || entry.account().isBlank() || entry.account().length() > 100 || entry.server().isBlank() || entry.server().length() > 300
         || entry.stage() == null || entry.updatedAt() <= 0L) throw new IllegalArgumentException("Invalid ledger entry");
   }

   private void save(Map<String, Entry> next) throws IOException {
      if (!this.hasLease()) throw new IOException("Ledger write requires exclusive lease");
      JsonObject root = new JsonObject(); root.addProperty("version", 1);
      JsonArray list = new JsonArray();
      next.values().forEach(entry -> list.add(new Gson().toJsonTree(entry)));
      root.add("entries", list);
      Files.createDirectories(this.file.getParent());
      Path temporary = Files.createTempFile(this.file.getParent(), "pay-ledger-", ".tmp");
      try {
         byte[] bytes = new Gson().toJson(root).getBytes(StandardCharsets.UTF_8);
         try (var channel = java.nio.channels.FileChannel.open(temporary, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            var buffer = java.nio.ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) channel.write(buffer);
            channel.force(true);
         }
         try { Files.move(temporary, this.file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
         catch (AtomicMoveNotSupportedException unsupported) { Files.move(temporary, this.file, StandardCopyOption.REPLACE_EXISTING); }
         this.entries = next;
      } finally { Files.deleteIfExists(temporary); }
   }

   public synchronized List<Entry> entries() throws IOException { this.load(); return List.copyOf(this.entries.values()); }
   public synchronized Entry get(String id) throws IOException { this.load(); return this.entries.get(id); }

   public synchronized boolean reserve(Entry entry) throws IOException {
      this.load(); validate(entry);
      if (entry.stage() != Stage.QUEUED) throw new IllegalArgumentException("New entry must be queued");
      if (this.entries.containsKey(entry.id())) return false;
      if (this.entries.size() >= 10000) throw new IOException("Журнал заполнен; требуется архивирование вручную");
      Map<String, Entry> next = new LinkedHashMap<>(this.entries); next.put(entry.id(), entry); this.save(next); return true;
   }

   public synchronized Entry transition(String id, Stage expected, Stage nextStage) throws IOException {
      this.load(); Entry old = this.entries.get(id);
      if (old == null || old.stage() != expected) throw new IOException("Unexpected delivery state");
      boolean allowed = expected == Stage.QUEUED && (nextStage == Stage.SENT || nextStage == Stage.CANCELLED || nextStage == Stage.REVIEW)
         || expected == Stage.SENT && (nextStage == Stage.CONFIRM_REQUIRED || nextStage == Stage.COMPLETED || nextStage == Stage.REVIEW)
         || expected == Stage.CONFIRM_REQUIRED && (nextStage == Stage.CONFIRM_SENT || nextStage == Stage.COMPLETED || nextStage == Stage.REVIEW)
         || expected == Stage.CONFIRM_SENT && (nextStage == Stage.COMPLETED || nextStage == Stage.REVIEW)
         || expected == Stage.REVIEW && (nextStage == Stage.COMPLETED || nextStage == Stage.CANCELLED);
      if (!allowed) throw new IOException("Unsafe delivery transition");
      Entry changed = old.state(nextStage); Map<String, Entry> next = new LinkedHashMap<>(this.entries); next.put(id, changed); this.save(next); return changed;
   }

   public synchronized void recoverUncertain() throws IOException {
      this.load(); Map<String, Entry> next = new LinkedHashMap<>(this.entries); boolean changed = false;
      for (Entry entry : this.entries.values()) if (entry.stage() == Stage.SENT || entry.stage() == Stage.CONFIRM_REQUIRED || entry.stage() == Stage.CONFIRM_SENT) { next.put(entry.id(), entry.state(Stage.REVIEW)); changed = true; }
      if (changed) this.save(next);
   }

   public synchronized void markNotified(String id) throws IOException {
      this.load(); Entry old = this.entries.get(id);
      if (old == null || old.stage() != Stage.COMPLETED) throw new IOException("Not completed");
      Entry changed = new Entry(old.id(), old.conversation(), old.seller(), old.nickname(), old.amount(), old.account(), old.server(), old.stage(), old.updatedAt(), true);
      Map<String, Entry> next = new LinkedHashMap<>(this.entries); next.put(id, changed); this.save(next);
   }
}
