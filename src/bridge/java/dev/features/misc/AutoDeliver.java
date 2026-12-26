package dev.features.misc;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import dev.core.module.setting.TextSetting;
import dev.game.ChatUtil;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import dev.features.misc.autodeliver.AutoDeliveryGuide;
import dev.features.misc.autodeliver.PayProtocol;
import dev.features.misc.autodeliver.PayDeliveryLedger;
import dev.features.misc.autodeliver.PayDeliveryLedger.Stage;
import dev.features.misc.autodeliver.DeliveryAuditLog;
import java.io.IOException;
import java.util.Locale;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;

/** FunPay currency delivery through /pay; all uncertain sends require manual review. */
public class AutoDeliver extends Module {
   private static final Minecraft mc = Minecraft.getInstance();
   private static final String FUNPAY = "https://funpay.com";
   private static final Pattern APP_DATA = Pattern.compile("data-app-data=\"([^\"]*)\"");
   private static final Pattern ORDER_UNITS = Pattern.compile("(\\d+)\\s*шт\\.");
   private static final Pattern ANARCHY_TITLE = Pattern.compile("Анархия-(\\d+)");
   private static final Pattern COLOR_CODES = Pattern.compile("(?i)§[0-9a-fk-or]");
   private static final long POLL_SECONDS = 4L;
   private static final long ACTION_GAP_MS = 300L;

   private final TextSetting goldenKey = add(new TextSetting("Golden Key", "Your FunPay golden_key cookie. Secret: never share it", "", 256, "golden_key"));
   private final TextSetting pricePerMillion = add(new TextSetting("Price Per Million", "Your lot price for 1kk, +-25% tolerance. Empty accepts any price", "", 32, "any"));
   private final NumberSetting minimumMillions = add(new NumberSetting("Sell From", "Smallest order in kk that is delivered automatically", 10, 1, 50, 1));
   private final TextSetting deliveryAnarchy = add(new TextSetting("Delivery Anarchy", "Anarchy the /pay is sent from, like an305", "an305", 16, "an305"));

   private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();
   private final Map<String, String> cookies = new HashMap<>();
   private final List<String> seenOrderIds = new ArrayList<>();
   private final ConcurrentLinkedQueue<Delivery> queue = new ConcurrentLinkedQueue<>();
   private ScheduledExecutorService poller;
   private volatile String userId;
   private volatile String csrfToken;
   private String conversationTag = Integer.toHexString((int)(System.nanoTime() & Integer.MAX_VALUE));
   private volatile List<Conversation> conversations;
   private volatile List<Order> orders;
   private long lastGameActionAt;
   private long lastAnarchySwitchAt;
   private volatile String marketplaceStatus = "Опрос ещё не запускался";
   private volatile long lastPollAt;
   private volatile long lastOrdersReadAt;
   private PayDeliveryLedger ledger;
   private DeliveryAuditLog auditLog;
   private String boundAccount, boundServer;
   private Object boundConnection;
   private String activeKey, activePrice;
   private int activeAnarchy;
   private float activeMinimum;
   private volatile String operationalError = "";
   private volatile int workerGeneration;
   private final ThreadLocal<Integer> workerContext = new ThreadLocal<>();
   private final ConcurrentLinkedQueue<Notice> notices = new ConcurrentLinkedQueue<>();
   private String lastWaitReason = "";


   public AutoDeliver() {
      super("Auto Deliver", "Delivers FunPay currency orders through /pay", Category.MISC);
   }


   private static java.nio.file.Path dir() {
      return FabricLoader.getInstance().getConfigDir().resolve("ruhtles").resolve("autodelivery");
   }

   private PayDeliveryLedger ledger() {
      if (this.ledger == null) this.ledger = new PayDeliveryLedger(dir().resolve("orders.json"));
      return this.ledger;
   }

   private boolean audit(String event, String order, String detail) {
      try {
         if (this.auditLog == null) this.auditLog = new DeliveryAuditLog(dir().resolve("autodelivery.log"));
         this.auditLog.write(event, order, detail);
         return true;
      } catch (IOException failure) {
         this.operationalError = "Не удалось записать лог; выдача остановлена";
         return false;
      }
   }

   private void fault(String reason) {
      this.operationalError = reason;
      this.audit("STOP", "-", reason);
   }

   public List<String> diagnosticLines() {
      List<String> lines = new ArrayList<>();
      lines.add("AutoDeliver /pay: " + (this.isEnabled() ? "включён" : "выключен"));
      lines.add("Golden-Key: " + (this.goldenKey.get().isBlank() ? "не задан" : "задан (скрыт)"));
      lines.add("Привязанный аккаунт: " + (this.boundAccount == null ? "ещё не выбран" : this.boundAccount));
      lines.add("FunPay: " + this.marketplaceStatus + "; очередь: " + this.queue.size());
      if (!this.operationalError.isEmpty()) lines.add("СТОП: " + this.operationalError);
      lines.addAll(AutoDeliveryGuide.configurationWarnings(!this.goldenKey.get().isBlank(), this.pricePerMillion.get(), this.deliveryAnarchy.get()));
      try {
         long now = System.currentTimeMillis();
         for (var entry : this.ledger().entries()) {
            if (entry.stage() != Stage.COMPLETED && entry.stage() != Stage.CANCELLED)
               lines.add("#" + entry.id() + ": " + entry.stage() + ", " + entry.nickname() + ", $" + entry.amount() + ", возраст " + Math.max(0L, now-entry.updatedAt())/1000L + " с");
         }
      } catch (IOException failure) { lines.add("Журнал повреждён/недоступен; платежи запрещены"); }
      lines.add("Лог: config/ruhtles/autodelivery/autodelivery.log; журнал: config/ruhtles/autodelivery/orders.json");
      lines.add("Неизвестный результат /pay не повторяется. REVIEW требует ручной сверки; .autodelivery help");
      return List.copyOf(lines);
   }

