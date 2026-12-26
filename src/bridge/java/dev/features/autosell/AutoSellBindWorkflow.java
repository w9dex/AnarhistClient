package dev.features.autosell;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import dev.game.ChatUtil;
import net.minecraft.world.item.ItemStack;

/** One bind, one inventory snapshot. Never enters the continuous sell/AFK/anarchy/sellgui workflow. */
public final class AutoSellBindWorkflow {
   private enum Phase { NEXT, SEARCH, REFRESH, SETTLE, HAND, RESULT, DONE }
   private record Request(int slot,ItemStack stack,String key) {}
   private static final long RESPONSE_TIMEOUT=3000;
   /** Сколько ждём, пока предмет действительно окажется в руке после перекладки. */
   private static final long HAND_CONFIRM_TIMEOUT=2500;
   /** После перекладки/смены слота ждём, пока сервер её обработает (пинг 200+ мс), и только потом /ah sell. */
   private static final long HAND_SERVER_SETTLE=400;
   /** Search is read-only, so an unanswered /ah search is re-sent like the continuous mode does. */
   private static final long SEARCH_RETRY=1200, SEARCH_TIMEOUT=4500;
   private static final int SEARCH_ATTEMPTS=3;
   /** Quiet time after the last container packet before the page is read. */
   private static final long CONTENT_QUIET=150, REFRESH_QUIET=300;
   /** After closing the auction the server may still reopen it (late refresh answer at high ping). */
   private static final long SETTLE_TIME=450;
   private static final int MAX_ECHO_CLOSES=6;
   private static final Pattern LORE_PRICE=Pattern.compile("(?iu)цен[аa]\\s*:\\s*\\$?\\s*([0-9][0-9.,\\u00a0\\u202f ]*)");
   /** Components that change what an item is worth besides enchantments; lore, custom data, damage and repair cost are ignored. */
   private static final List<DataComponentType<?>> VALUE_COMPONENTS=List.of(
      DataComponents.STORED_ENCHANTMENTS,DataComponents.POTION_CONTENTS,
      DataComponents.TRIM,DataComponents.FIREWORKS,DataComponents.CONTAINER);
   /** Match quality: exact, same enchantments with other levels, same item regardless of enchantments. */
   private static final int NO_MATCH=0,EXACT=1,SAME_ENCHANT_TYPES=2,ANY_ENCHANTS=3;
   private final Minecraft mc=Minecraft.getInstance();
   private final AutoSell module;
   private final LocalPlayer player;
   private final Object world;
   private final int originalHand;
   private final List<Request> queue=new ArrayList<>();
   /**
    * Минимальная цена лота за штуку, прочитанная с аукциона, живёт минуту. Проход «По бинду» сам выключает
    * модуль, поэтому память не привязана к включению: она у каждого игрока (бота) своя и сбрасывается
    * при смене мира или анархии. Надбавка/скидка применяется заново, так что смена настроек учитывается сразу.
    */
   private record RememberedPrice(ItemStack stack,boolean classified,Object world,long lowest,long at) {}
   private static final long PRICE_MEMORY=60_000;
   private static final Map<LocalPlayer,Map<String,List<RememberedPrice>>> PRICE_MEMORY_BY_PLAYER=new java.util.WeakHashMap<>();
   // Written from the network thread, read on the client thread.
   private final Map<Integer,Long> revisions=new ConcurrentHashMap<>();
   private final BindSalePolicy confirmation=new BindSalePolicy();
   private Phase phase=Phase.NEXT;
   private Request current;
   private AbstractContainerMenu beforeSearch;
   private int index,auctionId=-1,heldSlot=-1,swapSource=-1,readyTick,completed,searchAttempts,echoCloses;
   private ItemStack displaced=ItemStack.EMPTY;
   private ItemStack refreshIcon=ItemStack.EMPTY;
   private long startedAt,lastSearchAt,refreshRevision,unitPrice,totalPrice,handReadyAt;
   /** Сервер ответил «нельзя продать Воздух» — один повтор после паузы уже был. */
   private boolean airRetried;
   /** Небольшие случайные паузы между шагами и покачивание головой (тесты выключают). */
   static boolean HUMAN_PACING=true;
   static final boolean DEBUG=false;
   private long nextStepAt,settleExtra;
   private float swayYaw,swayPitch,swayTargetYaw,swayTargetPitch,swayCarryYaw,swayCarryPitch;
   private int swayTick=Integer.MIN_VALUE,swayNextTick=Integer.MIN_VALUE;
   private boolean ownedAuction;
   private String auctionTitle;
   private volatile long lastContentAt;

