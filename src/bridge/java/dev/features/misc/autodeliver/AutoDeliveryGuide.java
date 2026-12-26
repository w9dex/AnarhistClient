package dev.features.misc.autodeliver;

import java.util.List;
import java.util.ArrayList;

/** Shared, read-only onboarding. Does not connect to FunPay or start delivery. */
public final class AutoDeliveryGuide {
   private AutoDeliveryGuide() {}

   public static List<String> steps() {
      return List.of(
         "AutoDeliver — выдача игровой валюты по оплаченным заказам FunPay через /pay. Кланы и доставка предметов не используются.",
         "1. В настройках AutoDeliver (Misc) укажи Golden-Key — значение cookie golden_key своего аккаунта FunPay. Это секрет: не отправляй его в чат и на скриншотах.",
         "2. Укажи «Цена за 1кк»: своя цена единицы лота, допуск ±25%. Пустое поле принимает любую цену подходящих заказов на валюту.",
         "3. Настрой «Продавать от (кк)» и «Анархия выдачи» (например an305). Маленькие и отменённые заказы передаются на ручной возврат — неподтверждённый возврат не объявляется успешным.",
         "4. Зайди нужным аккаунтом на сервер с /an и /pay. Нужен баланс для выдачи. При включении модуль привязывается к аккаунту, серверу и текущему соединению; другие аккаунты деньги не отправляют.",
         "5. До включения проверь .autodelivery check. Ключ задаётся только в настройках модуля; эта команда не проверяет авторизацию в сети.",
         "6. Включи AutoDeliver вручную. Он опрашивает FunPay каждые 4 с. Уже оплаченные заказы при первом опросе пропускаются — автоматически обслуживаются только новые обнаруженные заказы.",
         "7. Покупатель присылает ник и подтверждает «Да»/«+», затем заходит на анархию выдачи. Модуль ждёт появления ника в списке игроков.",
         "8. Первый /pay <ник> <сумма> → пауза не менее 1 секунды → один повтор той же команды. Поле текста подтверждения не требуется. Третьего ввода нет.",
         "9. Если до повтора пришёл точный успех или распознанный отказ, повтор отменяется. Нужен сервер с подтверждением вторым /pay: при немедленном переводе и задержке ответа возможна двойная выплата. Сначала проверь протокол вручную.",
         "10. .autodelivery status — очередь и этапы. Журнал: config/ruhtles/autodelivery/orders.json. Подробный лог: config/ruhtles/autodelivery/autodelivery.log. Ключи и cookies не логируются.",
         "При таймауте/перезапуске после отправки — REVIEW, без повторной выплаты. После ручной сверки, с выключенным модулем: .autodelivery resolve <ID> paid|cancelled confirm. Команда только отмечает итог в журнале, не отправляет деньги и не делает возврат.",
         "Не удаляй журнал и не делай параллельные ручные переводы тому же нику/на ту же сумму во время выдачи. До боевого использования нужен контролируемый тест: клиент и реальные платежи здесь не запускались."
      );
   }

   /** Only a presence flag is accepted, never the secret itself. */
   public static List<String> configurationWarnings(boolean keySet, String price, String anarchy) {
      List<String> warnings = new ArrayList<>();
      if (!keySet) warnings.add("Не задан Golden-Key. Настрой его в модуле; ключ в ответы не выводится.");
      if (anarchyNumber(anarchy) < 1) warnings.add("Анархия выдачи должна иметь вид an305 (или /an305), номер — положительное целое.");
      if (price != null && !price.isBlank()) {
         try {
            double number = Double.parseDouble(price.replace(',', '.').trim());
            if (!Double.isFinite(number) || number <= 0) throw new NumberFormatException();
         } catch (NumberFormatException invalid) {
            warnings.add("Цена за 1кк некорректна: запуск запрещён. Укажи положительное число либо оставь поле пустым осознанно.");
         }
      }
      return List.copyOf(warnings);
   }

   public static int anarchyNumber(String value) {
      if (value == null || !value.trim().matches("/?an[1-9][0-9]*")) return -1;
      try { return Integer.parseInt(value.trim().replaceFirst("^/?an", "")); }
      catch (NumberFormatException overflow) { return -1; }
   }
}