   public void resolveReview(String id, String resolution) throws IOException {
      if (this.isEnabled()) throw new IOException("Сначала отключи AutoDeliver и сверь платёж вручную");
      id = stripHash(id);
      var entry = this.ledger().get(id);
      if (entry == null || entry.stage() != Stage.REVIEW) throw new IOException("Заказ не находится в REVIEW");
      Stage next = switch (resolution) { case "paid" -> Stage.COMPLETED; case "cancelled" -> Stage.CANCELLED; default -> throw new IOException("Укажи paid или cancelled"); };
      if (!this.audit("MANUAL_REVIEW", id, "resolution=" + next)) throw new IOException("Не удалось записать лог");
      this.ledger().acquire();
      try {
         this.ledger().transition(id, Stage.REVIEW, next);
         if (next == Stage.COMPLETED) this.ledger().markNotified(id); // manual resolution is not a server receipt
      } finally { this.ledger().release(); }
   }

   @Override
   protected void onEnable() {
      
      if (this.poller != null && !this.poller.isTerminated()) {
         ChatUtil.warn("AutoDeliver: предыдущий сетевой поток ещё завершается. Подожди несколько секунд перед повторным включением.");
         this.setEnabled(false); return;
      }
      List<String> warnings = AutoDeliveryGuide.configurationWarnings(!this.goldenKey.get().isBlank(), this.pricePerMillion.get(), this.deliveryAnarchy.get());
      if (!warnings.isEmpty() || mc.player == null || mc.level == null || mc.getCurrentServer() == null || mc.player.connection == null) {
         ChatUtil.warn("AutoDeliver: зайди нужным аккаунтом на сервер и исправь настройки: .autodelivery check");
         this.setEnabled(false);
         return;
      }
      this.boundAccount = mc.player.getUUID().toString();
      this.boundServer = mc.getCurrentServer().ip.toLowerCase(Locale.ROOT).trim();
      this.boundConnection = mc.player.connection.getConnection();
      this.activeKey = this.goldenKey.get();
      this.activePrice = this.pricePerMillion.get();
      this.activeAnarchy = AutoDeliveryGuide.anarchyNumber(this.deliveryAnarchy.get());
      this.activeMinimum = this.minimumMillions.getFloat();
      this.operationalError = "";
      this.lastWaitReason = "";
      try {
         this.ledger().acquire();
         this.ledger().recoverUncertain();
         this.queue.clear();
         for (var entry : this.ledger().entries())
            if (entry.stage() == Stage.QUEUED && entry.belongsTo(this.boundAccount, this.boundServer)) this.queue.add(delivery(entry));
      } catch (IOException failure) {
         ChatUtil.warn("AutoDeliver: журнал выдач недоступен, запуск запрещён");
         this.setEnabled(false);
         return;
      }
      if (!this.audit("START", "-", "account=" + this.boundAccount + " server=" + this.boundServer + " restored=" + this.queue.size())) {
         this.setEnabled(false); return;
      }
      this.userId = null;
      this.csrfToken = null;
      this.conversations = null;
      this.orders = null;
      this.seenOrderIds.clear();
      this.notices.clear();
      this.lastPollAt = this.lastOrdersReadAt = 0L;
      this.marketplaceStatus = "Ожидание первого опроса";
      int generation = ++this.workerGeneration;
      this.poller = Executors.newSingleThreadScheduledExecutor(task -> {
         Thread thread = new Thread(task, "ruhtles-funpay-deliver"); thread.setDaemon(true); return thread;
      });
      this.poller.scheduleWithFixedDelay(() -> this.runWorker(generation, this::poll), 0L, POLL_SECONDS, TimeUnit.SECONDS);
   }

   @Override
   protected void onDisable() {
      
      ++this.workerGeneration;
      if (this.poller != null) this.poller.shutdownNow(); // retain until terminated; no overlapping generations
      try { if (this.ledger != null && this.ledger.hasLease()) this.ledger.recoverUncertain(); }
      catch (IOException failure) { this.fault("Не удалось сохранить остановленную выдачу"); }
      finally { try { if (this.ledger != null) this.ledger.release(); } catch (IOException failure) { this.fault("Не удалось освободить журнал выдач"); } }
      this.marketplaceStatus = "Опрос остановлен; журнал сохранён";
      this.audit("STOP", "-", "pending orders retained; sent intents require manual review");
   }