   public AutoSellBindWorkflow(AutoSell module,String scope,int handSlot) {
      this.module=module; this.player=mc.player; this.world=mc.level; this.originalHand=handSlot;
      if(player==null) {phase=Phase.DONE;return;}
      nextStepAt=now()+humanPause(150,400);
      for(int slot=0;slot<36;slot++) if(Rules.allows(scope,handSlot,slot)) {
         ItemStack stack=player.getInventory().getItem(slot);
         if(stack.isEmpty()) continue;
         var classified=AutoSellItemClassifier.classify(stack);
         String key=classified!=null?classified.itemKey:searchName(stack);
         if(module.isFixedPriceMode() && module.getFixedSellUnitPrice(key)<=0) continue;
         queue.add(new Request(slot,stack.copy(),key));
      }
   }

   /** A renamed item is searched by its own name: a search by base type may not show it on the first page. */
   private static String searchName(ItemStack stack) {
      String alias=Rules.auctionSearchAlias(stack);
      if(alias!=null && !searchQuery(alias).isEmpty()) return alias;
      if(stack.get(DataComponents.CUSTOM_NAME)!=null) {
         String name=searchQuery(stack.getHoverName().getString());
         if(!name.isEmpty()) return name;
      }
      return stack.getItemName().getString();
   }

   /**
    * Сервер отклоняет /ah search со спецсимволами («В команде есть запрещённые символы»):
    * убираем цветовые коды, префиксы вида [★] и всё, кроме букв, цифр, пробела и дефиса.
    */
   static String searchQuery(String name) {
      String text=name.replaceAll("§.","").replaceAll("\\[[^\\]]*\\]"," ");
      StringBuilder clean=new StringBuilder(text.length());
      for(int i=0;i<text.length();i++) {
         char c=text.charAt(i);
         clean.append(Character.isLetterOrDigit(c) || c=='-' ? c : ' ');
      }
      return clean.toString().trim().replaceAll("\\s+"," ");
   }

   private boolean contextValid() {return mc.player==player && player!=null && mc.level==world && player.isAlive();}
   private static boolean same(ItemStack a,ItemStack b) {
      return a.getCount()==b.getCount() && ItemStack.isSameItemSameComponents(a,b);
   }
   private long now() {return System.nanoTime()/1_000_000;}
   private void enter(Phase phase) {this.phase=phase;this.startedAt=now();}

   public void onPacket(Packet<?> packet) {
      int container=-1;
      if(packet instanceof ClientboundContainerSetContentPacket content) container=content.containerId();
      else if(packet instanceof ClientboundContainerSetSlotPacket slot && slot.getSlot()>=0 && slot.getSlot()<54) container=slot.getContainerId();
      if(container>0) {
         revisions.merge(container,1L,Long::sum);
         lastContentAt=now();
      }
   }