   private boolean boundContext() {
      return mc.player != null && mc.level != null && mc.getCurrentServer() != null
         && mc.player.getUUID().toString().equals(this.boundAccount)
         && mc.getCurrentServer().ip.toLowerCase(Locale.ROOT).trim().equals(this.boundServer)
         && mc.player.connection != null && mc.player.connection.getConnection() == this.boundConnection;
   }

   private void waitReason(String reason, String order) {
      if (!reason.equals(this.lastWaitReason)) { this.lastWaitReason = reason; this.audit("WAIT", order, reason); }
   }

   @EventHandler
   private void onTick(TickEvent.Pre event) {
      if (!this.isEnabled() || !this.operationalError.isEmpty()) return;
      if (!this.boundContext()) { this.waitReason("bound account/connection is not active; no commands", "-"); return; }
      Delivery job = this.queue.peek();
      try {
         for (var entry : this.ledger().entries())
            if (entry.stage() == Stage.REVIEW && entry.belongsTo(this.boundAccount, this.boundServer)) {
               this.waitReason("manual review blocks further transfers", entry.id()); return;
            }
         if (job == null) return;
         var entry = this.ledger().get(job.orderId);
         if (entry == null) { this.fault("Заказ отсутствует в журнале"); return; }
         if (entry.stage() == Stage.COMPLETED || entry.stage() == Stage.CANCELLED) { this.queue.poll(); return; }
         long now = System.currentTimeMillis();

         if (entry.stage() == Stage.SENT) {
            if (now - entry.updatedAt() > 15_000L) {
               this.review(entry, "second /pay window expired; DO NOT RESEND");
            } else if (now - this.lastGameActionAt >= 1000L) {
               this.ledger().transition(entry.id(), Stage.SENT, Stage.CONFIRM_REQUIRED);
               this.audit("PAY_REPEAT_READY", entry.id(), "automatic second entry after 1000 ms; no confirmation text required");
            }
            return;
         }
         if (entry.stage() == Stage.CONFIRM_SENT) {
            if (now - entry.updatedAt() > 30_000L) this.review(entry, "receipt timeout after second /pay; DO NOT RESEND");
            return;
         }
         if (entry.stage() == Stage.CONFIRM_REQUIRED) {
            if (now - entry.updatedAt() > 15_000L) { this.review(entry, "confirmation request expired"); return; }
            if (now - this.lastGameActionAt < ACTION_GAP_MS) return;
            if (this.orders == null || now - this.lastOrdersReadAt > 12_000L) return;
            Order fresh = this.orders.stream().filter(order -> stripHash(order.id()).equals(entry.id())).findFirst().orElse(null);
            if (fresh == null || PayProtocol.amount(fresh.millions()) != entry.amount() || !entry.seller().equals(this.userId)) {
               this.review(entry, "order changed before second /pay"); return;
            }
            if (!this.audit("PAY_CONFIRM_INTENT", entry.id(), "automatic second entry; exactly one repeat")) return;
            this.ledger().transition(entry.id(), Stage.CONFIRM_REQUIRED, Stage.CONFIRM_SENT);
            this.command("pay " + entry.nickname() + " " + entry.amount());
            this.audit("PAY_CONFIRM_SENT", entry.id(), "second identical command sent; waiting for exact receipt; no further retries");
            return;
         }
         if (entry.stage() != Stage.QUEUED) return;
         if (now - job.createdAt > 300_000L) { this.review(entry, "buyer/server not ready within 5 minutes"); return; }
         if (this.orders == null || now - this.lastOrdersReadAt > 12_000L) {
            this.waitReason("fresh paid-order snapshot is unavailable", job.orderId); return;
         }
         Order paid = this.orders.stream().filter(order -> stripHash(order.id()).equals(job.orderId)).findFirst().orElse(null);
         if (paid == null || PayProtocol.amount(paid.millions()) != entry.amount()) {
            this.ledger().transition(entry.id(), Stage.QUEUED, Stage.CANCELLED);
            this.audit("CANCEL_BEFORE_PAY", entry.id(), "order absent/amount changed; no payment sent");
            this.queue.poll(); return;
         }
         if (!entry.seller().equals(this.userId)) { this.review(entry, "FunPay seller identity changed"); return; }
         if (this.currentAnarchy() != this.activeAnarchy) {
            if (now - this.lastAnarchySwitchAt >= 5000L) {
               this.lastAnarchySwitchAt = now;
               if (this.audit("JOIN_ANARCHY", entry.id(), "anarchy=" + this.activeAnarchy)) this.command("an" + this.activeAnarchy);
            }
            return;
         }
         if (mc.getConnection() == null || mc.getConnection().getPlayerInfo(entry.nickname()) == null) {
            this.waitReason("buyer is not in the player list: " + entry.nickname(), entry.id()); return;
         }
         if (this.notices.stream().anyMatch(notice -> notice.conversation.equals(entry.conversation()))) {
            this.waitReason("buyer notification is pending", entry.id()); return;
         }
         if (now - this.lastGameActionAt < ACTION_GAP_MS) return;
         if (!this.audit("PAY_INTENT", entry.id(), "account=" + this.boundAccount + " recipient=" + entry.nickname() + " amount=" + entry.amount())) return;
         this.ledger().transition(entry.id(), Stage.QUEUED, Stage.SENT); // durable BEFORE the one-shot command
         this.command("pay " + entry.nickname() + " " + entry.amount());
         this.lastWaitReason = "";
         this.audit("PAY_SENT", entry.id(), "automatic second entry scheduled after 1000 ms unless receipt/error arrives; maximum two commands");
      } catch (Exception failure) {
         this.fault("Ошибка выдачи/журнала: " + failure.getClass().getSimpleName() + "; повтор /pay запрещён");
      }
   }

   private void review(PayDeliveryLedger.Entry entry, String reason) throws IOException {
      this.ledger().transition(entry.id(), entry.stage(), Stage.REVIEW);
      this.audit("REVIEW", entry.id(), reason);
   }


   @EventHandler
   private void onPacket(PacketEvent.Receive event) {
      if (!this.isEnabled() || !(event.packet instanceof ClientboundSystemChatPacket packet)) return;
      String text = packet.content().getString();
      int generation = this.workerGeneration;
      mc.execute(() -> {
         if (!this.isEnabled() || generation != this.workerGeneration) return;
         Delivery job = this.queue.peek();
         if (job == null) return;
         try {
            var entry = this.ledger().get(job.orderId);
            if (entry == null || !entry.belongsTo(this.boundAccount, this.boundServer)
               || System.currentTimeMillis() - entry.updatedAt() > 30_000L) return;
            boolean pending = entry.stage() == Stage.SENT || entry.stage() == Stage.CONFIRM_REQUIRED || entry.stage() == Stage.CONFIRM_SENT;
            if (!pending) return;
            PayProtocol.Receipt receipt = PayProtocol.parseReceipt(text);
            if (receipt != null) {
               if (!PayProtocol.matches(text, entry.nickname(), entry.amount())) {
                  this.audit("RECEIPT_MISMATCH", entry.id(), "received recipient=" + receipt.nickname() + " amount=" + receipt.amount()); return;
               }
               this.ledger().transition(entry.id(), entry.stage(), Stage.COMPLETED);
               this.queue.poll();
               this.audit("PAY_CONFIRMED", entry.id(), "recipient=" + entry.nickname() + " amount=" + entry.amount());
            } else if (PayProtocol.paymentRejected(text)) {
               this.review(entry, "server rejected /pay; automatic repeat cancelled");

            }
         } catch (IOException failure) { this.fault("Не удалось сохранить подтверждение платежа; проверь журнал вручную"); }
      });
   }

   private void command(String command) {
      if (!this.boundContext() || !this.operationalError.isEmpty()) throw new IllegalStateException("Wrong delivery context");
      this.lastGameActionAt = System.currentTimeMillis();
      mc.player.connection.sendCommand(command);
   }