   public void tick() {
      if(phase==Phase.DONE) return;
      if(!contextValid()) {finish("контекст игрока изменился");return;}
      swayHead();
      ItemStack carried=player.containerMenu.getCarried();
      if(!carried.isEmpty()) {
         // PICKUP predicts the menu button on the cursor until the server cancels that GUI click.
         // Only tolerate our own exact refresh icon, in our own outstanding refresh operation.
         if(phase==Phase.REFRESH && ownedAuction && player.containerMenu.containerId==auctionId && same(carried,refreshIcon)) {
            if(now()-startedAt>RESPONSE_TIMEOUT) finish("аукцион не синхронизировал курсор после обновления; продажа отменена");
            return;
         }
         finish("сначала освободи предмет на курсоре");return;
      }
      if((phase==Phase.SETTLE || phase==Phase.HAND || phase==Phase.RESULT) && mc.gui.screen()!=null) {
         // A late answer to the refresh click reopens the auction after we closed it. Close it again
         // instead of treating our own auction as a foreign interface.
         if(isAuctionEcho()) {
            if(++echoCloses>MAX_ECHO_CLOSES) {finish("аукцион повторно открывается; проход остановлен");return;}
            player.closeContainer();
            if(phase==Phase.SETTLE) startedAt=now();
            else if(phase==Phase.HAND) readyTick=Math.max(readyTick,player.tickCount+(int)(SETTLE_TIME/50));
            return;
         }
         finish("открыт другой интерфейс; проход остановлен");return;
      }
      switch(phase) {
         case NEXT -> {
            if(mc.gui.screen()!=null || player.containerMenu!=player.inventoryMenu) return;
            if(now()<nextStepAt) return;
            current=null;
            auctionTitle=null;echoCloses=0;
            while(index<queue.size()) {
               Request candidate=queue.get(index++);
               if(same(player.getInventory().getItem(candidate.slot()),candidate.stack())) {current=candidate;break;}
            }
            if(current==null) {finish("проход завершён, продано стаков: "+completed);return;}
            Long cached=module.isFixedPriceMode()?null:rememberedUnit(current);
            if(module.isFixedPriceMode()) {
               unitPrice=module.getFixedSellUnitPrice(current.key());
               if(unitPrice<=0) {enter(Phase.NEXT);return;}
               prepareHand();
            } else if(cached!=null) {unitPrice=cached;prepareHand();}
            else {
               beforeSearch=player.containerMenu;
               searchAttempts=1;lastSearchAt=now();
               AutoSell.log("ищу «"+current.key()+"»: /ah search "+searchQuery(current.key()));player.connection.sendCommand("ah search "+searchQuery(current.key()));
               enter(Phase.SEARCH);
            }
         }
         case SEARCH -> {
            if(player.containerMenu instanceof ChestMenu menu && menu!=beforeSearch && mc.gui.screen() instanceof ContainerScreen
                  && revisions.containsKey(menu.containerId) && now()-lastContentAt>=CONTENT_QUIET) {
               auctionId=menu.containerId;ownedAuction=true;
               auctionTitle=mc.gui.screen().getTitle().getString();
               int refresh=findRefresh(menu);
               if(refresh<0) readPrice();
               else {
                  refreshRevision=revisions.getOrDefault(auctionId,0L);
                  refreshIcon=menu.getSlot(refresh).getItem().copy();
                  mc.gameMode.handleContainerInput(auctionId,refresh,0,ContainerInput.PICKUP,player);
                  enter(Phase.REFRESH);
               }
            } else if(now()-startedAt>SEARCH_TIMEOUT) {
               skipPrice("аукцион не открыл результаты поиска «"+current.key()+"»");
            } else if(mc.gui.screen()==null && player.containerMenu==player.inventoryMenu
                  && searchAttempts<SEARCH_ATTEMPTS && now()-lastSearchAt>=SEARCH_RETRY) {
               // The server may drop a command sent right after the previous GUI closed.
               searchAttempts++;lastSearchAt=now();
               player.connection.sendCommand("ah search "+searchQuery(current.key()));
            }
         }
         case REFRESH -> {
            if(player.containerMenu.containerId!=auctionId) {
               // Refresh may replace the whole menu, not just its contents.
               // Заголовок после обновления может отличаться (страница и т. п.) — достаточно кнопки «Обновить».
               if(player.containerMenu instanceof ChestMenu replacement && mc.gui.screen() instanceof ContainerScreen
                     && (auctionTitle.equals(mc.gui.screen().getTitle().getString()) || findRefresh(replacement)>=0)
                     && revisions.containsKey(replacement.containerId)) {
                  auctionId=replacement.containerId;
                  auctionTitle=mc.gui.screen().getTitle().getString();
                  refreshRevision=0;
               } else if(now()-startedAt>RESPONSE_TIMEOUT) {
                  if(mc.gui.screen()==null) {skipPrice("аукцион закрылся после обновления");return;}
                  finish("вместо аукциона открылось другое окно; проход остановлен");return;
               }
               else return;
            }
            // The server first echoes the clicked slot back; wait until the page stays quiet.
            if(revisions.getOrDefault(auctionId,0L)>refreshRevision && now()-lastContentAt>=REFRESH_QUIET) readPrice();
            else if(now()-startedAt>RESPONSE_TIMEOUT) readPrice(); // the search itself is already a fresh snapshot
         }
         case SETTLE -> {
            if(now()-startedAt>=SETTLE_TIME+settleExtra) prepareHand();
         }
         case HAND -> {
            if(player.tickCount<readyTick || now()<handReadyAt) return;
            // После перекладки из инвентаря сервер может подтвердить её не сразу — ждём, а не сдаёмся.
            if(!handUnchanged()) {
               if(now()-startedAt<HAND_CONFIRM_TIMEOUT) return;
               finish("предмет не оказался в руке, продажа отменена");return;
            }
            String command="ah sell "+totalPrice;
            confirmation.begin(command);
            AutoSell.say(""+current.stack().getHoverName().getString()+" ×"+current.stack().getCount()
               +" — "+totalPrice+" (за штуку: "+unitPrice+")");
            AutoSell.log("выставляю «"+current.key()+"» за "+totalPrice+": /"+command);player.connection.sendCommand(command);
            enter(Phase.RESULT);
         }
         case RESULT -> {
            ItemStack hand=player.getInventory().getItem(heldSlot);
            if(hand.isEmpty() || ItemStack.isSameItemSameComponents(hand,current.stack()) && hand.getCount()<current.stack().getCount()) {
               completed++;confirmation.clear();restoreHand();enter(Phase.NEXT);
               nextStepAt=now()+humanPause(350,900);
            } else if(!handUnchanged()) finish("предмет в руке изменился; проход остановлен");
            else if(now()-startedAt>RESPONSE_TIMEOUT) finish("сервер не подтвердил продажу; автоматического повтора нет");
         }
         default -> { }
      }
   }

   /** Our own auction page coming back: same title, or a chest GUI with the auction refresh button. */
   private boolean isAuctionEcho() {
      if(!(mc.gui.screen() instanceof ContainerScreen) || !(player.containerMenu instanceof ChestMenu menu)) return false;
      return auctionTitle!=null && auctionTitle.equals(mc.gui.screen().getTitle().getString()) || findRefresh(menu)>=0;
   }

   private int findRefresh(ChestMenu menu) {
      int size=menu.getRowCount()*9;
      for(int slot=Math.max(0,size-9);slot<size;slot++) {
         ItemStack stack=menu.getSlot(slot).getItem();
         String name=stack.getHoverName().getString().toLowerCase(Locale.ROOT);
         if(!stack.isEmpty() && (name.contains("обнов") || name.contains("refresh"))) return slot;
      }
      return -1; // Opening a fresh search is already a new price snapshot; never click an arbitrary item.
   }

   private static java.util.Set<?> enchantTypes(ItemStack stack) {
      var enchantments=stack.get(DataComponents.ENCHANTMENTS);
      return enchantments==null?java.util.Set.of():enchantments.keySet();
   }

   /** Enchantments weigh less: other levels, then no enchantment check at all, are accepted as fallbacks. */
   private int matchTier(ItemStack offered,ItemStack requested) {
      var wanted=AutoSellItemClassifier.classify(requested);
      if(wanted!=null) {
         var classified=AutoSellItemClassifier.classify(offered);
         return classified!=null && current.key().equals(classified.itemKey)?EXACT:NO_MATCH;
      }
      if(!Objects.equals(offered.getItem(),requested.getItem())) return NO_MATCH;
      for(DataComponentType<?> type:VALUE_COMPONENTS)
         if(!Objects.equals(offered.get(type),requested.get(type))) return NO_MATCH;
      boolean sameName=offered.getHoverName().getString().equals(requested.getHoverName().getString());
      if(sameName && Objects.equals(offered.get(DataComponents.ENCHANTMENTS),requested.get(DataComponents.ENCHANTMENTS))) return EXACT;
      if(enchantTypes(offered).equals(enchantTypes(requested))) return SAME_ENCHANT_TYPES;
      return ANY_ENCHANTS;
   }