   private int currentAnarchy() {
      Objective sidebar = mc.level.getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR);
      if (sidebar == null) return -1;
      Matcher matcher = ANARCHY_TITLE.matcher(COLOR_CODES.matcher(sidebar.getDisplayName().getString()).replaceAll(""));
      try { return matcher.find() ? Integer.parseInt(matcher.group(1)) : -1; }
      catch (NumberFormatException invalid) { return -1; }
   }

   private boolean activeWorker() {
      Integer generation = this.workerContext.get();
      return this.isEnabled() && generation != null && generation == this.workerGeneration && !Thread.currentThread().isInterrupted();
   }

   private void runWorker(int generation, Runnable work) {
      this.workerContext.set(generation);
      try { if (this.activeWorker()) work.run(); }
      finally { this.workerContext.remove(); }
   }

   private HttpResponse<String> request(HttpRequest request) throws IOException, InterruptedException {
      if (!this.activeWorker()) throw new IOException("Worker stopped");
      URI uri = request.uri();
      if (!"https".equals(uri.getScheme()) || !"funpay.com".equals(uri.getHost()) || uri.getUserInfo() != null
         || uri.getPort() != -1 && uri.getPort() != 443) throw new IOException("Foreign request origin");
      HttpResponse<String> response = this.http.send(request, HttpResponse.BodyHandlers.ofString());
      if (!this.activeWorker()) throw new IOException("Stale worker response");
      if (response.statusCode() != 200) throw new IOException("HTTP status " + response.statusCode());
      return response;
   }

   private static Delivery delivery(PayDeliveryLedger.Entry entry) {
      Delivery job = new Delivery();
      job.orderId = entry.id(); job.nickname = entry.nickname(); job.conversationId = entry.conversation();
      return job;
   }


   // ---------------------------------------------------------------- FunPay


   private void poll() {
      if (!this.activeWorker() || !this.operationalError.isEmpty()) return;
      this.lastPollAt = System.currentTimeMillis();
      try {
         if (!this.ensureSession()) {
            if (this.activeWorker()) { this.orders = null; this.lastOrdersReadAt = 0L; this.marketplaceStatus = "Авторизация не прошла"; this.audit("AUTH_FAILED", "-", "check key/network; credentials omitted"); }
            return;
         }
         if (!this.activeWorker()) return;
         this.refreshOrders();
         if (this.orders != null) this.refreshConversations();
         this.flushNotices();
         this.notifyCompleted();
      } catch (Exception failure) {
         if (!this.activeWorker()) return;
         this.userId = null; this.orders = null; this.lastOrdersReadAt = 0L;
         this.marketplaceStatus = "Ошибка опроса: " + failure.getClass().getSimpleName();
         this.audit("POLL_FAILED", "-", "type=" + failure.getClass().getSimpleName());
      }
   }


   private boolean ensureSession() {
      if (this.userId != null) {
         return true;
      }
      try {
         this.cookies.clear();
         HttpResponse<String> home = this.request(
            HttpRequest.newBuilder(URI.create(FUNPAY + "/")).timeout(Duration.ofSeconds(5)).header("cookie", "golden_key=" + this.activeKey).GET().build());
         if (textByClass(home.body(), "user-link-name").isEmpty()) {
            return false;
         }
         Matcher appData = APP_DATA.matcher(home.body());
         if (!appData.find()) {
            return false;
         }
         JsonObject json = JsonParser.parseString(decodeEntities(appData.group(1))).getAsJsonObject();
         if (!this.activeWorker()) return false;
         this.userId = json.get("userId").getAsString();
         this.csrfToken = json.get("csrf-token").getAsString();
         this.captureCookies(home);
         this.audit("AUTH_OK", "-", "seller=" + this.userId);
         return true;
      } catch (Exception failure) {
         return false;
      }
   }


   private void refreshOrders() throws IOException {
      List<Order> latest = this.fetchPaidOrders();
      if (!this.activeWorker()) return;
      if (latest == null) {
         this.orders = null; this.lastOrdersReadAt = 0L; this.marketplaceStatus = "Не удалось прочитать заказы";
         this.audit("ORDERS_FAILED", "-", "payments blocked until a fresh snapshot"); return;
      }
      List<Order> previous = this.orders;
      this.orders = List.copyOf(latest);
      this.lastOrdersReadAt = System.currentTimeMillis();
      this.marketplaceStatus = "Подходящих оплаченных заказов: " + latest.size();
      this.audit("POLL_OK", "-", "paidOrders=" + latest.size() + " deliveryQueue=" + this.queue.size());
      if (previous == null && this.seenOrderIds.isEmpty()) {
         for (Order order : latest) this.seenOrderIds.add(order.id());
         this.audit("BASELINE", "-", "existing paid orders skipped; restored queued orders retained"); return;
      }
      List<Conversation> chats = this.conversations;
      if (chats == null) return;
      if (previous != null) for (Order old : previous) {
         if (latest.stream().noneMatch(order -> order.id().equals(old.id()))) {
            chats.stream().filter(chat -> old.id().equals(chat.orderId)).forEach(chat -> chat.phase = null);
         }
      }
      for (Order order : latest) {
         if (this.seenOrderIds.contains(order.id()) || this.ledger().get(stripHash(order.id())) != null) continue;
         Conversation chat = chats.stream().filter(candidate -> candidate.buyerLogin.equalsIgnoreCase(order.buyerLogin()) && candidate.phase == null).findFirst().orElse(null);
         if (chat == null) continue; // no premature seen marker: retry when conversation appears
         if (this.seenOrderIds.size() >= 10000) { this.fault("Слишком много заказов за запуск; требуется ручная проверка"); return; }
         this.seenOrderIds.add(order.id()); chat.orderId = order.id();
         this.audit("ORDER_NEW", stripHash(order.id()), "millions=" + order.millions());
         if (order.millions() < this.activeMinimum) {
            chat.phase = Phase.MANUAL;
            this.audit("REFUND_MANUAL", stripHash(order.id()), "below minimum; no unverified refund is claimed");
            this.sendBuyerMessage(chat.id, "Заказ меньше минимальной суммы. Автовыдача остановлена. Продавец проверит заказ и оформит возврат вручную; автоматический возврат не подтверждён.");
         } else {
            this.sendBuyerMessage(chat.id, "👋 Привет! Автовыдача через /pay. Ваш заказ: " + order.millions()
               + " кк. Напишите игровой ник одним сообщением (3–16 символов: латиница, цифры, _). Для отмены до перевода напишите «Отмена» — передам заказ на ручную проверку возврата.");
            chat.phase = Phase.NICKNAME;
         }
      }
   }


   private List<Order> fetchPaidOrders() {
      try {
         HttpResponse<String> response = this.request(this.ajax(FUNPAY + "/orders/trade").POST(HttpRequest.BodyPublishers.noBody()).build());
         this.captureCookies(response);
         if (!response.body().contains("tc-item") && !response.body().contains("tc-list")) return null;
         List<Order> result = new ArrayList<>();
         for (String item : splitByClass(response.body(), "tc-item")) {
            try {
               String descSection = item.contains("order-desc") ? item.substring(item.indexOf("order-desc")) : "";
               if (!textByClass(item, "tc-status").equalsIgnoreCase("Оплачен") || !textByClass(descSection, "text-muted").contains("Валюта")) {
                  continue;
               }
               int units = 1;
               Matcher unitsMatcher = ORDER_UNITS.matcher(textByClass(item, "order-desc"));
               while (unitsMatcher.find()) {
                  units = Integer.parseInt(unitsMatcher.group(1));
               }
               if (units < 1) continue;
               double price = Double.parseDouble(textByClass(item, "tc-price").replace(',', '.').replaceAll("[^0-9.]", ""));
               String buyer = textByClass(item, "media-user-name");
               if (Double.isFinite(price) && price > 0D && this.matchesUnitPrice(price / units) && !buyer.isEmpty()) {
                  result.add(new Order(textByClass(item, "tc-order"), buyer, units));
               }
            } catch (Exception skip) {
               // битая карточка заказа — пропускаем
            }
         }
         return result;
      } catch (Exception failure) {
         return null;
      }
   }

   private void refreshConversations() throws Exception {
      List<Conversation> latest = this.fetchConversations();
      if (latest.isEmpty()) {
         return;
      }
      List<Conversation> previous = this.conversations;
      this.conversations = latest;
      if (previous == null) {
         return;
      }
      for (Conversation chat : latest) {
         Conversation old = previous.stream().filter(c -> c.id.equals(chat.id)).findFirst().orElse(null);
         long lastSeen = old != null ? old.latestMessageId : 0L;
         if (old != null) {
            chat.phase = old.phase;
            chat.nickname = old.nickname;
            chat.orderId = old.orderId;
         }
         if (chat.latestMessageId > lastSeen) {
            this.handleNewMessages(chat, lastSeen);
         }
      }
   }


   private void handleNewMessages(Conversation chat, long lastSeen) throws Exception {
      JsonArray objects = this.runner(chatNodeRequest(chat.id), "false").getAsJsonArray("objects");
      if (objects == null) return;
      for (JsonElement element : objects) {
         JsonObject node = element.getAsJsonObject();
         if (!"chat_node".equalsIgnoreCase(node.get("type").getAsString())) continue;
         for (JsonElement messageElement : node.getAsJsonObject("data").getAsJsonArray("messages")) {
            if (!this.activeWorker()) return;
            JsonObject message = messageElement.getAsJsonObject();
            String author = message.get("author").getAsString();
            if (message.get("id").getAsLong() <= lastSeen || author.equals(this.userId) || author.equals("0")) continue;
            String text = textByClass(message.get("html").getAsString(), "chat-msg-text").strip();
            String word = text.toLowerCase(Locale.ROOT);
            Order order = this.findOrder(chat);
            if (order == null || chat.phase == null || chat.phase == Phase.DELIVERY || chat.phase == Phase.MANUAL) continue;
            if (word.equals("отмена") || word.equals("otmena")) {
               chat.phase = Phase.MANUAL;
               this.audit("CANCEL_REQUEST", stripHash(order.id()), "before pay; refund requires manual verification");
               this.sendBuyerMessage(chat.id, "Автоматическая выдача остановлена. Продавец проверит заказ и возврат вручную. Деньги не считаются возвращёнными без подтверждения FunPay.");
            } else if (chat.phase == Phase.NICKNAME) {
               if (!PayProtocol.validNickname(text)) {
                  this.sendBuyerMessage(chat.id, "Ник должен содержать 3–16 символов: латинские буквы, цифры и _. Пришлите только ник."); continue;
               }
               chat.nickname = text; chat.phase = Phase.CONFIRM;
               this.sendBuyerMessage(chat.id, "Проверьте: ник " + text + ", сумма " + order.millions() + " кк. Да/+ — подтверждаю, Нет/- — изменить ник, Отмена — остановить выдачу.");
               this.audit("NICKNAME", stripHash(order.id()), "recipient=" + text + " awaiting explicit buyer confirmation");
            } else if (chat.phase == Phase.CONFIRM) {
               boolean yes = List.of("да", "da", "+", "✓").contains(word);
               boolean no = List.of("нет", "net", "-", "✗").contains(word);
               if (yes && PayProtocol.validNickname(chat.nickname)) {
                  var entry = new PayDeliveryLedger.Entry(stripHash(order.id()), chat.id, this.userId, chat.nickname, PayProtocol.amount(order.millions()),
                     this.boundAccount, this.boundServer, Stage.QUEUED, System.currentTimeMillis(), false);
                  if (this.ledger().reserve(entry)) {
                     if (!this.activeWorker()) return;
                     this.queue.add(delivery(entry));
                     this.audit("QUEUED", entry.id(), "recipient=" + entry.nickname() + " amount=" + entry.amount() + " durable reservation");
                     this.sendBuyerMessage(chat.id, "Данные приняты. Зайдите на Анархию-" + this.activeAnarchy + " под ником " + entry.nickname()
                        + ". Перевод будет через /pay, клан не нужен. Дождитесь подтверждения выдачи.");
                  } else this.audit("DUPLICATE_BLOCKED", entry.id(), "order is already recorded; no second payment");
                  chat.phase = Phase.DELIVERY;
               } else if (no) {
                  chat.phase = Phase.NICKNAME;
                  this.sendBuyerMessage(chat.id, "Пришлите правильный игровой ник одним сообщением.");
               }
            }
         }
      }
   }


   private List<Conversation> fetchConversations() throws Exception {
      JsonObject bookmarks = new JsonObject();
      bookmarks.addProperty("type", "chat_bookmarks");
      bookmarks.addProperty("id", this.userId);
      bookmarks.addProperty("tag", this.conversationTag);
      bookmarks.addProperty("data", false);
      JsonArray objects = new JsonArray();
      objects.add(bookmarks);
      List<Conversation> result = new ArrayList<>();
      for (JsonElement element : this.runner(objects.toString(), "false").getAsJsonArray("objects")) {
         JsonObject object = element.getAsJsonObject();
         if (!"chat_bookmarks".equalsIgnoreCase(object.get("type").getAsString())) {
            continue;
         }
         this.conversationTag = object.get("tag").getAsString();
         for (String contact : splitByClass(object.getAsJsonObject("data").get("html").getAsString(), "contact-item")) {
            Conversation chat = new Conversation();
            chat.id = htmlAttribute(contact, "data-id");
            String messageId = htmlAttribute(contact, "data-node-msg");
            chat.latestMessageId = messageId.isEmpty() ? 0L : Long.parseLong(messageId);
            chat.buyerLogin = textByClass(contact, "media-user-name");
            if (!chat.id.isEmpty() && !chat.buyerLogin.isEmpty()) {
               result.add(chat);
            }
         }
      }
      return result;
   }


   private void sendBuyerMessage(String conversationId, String text) {
      if (conversationId == null || !conversationId.matches("[a-zA-Z0-9_-]{1,100}")) return;
      if (this.notices.size() >= 128) { this.fault("Очередь сообщений заполнена; платежи остановлены"); return; }
      if (this.notices.stream().noneMatch(notice -> notice.conversation.equals(conversationId) && notice.text.equals(text)))
         this.notices.add(new Notice(conversationId, text));
   }

   private boolean sendBuyerMessageNow(String conversationId, String text) {
      try {
         JsonObject data = new JsonObject(); data.addProperty("node", conversationId); data.addProperty("last_message", -1); data.addProperty("content", text);
         JsonObject request = new JsonObject(); request.addProperty("action", "chat_message"); request.add("data", data);
         boolean sent = succeeded(this.runnerRaw(chatNodeRequest(conversationId), request.toString()));
         this.audit(sent ? "MESSAGE_SENT" : "MESSAGE_FAILED", "-", "conversation=" + conversationId + " response=" + sent);
         return sent;
      } catch (Exception failure) {
         if (this.activeWorker()) this.audit("MESSAGE_FAILED", "-", "conversation=" + conversationId + " type=" + failure.getClass().getSimpleName());
         return false;
      }
   }

   private void flushNotices() {
      Notice notice = this.notices.peek();
      if (notice == null || notice.nextAttemptAt > System.currentTimeMillis() || !this.activeWorker()) return;
      if (this.sendBuyerMessageNow(notice.conversation, notice.text)) this.notices.poll();
      else {
         notice.attempts++;
         notice.nextAttemptAt = System.currentTimeMillis() + Math.min(60_000L, 1000L << Math.min(6, notice.attempts));
         this.audit("MESSAGE_RETRY", "-", "conversation=" + notice.conversation + " attempt=" + notice.attempts);
         if (notice.attempts >= 5) this.fault("Пять ошибок отправки покупателю; платежи остановлены до ручной проверки");
      }
   }

   private void notifyCompleted() throws IOException {
      if (!this.activeWorker()) return;
      for (var entry : this.ledger().entries()) {
         if (entry.stage() != Stage.COMPLETED || entry.notified() || !entry.belongsTo(this.boundAccount, this.boundServer) || !entry.seller().equals(this.userId)) continue;
         if (this.sendBuyerMessageNow(entry.conversation(), "✅ Сервер подтвердил перевод $" + entry.amount() + " игроку " + entry.nickname()
            + ". Проверьте баланс и подтвердите заказ на FunPay: " + FUNPAY + "/orders/" + entry.id() + "/")) {
            this.ledger().markNotified(entry.id()); this.audit("BUYER_NOTIFIED", entry.id(), "completion notification persisted");
         }
         return; // bounded work per poll; durable completion notification retries after restart
      }
   }


   private JsonObject runner(String objects, String request) throws Exception {
      return JsonParser.parseString(this.runnerRaw(objects, request).body()).getAsJsonObject();
   }

   private HttpResponse<String> runnerRaw(String objects, String request) throws Exception {
      String body = "objects=" + encode(objects) + "&request=" + encode(request) + "&csrf_token=" + encode(this.csrfToken == null ? "" : this.csrfToken);
      HttpResponse<String> response = this.request(this.ajax(FUNPAY + "/runner/").header("content-type", "application/x-www-form-urlencoded; charset=UTF-8")
         .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build());
      this.captureCookies(response);
      return response;
   }

   private HttpRequest.Builder ajax(String url) {
      return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5))
         .header("cookie", this.cookieHeader()).header("accept", "*/*").header("x-requested-with", "XMLHttpRequest");
   }

   private String cookieHeader() {
      StringBuilder header = new StringBuilder("golden_key=").append(this.activeKey);
      this.cookies.forEach((name, value) -> header.append("; ").append(name).append('=').append(value));
      return header.toString();
   }

   private void captureCookies(HttpResponse<String> response) {
      for (String value : response.headers().allValues("set-cookie")) {
         String pair = value.split(";", 2)[0].trim();
         int eq = pair.indexOf('=');
         if (eq > 0 && !pair.startsWith("golden_key=")) {
            this.cookies.put(pair.substring(0, eq), pair.substring(eq + 1));
         }
      }
   }


   private boolean matchesUnitPrice(double unitPrice) {
      if (this.activePrice.isBlank()) return true;
      try {
         double configured = Double.parseDouble(this.activePrice.replace(',', '.').trim());
         return Double.isFinite(configured) && configured > 0D && Math.abs(unitPrice-configured) <= configured * 0.25D;
      } catch (NumberFormatException invalid) { return false; }
   }

   private Order findOrder(Conversation chat) {
      List<Order> current = this.orders;
      if (current == null || chat.orderId == null) return null;
      return current.stream().filter(order -> order.id().equals(chat.orderId) && order.buyerLogin().equalsIgnoreCase(chat.buyerLogin)).findFirst().orElse(null);
   }


   private static String chatNodeRequest(String conversationId) {
      JsonObject data = new JsonObject();
      data.addProperty("node", conversationId);
      data.addProperty("last_message", -1);
      data.addProperty("content", "");
      JsonObject node = new JsonObject();
      node.addProperty("type", "chat_node");
      node.addProperty("id", conversationId);
      node.addProperty("tag", "00000000");
      node.add("data", data);
      JsonArray objects = new JsonArray();
      objects.add(node);
      return objects.toString();
   }

   private static boolean succeeded(HttpResponse<String> response) {
      if (response.statusCode() != 200) {
         return false;
      }
      try {
         JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
         if (json.has("error") && !json.get("error").isJsonNull()) {
            return false;
         }
         if (json.has("response") && json.get("response").isJsonObject()) {
            JsonObject inner = json.getAsJsonObject("response");
            return !inner.has("error") || inner.get("error").isJsonNull();
         }
         return true;
      } catch (Exception invalid) {
         return false;
      }
   }

   private static Pattern classPattern(String className) {
      return Pattern.compile("class=\"[^\"]*(?<![-\\w])" + className + "(?![-\\w])[^\"]*\"");
   }

   /** Первый непустой текст внутри элемента с этим CSS-классом. */
   private static String textByClass(String html, String className) {
      Matcher matcher = classPattern(className).matcher(html);
      if (!matcher.find()) {
         return "";
      }
      int tagEnd = html.indexOf('>', matcher.end());
      while (tagEnd != -1) {
         int nextTag = html.indexOf('<', tagEnd + 1);
         String text = decodeEntities(nextTag == -1 ? html.substring(tagEnd + 1) : html.substring(tagEnd + 1, nextTag)).trim();
         if (!text.isEmpty()) {
            return text;
         }
         if (nextTag == -1) {
            return "";
         }
         tagEnd = html.indexOf('>', nextTag);
      }
      return "";
   }

   private static List<String> splitByClass(String html, String className) {
      List<String> sections = new ArrayList<>();
      Matcher matcher = classPattern(className).matcher(html);
      int start = -1;
      while (matcher.find()) {
         if (start != -1) {
            sections.add(html.substring(start, matcher.start()));
         }
         start = Math.max(html.lastIndexOf('<', matcher.start()), 0);
      }
      if (start != -1) {
         sections.add(html.substring(start));
      }
      return sections;
   }

   private static String htmlAttribute(String html, String attribute) {
      Matcher matcher = Pattern.compile(attribute + "=\"([^\"]*)\"").matcher(html);
      return matcher.find() ? matcher.group(1) : "";
   }

   private static String decodeEntities(String html) {
      return html.replace("&quot;", "\"").replace("&#039;", "'").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">")
         .replace("&nbsp;", " ").replace(" ", " ").replace("&amp;", "&");
   }

   private static String encode(String value) {
      return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
   }

   private static String stripHash(String orderId) {
      String value = orderId.strip();
      return value.startsWith("#") ? value.substring(1) : value;
   }

   private record Order(String id, String buyerLogin, int millions) {
   }

   private static final class Conversation {
      private String id;
      private String buyerLogin;
      private String nickname;
      private long latestMessageId;
      private Phase phase;
      private String orderId;
   }


   private static final class Delivery {
      private String nickname;
      private String conversationId;
      private String orderId;
      private final long createdAt = System.currentTimeMillis();
   }

   private static final class Notice {
      final String conversation, text;
      int attempts;
      long nextAttemptAt;
      Notice(String conversation, String text) { this.conversation = conversation; this.text = text; }
   }


   private enum Phase {
      NICKNAME,
      CONFIRM,
      DELIVERY,
      MANUAL
   }
}