   private void readPrice() {
      if(!(player.containerMenu instanceof ChestMenu menu) || menu.containerId!=auctionId) {skipPrice("окно аукциона закрылось до чтения цены");return;}
      long[] lowestByTier={Long.MAX_VALUE,Long.MAX_VALUE,Long.MAX_VALUE,Long.MAX_VALUE};
      int listings=0,matched=0;
      int size=menu.getRowCount()*9,lots=Math.max(0,size-9); // the last row holds navigation buttons
      for(int slot=0;slot<lots;slot++) {
         ItemStack stack=menu.getSlot(slot).getItem();
         if(stack.isEmpty()) continue;
         listings++;
         int tier=matchTier(stack,current.stack());
         if(tier==NO_MATCH) continue;
         matched++;
         long price=listingPrice(stack);
         if(price>0 && price!=Long.MAX_VALUE) {
            long unit=price/Math.max(1,stack.getCount());
            if(unit>0) lowestByTier[tier]=Math.min(lowestByTier[tier],unit);
         }
      }
      long lowest=Long.MAX_VALUE;
      int usedTier=NO_MATCH;
      for(int tier=EXACT;tier<=ANY_ENCHANTS;tier++) if(lowestByTier[tier]!=Long.MAX_VALUE) {lowest=lowestByTier[tier];usedTier=tier;break;}
      AutoSell.log("bind '"+current.key()+"' lots="+listings+" matched="+matched+" tier="+usedTier+" lowest="+lowest);
      if(usedTier==SAME_ENCHANT_TYPES) AutoSell.say("точного лота нет — беру цену с теми же чарами других уровней.");
      else if(usedTier==ANY_ENCHANTS) AutoSell.say("лотов с такими же чарами нет — беру цену того же предмета без учёта чар.");
      if(lowest==Long.MAX_VALUE) {
         skipPrice(matched==0?"на аукционе нет такого же предмета («"+current.key()+"», лотов на странице: "+listings+")"
            :"не удалось прочитать цену лотов «"+current.key()+"»");
         return;
      }
      unitPrice=adjusted(lowest);
      if(unitPrice<=0) {skipPrice("неверная настройка надбавки/скидки");return;}
      remember(current,lowest);
      closeAuction();enter(Phase.SETTLE);
      settleExtra=humanPause(0,250);
   }

   private long adjusted(long lowest) {
      boolean percentage=module.adjustmentMode.is("Percent");
      return BindSalePolicy.adjustedUnit(lowest,module.isHigherAutoPriceMode(),percentage,
         percentage?module.percentageAdjustment.get():module.amountAdjustment.get());
   }

   private void remember(Request request,long lowest) {
      boolean classified=AutoSellItemClassifier.classify(request.stack())!=null;
      synchronized(PRICE_MEMORY_BY_PLAYER) {
         List<RememberedPrice> entries=PRICE_MEMORY_BY_PLAYER.computeIfAbsent(player,ignored->new HashMap<>())
            .computeIfAbsent(request.key(),ignored->new ArrayList<>());
         entries.removeIf(entry->classified || ItemStack.isSameItemSameComponents(entry.stack(),request.stack()));
         entries.add(new RememberedPrice(request.stack().copy(),classified,world,lowest,now()));
      }
   }

   /** Цена из памяти (не старше минуты, тот же мир и тот же предмет) или null — тогда идём в /ah search. */
   private Long rememberedUnit(Request request) {
      long lowest=-1,at=0;
      synchronized(PRICE_MEMORY_BY_PLAYER) {
         Map<String,List<RememberedPrice>> byKey=PRICE_MEMORY_BY_PLAYER.get(player);
         List<RememberedPrice> entries=byKey==null?null:byKey.get(request.key());
         if(entries==null) return null;
         long now=now();
         entries.removeIf(entry->entry.world()!=world || now-entry.at()>PRICE_MEMORY);
         for(RememberedPrice entry:entries) {
            if(entry.classified() || ItemStack.isSameItemSameComponents(entry.stack(),request.stack())) {lowest=entry.lowest();at=entry.at();break;}
         }
      }
      if(lowest<=0) return null;
      long unit=adjusted(lowest);
      if(unit<=0) return null;
      AutoSell.log("bind '"+request.key()+"' price from memory lowest="+lowest+" age="+(now()-at)+"ms");
      return unit;
   }

   private void skipPrice(String reason) {
      closeAuction();
      AutoSell.say(""+reason+"; продажа пропущена.");
      enter(Phase.NEXT);
   }

   static long listingPrice(ItemStack stack) {
      long parsed=Rules.parseAuctionPrice(Rules.componentsText(stack));
      if(parsed>0 && parsed!=Long.MAX_VALUE) return parsed;
      var lore=stack.get(DataComponents.LORE);
      if(lore!=null) for(var line:lore.lines()) {
         String text=line.getString().replaceAll("(?i)§[0-9a-fk-orx]", "");
         Matcher match=LORE_PRICE.matcher(text);
         if(match.find()) try {
            String digits=match.group(1).replaceAll("[^0-9]", "");
            return digits.isEmpty()?0:Long.parseLong(digits);
         } catch(NumberFormatException invalid) { return 0; }
      }
      return 0;
   }

   private void prepareHand() {
      if(mc.gameMode==null || player.containerMenu!=player.inventoryMenu || !player.containerMenu.getCarried().isEmpty()
            || !same(player.getInventory().getItem(current.slot()),current.stack())) {
         finish("инвентарь изменился, продажа отменена");return;
      }
      totalPrice=BindSalePolicy.listingPrice(unitPrice,current.stack().getCount());
      if(totalPrice<=0) {finish("некорректная цена");return;}
      heldSlot=current.slot()<9?current.slot():originalHand;
      if(current.slot()>=9) {
         swapSource=current.slot();displaced=player.getInventory().getItem(heldSlot).copy();
         mc.gameMode.handleContainerInput(player.inventoryMenu.containerId,swapSource,heldSlot,ContainerInput.SWAP,player);
      }
      this.selectSlot(heldSlot);
      airRetried=false;
      readyTick=player.tickCount+1;enter(Phase.HAND);
      handReadyAt=now()+HAND_SERVER_SETTLE+humanPause(0,300);
   }

   /** Случайная пауза min..max мс (чаще середина), 0 если паузы выключены. */
   private static long humanPause(long min,long max) {
      if(!HUMAN_PACING) return 0;
      var random=java.util.concurrent.ThreadLocalRandom.current();
      return min+Math.round((random.nextDouble()+random.nextDouble())/2*(max-min));
   }

   /**
    * Лёгкое покачивание головой, пока нет открытого окна: до ±4° по сторонам и ±3° по высоте,
    * новая цель раз в 0,7–1,7 с. Двигаем на разницу, так что своя мышь продолжает работать;
    * шаг кратен чувствительности мыши, как у настоящего поворота.
    */
   private void swayHead() {
      if(!HUMAN_PACING || mc.gui.screen()!=null || player.tickCount==swayTick) return;
      swayTick=player.tickCount;
      var random=java.util.concurrent.ThreadLocalRandom.current();
      if(swayNextTick==Integer.MIN_VALUE || swayTick>=swayNextTick || swayTick<swayNextTick-200) {
         swayTargetYaw=(random.nextFloat()*2F-1F)*4F;
         swayTargetPitch=(random.nextFloat()*2F-1F)*3F;
         swayNextTick=swayTick+14+random.nextInt(21);
      }
      float stepYaw=(swayTargetYaw-swayYaw)*.15F+swayCarryYaw;
      float stepPitch=(swayTargetPitch-swayPitch)*.15F+swayCarryPitch;
      double sensitivity=mc.options.sensitivity().get()*0.6+0.2;
      float grid=(float)(sensitivity*sensitivity*sensitivity*8.0*0.15);
      float appliedYaw=grid>0?Math.round(stepYaw/grid)*grid:stepYaw;
      float appliedPitch=grid>0?Math.round(stepPitch/grid)*grid:stepPitch;
      swayCarryYaw=stepYaw-appliedYaw;swayCarryPitch=stepPitch-appliedPitch;
      swayYaw+=appliedYaw;swayPitch+=appliedPitch;
      if(appliedYaw!=0) player.setYRot(player.getYRot()+appliedYaw);
      if(appliedPitch!=0) player.setXRot(Math.max(-90F,Math.min(90F,player.getXRot()+appliedPitch)));
   }

   /**
    * Слот выбирается на клиенте и сразу отправляется серверу тем же путём, что и в Minecraft
    * (gameMode помнит отправленный слот). У ботов в фоне gameMode.tick() не вызывается, поэтому
    * отправляем сами, но ровно один пакет: ручной пакет плюс ванильный давали «слот дважды» для античита.
    */
   private void selectSlot(int slot) {
      if(slot<0 || slot>=9) return;
      player.getInventory().setSelectedSlot(slot);
   }

   private boolean handUnchanged() {
      return contextValid() && current!=null && player.containerMenu==player.inventoryMenu
         && player.getInventory().getSelectedSlot()==heldSlot && same(player.getMainHandItem(),current.stack());
   }

   public void onSystemChat(String message) {
      // Сервер ещё не увидел предмет в руке: один раз ждём и продаём заново, а не идём дальше.
      if(phase==Phase.RESULT && message!=null) {
         String lower=message.toLowerCase(Locale.ROOT);
         if(lower.contains("продать") && lower.contains("воздух")) {
            if(airRetried || !handUnchanged()) {finish("сервер не видит предмет в руке; проход остановлен");return;}
            airRetried=true;
            confirmation.clear();
            AutoSell.say("сервер ещё не видит предмет в руке — повторю продажу.");
            this.selectSlot(heldSlot);
            enter(Phase.HAND);
            handReadyAt=now()+HAND_SERVER_SETTLE*2;
            return;
         }
      }
      if(phase!=Phase.RESULT || !handUnchanged()) return;
      String repeat=confirmation.confirmation(message);
      if(repeat!=null) {
         AutoSell.say("подтверждаю продажу повтором той же команды.");
         player.connection.sendCommand(repeat);startedAt=now();
      }
   }

   private void closeAuction() {
      if(ownedAuction && contextValid() && player.containerMenu.containerId==auctionId) player.closeContainer();
      ownedAuction=false;
   }

   private void restoreHand() {
      if(!contextValid() || player.containerMenu!=player.inventoryMenu || !player.containerMenu.getCarried().isEmpty()) return;
      if(swapSource>=0 && same(player.getInventory().getItem(swapSource),displaced)) {
         ItemStack held=player.getInventory().getItem(heldSlot);
         if(held.isEmpty() || current!=null && ItemStack.isSameItemSameComponents(held,current.stack()))
            mc.gameMode.handleContainerInput(player.inventoryMenu.containerId,swapSource,heldSlot,ContainerInput.SWAP,player);
      }
      if(player.getInventory().getSelectedSlot()==heldSlot) this.selectSlot(originalHand);
      swapSource=-1;displaced=ItemStack.EMPTY;heldSlot=-1;
   }

   public void cancel() {
      confirmation.clear();
      // Leave nothing of ours open: also the auction page if it was reopened by a late answer.
      if(phase!=Phase.DONE && contextValid() && (ownedAuction && player.containerMenu.containerId==auctionId || isAuctionEcho()))
         player.closeContainer();
      ownedAuction=false;
      restoreHand();phase=Phase.DONE;
   }
   private void finish(String reason) {
      cancel();AutoSell.say(""+reason);
      module.setEnabled(false);
   }
}
