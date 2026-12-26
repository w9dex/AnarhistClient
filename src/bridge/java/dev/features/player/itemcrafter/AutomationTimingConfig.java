package dev.features.player.itemcrafter;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class AutomationTimingConfig {
   private static AutomationTimingConfig instance;
   private SimpleYamlConfig config = SimpleYamlConfig.empty();
   private static final String DEFAULT_YAML_ALIAS = "# ==========================================================================\n#  ItemCrafter — задержки, пороги и цены.\n#  Файл перечитывается на лету: сохранил — подхватилось, перезапуск не нужен.\n#  Удалённый ключ = значение по умолчанию (указано в комментарии).\n#  Все времена в миллисекундах.\n# ==========================================================================\nversion: 1\n\ntimings:\n  buy:\n    search_open: 1000        # пауза перед /ah search\n    page_settle: 2000        # от открытия страницы до клика по лоту, фиксировано\n    between_buys: 750        # между двумя покупками\n    confirm_click: 0         # клик по «Подтверждение покупки», 0 = сразу\n    suspicious_click: 0      # клик по «Подозрительная цена», 0 = сразу\n    refresh_every: 1500      # обновление страницы, когда лотов нет\n    page_flip: 1000          # листание на следующую страницу\n    close_wrong_screen: 500  # закрыть чужое окно\n    zero_money_retry: 750    # повтор при нехватке денег (модуль не выключается)\n\n  sell:\n    after_sold: 950          # после «У Вас купили» — уход в /ah sellgui\n    open_sellgui: 600\n    wait_open_timeout: 5000  # не открылось за это время — сброс захода\n    after_open: 500\n    place: 160               # между выкладкой стаков\n    confirm: 200             # до клика по «Подтвердить»\n\n  storage:\n    open_ah: 1000            # /ah при переполнении хранилища\n    slot46_to_52: 1000       # между кликом по слоту 46 и слоту 52\n    wait_after: 15000        # пауза после перевыставления\n\n  craft:\n    step: 300                # шаг конечного автомата крафта\n    open_table: 1100         # попытка открыть верстак\n    aim: 250                 # доворот камеры на верстак\n\n# Разброс. Для ЛЮБОЙ задержки выше можно добавить ключ <имя>_jitter — тогда пауза\n# станет «значение .. значение+jitter». По умолчанию разброса нет нигде: все действия\n# детерминированы. Пример — вернуть полосу 750..1000 между покупками:\n#   between_buys: 750\n#   between_buys_jitter: 250\n\npaging:\n  max_page_flips: 2          # 2 = дальше 3-й страницы не листаем, сразу обновляем\n  refresh_slot: 49\n  next_page_slot: 50\n  next_page_slot_serverpack: 51\n\nselection:\n  # Лот выбирается строго по НАИМЕНЬШЕЙ цене за единицу (цена / количество).\n  # Лучшая общая цена при расхождении проигрывает удельной — это и есть правило.\n  tie_epsilon: 0.000000001   # допуск, в пределах которого удельные цены считаются равными\n  prefer_small_stacks: true  # при равной удельной цене брать лот поменьше\n  small_stack_max: 4         # «мелкий лот» — это 1..4 шт\n  avoid_overshoot: true      # не брать лот крупнее остатка потребности, если есть меньше\n  name_blacklist:            # пропускать, даже если дешевле\n    - \"★\"\n    - \"TIER WHITE\"\n\nsearch:                      # что отправлять в /ah search\n  gunpowder: \"Порох\"\n  sugar_cane: \"Тростник\"\n  # Ищется «Тростник», а в заголовке страницы стоит «Сахарный тростник» — по нему\n  # модуль и узнаёт, что открылась нужная страница.\n  sugar_cane_title: \"Сахарный тростник\"\n  gold_ingot: \"Золотой слиток\"\n  gold_block: \"Золотой блок\"\n  diamond: \"Алмаз\"\n  apple: \"Яблоко\"\n  wood: \"Дерево\"\n  dynamite: \"Тнт обычный\"\n  redstone: \"Редстоуновая пыль\"\n\nprices:\n  # Потолок закупки за ОДНУ штуку. 0 = взять из ClickGui (там цена за 64 шт).\n  # Заданное здесь перекрывает интерфейс.\n  gunpowder: 0\n  sugar_cane: 0\n  gold_ingot: 0\n  gold_block: 0\n  diamond: 0\n  apple: 0\n  wood: 0\n  dynamite: 0\n  redstone: 0\n\ntargets:\n  # Докупать ровно столько — величины кратны рецепту, чтобы не перекупать.\n  charka_gold_ingot: 72      # 8 блоков * 9 слитков\n  charka_apple: 1\n  goldapple_gold_ingot: 8\n  goldapple_apple: 1\n  tierwhite_dynamite: 8\n  tierwhite_redstone: 9      # 9 пыли = 1 блок\n  firework_gunpowder: 60\n  firework_sugar_cane: 60\n  firework_paper: 60\n  exp_diamond: 1\n  exp_gold_ingot: 1\n  sword_emerald: 2\n\n# ==========================================================================\n#  Человеческий фактор.\n#  Ровные паузы и всегда самый дешёвый лот вычисляются по логам с одного взгляда.\n#  Здесь задаётся, насколько модуль «неидеален»: разброс пауз, вероятность взять\n#  не лучший лот, задумчивость и перекуры.\n#  enabled: false возвращает прежнее детерминированное поведение целиком.\n# ==========================================================================\nhumanization:\n  enabled: true\n\n  # --- тайминги. Пауза = <имя>_ms .. <имя>_ms + <имя>_jitter_ms.\n  #     Убрал <имя>_ms — база берётся из секции timings выше.\n  page_to_click_ms: 1800            # просмотр страницы перед кликом -> 1800..2400\n  page_to_click_jitter_ms: 600\n  page_to_click_lot_extra_ms: 12    # + столько за каждый лот на странице (вменяемо 5..20)\n\n  buy_cooldown_ms: 600              # между покупками на странице -> 600..1100\n  buy_cooldown_jitter_ms: 500\n\n  refresh_delay_ms: 1200            # между обновлениями, когда лотов нет -> 1200..2000\n  refresh_delay_jitter_ms: 800\n\n  suspicious_delay_ms: 300          # реакция на «Подозрительная цена» -> 300..900\n  suspicious_delay_jitter_ms: 600\n\n  sellgui_delay_ms: 800             # перед открытием /ah sellgui -> 800..1800\n  sellgui_delay_jitter_ms: 1000\n\n  confirm_delay_ms: 400             # перед «Подтвердить» в окне продажи -> 400..1200\n  confirm_delay_jitter_ms: 800\n\n  sold_notification_delay_ms: 1500  # реакция на «У Вас купили» -> 1500..6000\n  sold_notification_delay_jitter_ms: 4500\n\n  storage_step_delay_ms: 800        # слот 46 -> слот 52 при переполнении -> 800..1500\n  storage_step_delay_jitter_ms: 700\n\n  storage_clear_delay_ms: 12000     # пауза после перевыставления -> 12000..20000\n  storage_clear_delay_jitter_ms: 8000\n\n  rmb_click_delay_ms: 20-50         # между ПКМ при отделении стака (тик клиента — 50мс)\n\n  # --- задумчивость: пауза «отвлёкся» после нескольких действий подряд\n  thought_pause_every: 5-10         # раз в столько покупок/выставлений бросается монетка\n  thought_pause_chance: 0.18        # с такой вероятностью она выпадает\n  thought_pause_range_ms: 1000-3000\n\n  # --- выбор лота\n  best_select_chance: 0.9           # вероятность взять лучший по цене за штуку\n  top_n_random: 3                   # иначе — случайный из стольких лучших\n  max_price_premium_pct: 18         # но не дороже лучшего больше чем на столько процентов\n  total_price_bias_chance: 0.25     # вероятность клюнуть на минимальную ОБЩУЮ цену\n\n  # --- нехватка денег: не долбиться в стену бесконечно\n  empty_balance_max_attempts: 3-5   # после стольких неудач — перекур\n  empty_balance_cooldown_sec: 30-60\n\n  # --- цена при выставлении\n  round_price_to_nearest: 0         # >0 — округлять цену полного лота до кратного (1000, 5000)\n  always_round_remainder: true      # цену неполного остатка округлять вниз: 92 463 -> 92 000\n  remainder_round_to: 0             # шаг округления остатка; 0 — сам: 1000 от 10к, иначе 100\n\n  # --- поиск\n  search_variant_chance: 0.15       # вероятность взять написание из списка ниже\n  typo_chance: 0.05                 # вероятность опечатки — перестановки соседних букв\n  # Вариант обязан находить ТУ ЖЕ страницу: её заголовок сверяется с каноническим именем\n  # предмета из секции search. Поиск на сервере регистронезависим — регистр менять можно.\n  search_variants:\n    gunpowder:\n      - порох\n      - ПОРОХ\n    sugar_cane:\n      - Сахарный тростник\n      - тростник\n    gold_ingot:\n      - золотой слиток\n      - Золотой Слиток\n    gold_block:\n      - золотой блок\n    diamond:\n      - алмаз\n    apple:\n      - яблоко\n    wood:\n      - дерево\n    dynamite:\n      - ТНТ обычный\n      - тнт обычный\n    redstone:\n      - редстоуновая пыль\n\n# ==========================================================================\n#  Автоселл: базы пауз и ширина их разброса.\n#  Разброс разыгрывается ОДИН РАЗ НА СТАДИЮ и держится, пока она не сменится:\n#  порог опрашивается каждый тик, и свежий бросок срабатывал бы по первому\n#  мелкому выпавшему значению — то есть всегда ровно по базе.\n# ==========================================================================\nautosell:\n  action_extra: 500        # надбавка к каждой паузе действия\n  stage_jitter: 250        # ± к любой стадийной паузе\n  extra: 10-50             # гарантированная надбавка сверх любого разброса\n  timeout_jitter: 250      # 0..X к таймаутам восстановления\n\n  search: 700              # перед /ah search\n  paginate_search: 500     # перед листанием выдачи\n  wait_container: 1000     # ожидание окна аукциона\n  wait_split: 500          # после отделения стака\n  parse_price: 1000        # шаг разбора цен\n  parse_price_refresh: 900 # между обновлениями страницы при разборе\n  armor_scan: 700          # шаг скана брони\n  armor_scan_page: 2000    # между страницами скана брони\n  sword_scan: 700          # шаг скана меча\n  sword_scan_page: 2000    # между страницами скана меча\n  done: 500                # завершение круга\n\n  # Продажа лота: обычно быстро, изредка «задумался».\n  sell_fast: 500\n  sell_fast_jitter: 150    # -> 500..650\n  sell_slow: 650\n  sell_slow_jitter: 250    # -> 650..900\n  slow_chance: 0.2         # с такой вероятностью лот медленный\n\n  # Паузы, которые считаются заново на КАЖДЫЙ вызов, а не на стадию: в одной стадии\n  # их подряд много, и одно замороженное смещение сделало бы их одинаковыми.\n  sellgui_place: 200\n  sellgui_place_jitter: 80\n  sellgui_confirm: 220\n  sellgui_confirm_jitter: 80\n  take_items: 360\n  take_items_jitter: 210\n  take_from_shulker: 375\n  take_from_shulker_jitter: 225\n\n  # Таймауты восстановления «не открылось — заходим заново». Их разброс задан\n  # timeout_jitter выше и базу НЕ поднимает: выход из залипания не должен тормозить.\n  wait: 15000\n  wait_shulker_open: 2500\n  wait_sellgui_open: 5000\n  sellgui_afk: 20000\n\n# ==========================================================================\n#  Автосетап: тот же принцип — база и ширина разброса рядом.\n# ==========================================================================\nautosetup:\n  action_extra: 1000       # надбавка к каждой паузе\n  extra: 10-50             # гарантированная надбавка сверх любого разброса\n  timeout_jitter: 250\n\n  search: 780              # перед /ah search\n  search_jitter: 400\n  # Прогрузка страницы перед разбором. Считается МИМО action_extra (см. pageWait):\n  # с ним «две секунды» превращались в три с половиной, а листание — не действие\n  # руками, столько ждать незачем. Итог с надбавками — примерно 0.5–1.5 с.\n  page_load: 480\n  page_load_jitter: 800\n  page_view_ms: 500-1500   # сколько смотрим на страницу, прежде чем закрыть\n  close_cooldown_ms: 500-1500  # пауза после закрытия окна на сорванном заходе\n  cycle: 20080             # шаг основного цикла\n  cycle_jitter: 4000\n  anchor_wait: 11080       # пауза после смены анархии\n  anchor_wait_jitter: 2000\n  recover_timeout: 10000   # страница не пришла — заходим заново\n\n  # Пачки: сферы, талисманы и броня Крушителя ищутся одним запросом на всю группу.\n  # Страниц за скан — бросок из полосы; кончились раньше, чем выпало, — записываем\n  # то, что собрали.\n  group_pages_min: 9\n  group_pages_max: 15\n\n  extra_page_pct: 25       # шанс досмотреть вторую страницу по одиночному предмету\n  lowercase_pct: 35        # доля запросов /ah search строчными буквами\n";
   private static final long STAGE_SEED_MULTIPLIER = -7046029254386353131L;
   private static final long MIX64_FIRST_MULTIPLIER = -4658895280553007687L;
   private static final long MIX64_SECOND_MULTIPLIER = -7723592293110705685L;
   private static final long LOWER_PARSE_FAILURE = Long.MIN_VALUE;
   private static final long EMPTY_LOWER_SENTINEL = Long.MIN_VALUE;
   private static final long UPPER_PARSE_FAILURE = Long.MIN_VALUE;
   private static final long INVALID_LOWER_SENTINEL = Long.MIN_VALUE;
   private static final long INVALID_UPPER_SENTINEL = Long.MIN_VALUE;
   private static final double DEFAULT_HUMANIZATION_THOUGHT_PAUSE_CHANCE = 0.18;
   private static final long DEFAULT_HUMANIZATION_THOUGHT_PAUSE_EVERY_MIN = 5L;
   private static final long DEFAULT_HUMANIZATION_THOUGHT_PAUSE_EVERY_MAX = 10L;
   private static final long DEFAULT_HUMANIZATION_THOUGHT_PAUSE_RANGE_MS_MIN = 1000L;
   private static final long DEFAULT_HUMANIZATION_THOUGHT_PAUSE_RANGE_MS_MAX = 3000L;
   private static final double DEFAULT_HUMANIZATION_BEST_SELECT_CHANCE = 0.9;
   private static final long DEFAULT_HUMANIZATION_TOP_N_RANDOM = 3L;
   private static final double DEFAULT_HUMANIZATION_MAX_PRICE_PREMIUM_PCT = 18.0;
   private static final double DEFAULT_HUMANIZATION_TOTAL_PRICE_BIAS_CHANCE = 0.25;
   private static final double DEFAULT_HUMANIZATION_IGNORE_SOLD_CHANCE = 0.12;
   private static final long DEFAULT_HUMANIZATION_EMPTY_BALANCE_MAX_ATTEMPTS_MIN = 3L;
   private static final long DEFAULT_HUMANIZATION_EMPTY_BALANCE_MAX_ATTEMPTS_MAX = 5L;
   private static final long DEFAULT_HUMANIZATION_EMPTY_BALANCE_COOLDOWN_SEC_MIN = 30L;
   private static final long DEFAULT_HUMANIZATION_EMPTY_BALANCE_COOLDOWN_SEC_MAX = 60L;
   private static final long MILLIS_PER_SECOND = 1000L;
   private static final double DEFAULT_AUTOSELL_SLOW_CHANCE = 0.2;
   private static final long DEFAULT_AFK_TURN_DEG_MIN = 170L;
   private static final long DEFAULT_AFK_TURN_DEG_MAX = 230L;
   private static final long DEFAULT_AFK_TURN_PITCH_DEG = 15L;
   private static final long DEFAULT_AFK_TURN_MS_MIN = 600L;
   private static final long DEFAULT_AFK_TURN_MS_MAX = 1200L;
   private static final double DEFAULT_HUMANIZATION_SEARCH_VARIANT_CHANCE = 0.15;
   private static final double DEFAULT_HUMANIZATION_TYPO_CHANCE = 0.05;
   private static final long DEFAULT_TIMINGS_BUY_SEARCH_OPEN = 1000L;
   private static final long DEFAULT_TIMINGS_BUY_PAGE_SETTLE = 2000L;
   private static final long DEFAULT_HUMANIZATION_PAGE_TO_CLICK_BASE_MILLIS = 1800L;
   private static final long DEFAULT_HUMANIZATION_PAGE_TO_CLICK_JITTER_MILLIS = 600L;
   private static final long DEFAULT_HUMANIZATION_PAGE_TO_CLICK_LOT_EXTRA_MS = 12L;
   private static final long DEFAULT_TIMINGS_BUY_BETWEEN_BUYS = 750L;
   private static final long DEFAULT_HUMANIZATION_BUY_COOLDOWN_BASE_MILLIS = 600L;
   private static final long DEFAULT_HUMANIZATION_BUY_COOLDOWN_JITTER_MILLIS = 500L;
   private static final long DEFAULT_HUMANIZATION_SUSPICIOUS_DELAY_BASE_MILLIS = 300L;
   private static final long DEFAULT_HUMANIZATION_SUSPICIOUS_DELAY_JITTER_MILLIS = 600L;
   private static final long DEFAULT_TIMINGS_BUY_REFRESH_EVERY = 1500L;
   private static final long DEFAULT_HUMANIZATION_REFRESH_DELAY_BASE_MILLIS = 1200L;
   private static final long DEFAULT_HUMANIZATION_REFRESH_DELAY_JITTER_MILLIS = 800L;
   private static final long DEFAULT_TIMINGS_BUY_PAGE_FLIP = 1000L;
   private static final long DEFAULT_TIMINGS_BUY_CLOSE_WRONG_SCREEN = 500L;
   private static final long DEFAULT_TIMINGS_BUY_ZERO_MONEY_RETRY = 750L;
   private static final long DEFAULT_TIMINGS_SELL_AFTER_SOLD = 950L;
   private static final long DEFAULT_HUMANIZATION_SOLD_NOTIFICATION_DELAY_BASE_MILLIS = 1500L;
   private static final long DEFAULT_HUMANIZATION_SOLD_NOTIFICATION_DELAY_JITTER_MILLIS = 4500L;
   private static final long DEFAULT_TIMINGS_SELL_OPEN_SELLGUI = 600L;
   private static final long DEFAULT_HUMANIZATION_SELLGUI_DELAY_BASE_MILLIS = 800L;
   private static final long DEFAULT_HUMANIZATION_SELLGUI_DELAY_JITTER_MILLIS = 1000L;
   private static final long DEFAULT_TIMINGS_SELL_WAIT_OPEN_TIMEOUT = 5000L;
   private static final long DEFAULT_TIMINGS_SELL_AFTER_OPEN = 500L;
   private static final long DEFAULT_TIMINGS_SELL_PLACE = 160L;
   private static final long DEFAULT_TIMINGS_SELL_CONFIRM = 200L;
   private static final long DEFAULT_HUMANIZATION_CONFIRM_DELAY_BASE_MILLIS = 400L;
   private static final long DEFAULT_HUMANIZATION_CONFIRM_DELAY_JITTER_MILLIS = 800L;
   private static final long DEFAULT_HUMANIZATION_RMB_CLICK_DELAY_MS_MIN = 20L;
   private static final long DEFAULT_HUMANIZATION_RMB_CLICK_DELAY_MS_MAX = 50L;
   private static final long DEFAULT_TIMINGS_STORAGE_OPEN_AH = 1000L;
   private static final long DEFAULT_TIMINGS_STORAGE_SLOT46_TO_52 = 1000L;
   private static final long DEFAULT_HUMANIZATION_STORAGE_STEP_DELAY_BASE_MILLIS = 800L;
   private static final long DEFAULT_HUMANIZATION_STORAGE_STEP_DELAY_JITTER_MILLIS = 700L;
   private static final long DEFAULT_TIMINGS_STORAGE_WAIT_AFTER = 15000L;
   private static final long DEFAULT_HUMANIZATION_STORAGE_CLEAR_DELAY_BASE_MILLIS = 12000L;
   private static final long DEFAULT_HUMANIZATION_STORAGE_CLEAR_DELAY_JITTER_MILLIS = 8000L;
   private static final long DEFAULT_TIMINGS_CRAFT_STEP = 300L;
   private static final long DEFAULT_TIMINGS_CRAFT_OPEN_TABLE = 1100L;
   private static final long DEFAULT_TIMINGS_CRAFT_AIM = 250L;
   private static final long DEFAULT_PAGING_MAX_PAGE_FLIPS = 2L;
   private static final long DEFAULT_PAGING_REFRESH_SLOT = 49L;
   private static final long DEFAULT_PAGING_NEXT_PAGE_SLOT = 50L;
   private static final long DEFAULT_PAGING_NEXT_PAGE_SLOT_SERVERPACK = 51L;
   private static final double DEFAULT_SELECTION_TIE_EPSILON = 1.0E-9;
   private static final long DEFAULT_SELECTION_SMALL_STACK_MAX = 4L;

   public double tieEpsilon() {
      return this.config.doubleValue("selection.tie_epsilon", DEFAULT_SELECTION_TIE_EPSILON);
   }

   public long betweenBuysDelayMillis(Stopwatch stopwatch) {
      return this.humanizedDelayMillis("buy_cooldown", "timings.buy.between_buys", DEFAULT_TIMINGS_BUY_BETWEEN_BUYS, DEFAULT_HUMANIZATION_BUY_COOLDOWN_BASE_MILLIS, DEFAULT_HUMANIZATION_BUY_COOLDOWN_JITTER_MILLIS, stopwatch);
   }

   public double maxPricePremiumPercent() {
      return this.config.doubleValue("humanization.max_price_premium_pct", DEFAULT_HUMANIZATION_MAX_PRICE_PREMIUM_PCT);
   }

   public int smallStackMax() {
      return (int)this.longValue("selection.small_stack_max", DEFAULT_SELECTION_SMALL_STACK_MAX);
   }

   public long sellPlaceDelayMillis(Stopwatch stopwatch) {
      return this.stageDelayMillis("timings.sell.place", DEFAULT_TIMINGS_SELL_PLACE, stopwatch);
   }

   public int nextPageSlot() {
      return (int)this.longValue("paging.next_page_slot", DEFAULT_PAGING_NEXT_PAGE_SLOT);
   }

   public long craftStepDelayMillis() {
      return this.longValue("timings.craft.step", DEFAULT_TIMINGS_CRAFT_STEP);
   }

   public long afkPitchDegrees() {
      return this.longValue("afk.turn_pitch_deg", DEFAULT_AFK_TURN_PITCH_DEG);
   }

   public long closeWrongScreenDelayMillis() {
      return this.longValue("timings.buy.close_wrong_screen", DEFAULT_TIMINGS_BUY_CLOSE_WRONG_SCREEN);
   }

   public long afkTurnMillis() {
      return this.randomRangeValue("afk.turn_ms", DEFAULT_AFK_TURN_MS_MIN, DEFAULT_AFK_TURN_MS_MAX);
   }

   public long emptyBalanceCooldownMillis() {
      return this.randomRangeValue("humanization.empty_balance_cooldown_sec", DEFAULT_HUMANIZATION_EMPTY_BALANCE_COOLDOWN_SEC_MIN, DEFAULT_HUMANIZATION_EMPTY_BALANCE_COOLDOWN_SEC_MAX) * MILLIS_PER_SECOND;
   }

   public boolean humanizationEnabled() {
      return this.config.booleanValue("humanization.enabled", true);
   }

   public double totalPriceBiasChance() {
      return this.config.doubleValue("humanization.total_price_bias_chance", DEFAULT_HUMANIZATION_TOTAL_PRICE_BIAS_CHANCE);
   }

   public double searchVariantChance() {
      return this.config.doubleValue("humanization.search_variant_chance", DEFAULT_HUMANIZATION_SEARCH_VARIANT_CHANCE);
   }

   public boolean alwaysRoundRemainder() {
      return this.config.booleanValue("humanization.always_round_remainder", true);
   }

   public long searchOpenDelayMillis(Stopwatch stopwatch) {
      return this.stageDelayMillis("timings.buy.search_open", DEFAULT_TIMINGS_BUY_SEARCH_OPEN, stopwatch);
   }

   public long pageToClickDelayMillis(Stopwatch stopwatch, int lotCount) {
      long delay = this.humanizedDelayMillis("page_to_click", "timings.buy.page_settle", DEFAULT_TIMINGS_BUY_PAGE_SETTLE, DEFAULT_HUMANIZATION_PAGE_TO_CLICK_BASE_MILLIS, DEFAULT_HUMANIZATION_PAGE_TO_CLICK_JITTER_MILLIS, stopwatch);
      return this.humanizationEnabled() && lotCount > 0
         ? delay + lotCount * this.config.longValue("humanization.page_to_click_lot_extra_ms", DEFAULT_HUMANIZATION_PAGE_TO_CLICK_LOT_EXTRA_MS)
         : delay;
   }

   public int emptyBalanceMaxAttempts() {
      return (int)this.randomRangeValue("humanization.empty_balance_max_attempts", DEFAULT_HUMANIZATION_EMPTY_BALANCE_MAX_ATTEMPTS_MIN, DEFAULT_HUMANIZATION_EMPTY_BALANCE_MAX_ATTEMPTS_MAX);
   }

   public List<String> nameBlacklist() {
      return this.config.stringList("selection.name_blacklist");
   }

   public int refreshSlot() {
      return (int)this.longValue("paging.refresh_slot", DEFAULT_PAGING_REFRESH_SLOT);
   }

   public static AutomationTimingConfig getInstance() {
      if (instance == null) {
         instance = new AutomationTimingConfig();
      }

      return instance;
   }

   public String searchText(String itemKey, String fallback) {
      return this.config.stringValue("search." + itemKey, fallback);
   }

   public long remainderRoundTo() {
      return this.longValue("humanization.remainder_round_to", 0L);
   }

   public boolean avoidOvershoot() {
      return this.config.booleanValue("selection.avoid_overshoot", true);
   }

   public long unitPriceLimit(String itemKey) {
      return this.config.longValue("prices." + itemKey, 0L);
   }

   private static long mix64(long seed) {
      seed = (seed ^ seed >>> 30) * MIX64_FIRST_MULTIPLIER;
      seed = (seed ^ seed >>> 27) * MIX64_SECOND_MULTIPLIER;
      return seed ^ seed >>> 31;
   }

   public long openCraftingTableDelayMillis() {
      return this.longValue("timings.craft.open_table", DEFAULT_TIMINGS_CRAFT_OPEN_TABLE);
   }

   public long rangeValue(String section, String key, long minDefault, long maxDefault) {
      return this.randomRangeValue(section + "." + key, minDefault, maxDefault);
   }

   public long sellOpenTimeoutMillis() {
      return this.longValue("timings.sell.wait_open_timeout", DEFAULT_TIMINGS_SELL_WAIT_OPEN_TIMEOUT);
   }

   public double slowSellChance() {
      return this.config.doubleValue("autosell.slow_chance", DEFAULT_AUTOSELL_SLOW_CHANCE);
   }

   private long humanizedDelayMillis(
      String delayName,
      String timingKey,
      long legacyDefault,
      long humanizedDefault,
      long jitterDefault,
      Stopwatch stopwatch
   ) {
      if (!this.humanizationEnabled()) {
         return this.stageDelayMillis(timingKey, legacyDefault, stopwatch);
      }

      long baseDelay = this.config
         .longValue("humanization." + delayName + "_ms", this.config.longValue(timingKey, humanizedDefault));
      long jitterRange = this.config
         .longValue(timingKey + "_jitter", this.config.longValue("humanization." + delayName + "_jitter_ms", jitterDefault));
      return baseDelay + this.stableJitterMillis(delayName, jitterRange, stopwatch);
   }

   public int targetCount(String targetKey, int fallback) {
      return (int)this.longValue("targets." + targetKey, (long)fallback);
   }

   public long jitterValue(String section, String key, long fallback) {
      return this.longValue(section + "." + key + "_jitter", fallback);
   }

   private long randomRangeValue(String key, long minDefault, long maxDefault) {
      long[] bounds = this.rangeBounds(key, minDefault, maxDefault);
      return bounds[1] <= bounds[0]
         ? bounds[0]
         : ThreadLocalRandom.current().nextLong(bounds[0], bounds[1] + 1L);
   }

   public List<String> searchVariants(String itemKey) {
      return this.config.stringList("humanization.search_variants." + itemKey);
   }

   public long soldNotificationDelayMillis(Stopwatch stopwatch) {
      return this.humanizedDelayMillis("sold_notification_delay", "timings.sell.after_sold", DEFAULT_TIMINGS_SELL_AFTER_SOLD, DEFAULT_HUMANIZATION_SOLD_NOTIFICATION_DELAY_BASE_MILLIS, DEFAULT_HUMANIZATION_SOLD_NOTIFICATION_DELAY_JITTER_MILLIS, stopwatch);
   }

   public int maxPageFlips() {
      return (int)this.longValue("paging.max_page_flips", DEFAULT_PAGING_MAX_PAGE_FLIPS);
   }

   public double thoughtPauseChance() {
      return this.config.doubleValue("humanization.thought_pause_chance", DEFAULT_HUMANIZATION_THOUGHT_PAUSE_CHANCE);
   }

   public long refreshDelayMillis(Stopwatch stopwatch) {
      return this.humanizedDelayMillis("refresh_delay", "timings.buy.refresh_every", DEFAULT_TIMINGS_BUY_REFRESH_EVERY, DEFAULT_HUMANIZATION_REFRESH_DELAY_BASE_MILLIS, DEFAULT_HUMANIZATION_REFRESH_DELAY_JITTER_MILLIS, stopwatch);
   }

   public long openSellGuiDelayMillis(Stopwatch stopwatch) {
      return this.humanizedDelayMillis("sellgui_delay", "timings.sell.open_sellgui", DEFAULT_TIMINGS_SELL_OPEN_SELLGUI, DEFAULT_HUMANIZATION_SELLGUI_DELAY_BASE_MILLIS, DEFAULT_HUMANIZATION_SELLGUI_DELAY_JITTER_MILLIS, stopwatch);
   }

   public long storageClearDelayMillis(Stopwatch stopwatch) {
      return this.humanizedDelayMillis("storage_clear_delay", "timings.storage.wait_after", DEFAULT_TIMINGS_STORAGE_WAIT_AFTER, DEFAULT_HUMANIZATION_STORAGE_CLEAR_DELAY_BASE_MILLIS, DEFAULT_HUMANIZATION_STORAGE_CLEAR_DELAY_JITTER_MILLIS, stopwatch);
   }

   public long rightClickDelayMillis(Stopwatch stopwatch) {
      long[] bounds = this.rangeBounds("humanization.rmb_click_delay_ms", DEFAULT_HUMANIZATION_RMB_CLICK_DELAY_MS_MIN, DEFAULT_HUMANIZATION_RMB_CLICK_DELAY_MS_MAX);
      return !this.humanizationEnabled()
         ? 0L
         : bounds[0] + this.stableJitterMillis("rmb_click", Math.max(0L, bounds[1] - bounds[0]), stopwatch);
   }

   private AutomationTimingConfig() {
      this.config = SimpleYamlConfig.parse("# ==========================================================================\n#  ItemCrafter — задержки, пороги и цены.\n#  Файл перечитывается на лету: сохранил — подхватилось, перезапуск не нужен.\n#  Удалённый ключ = значение по умолчанию (указано в комментарии).\n#  Все времена в миллисекундах.\n# ==========================================================================\nversion: 1\n\ntimings:\n  buy:\n    search_open: 1000        # пауза перед /ah search\n    page_settle: 2000        # от открытия страницы до клика по лоту, фиксировано\n    between_buys: 750        # между двумя покупками\n    confirm_click: 0         # клик по «Подтверждение покупки», 0 = сразу\n    suspicious_click: 0      # клик по «Подозрительная цена», 0 = сразу\n    refresh_every: 1500      # обновление страницы, когда лотов нет\n    page_flip: 1000          # листание на следующую страницу\n    close_wrong_screen: 500  # закрыть чужое окно\n    zero_money_retry: 750    # повтор при нехватке денег (модуль не выключается)\n\n  sell:\n    after_sold: 950          # после «У Вас купили» — уход в /ah sellgui\n    open_sellgui: 600\n    wait_open_timeout: 5000  # не открылось за это время — сброс захода\n    after_open: 500\n    place: 160               # между выкладкой стаков\n    confirm: 200             # до клика по «Подтвердить»\n\n  storage:\n    open_ah: 1000            # /ah при переполнении хранилища\n    slot46_to_52: 1000       # между кликом по слоту 46 и слоту 52\n    wait_after: 15000        # пауза после перевыставления\n\n  craft:\n    step: 300                # шаг конечного автомата крафта\n    open_table: 1100         # попытка открыть верстак\n    aim: 250                 # доворот камеры на верстак\n\n# Разброс. Для ЛЮБОЙ задержки выше можно добавить ключ <имя>_jitter — тогда пауза\n# станет «значение .. значение+jitter». По умолчанию разброса нет нигде: все действия\n# детерминированы. Пример — вернуть полосу 750..1000 между покупками:\n#   between_buys: 750\n#   between_buys_jitter: 250\n\npaging:\n  max_page_flips: 2          # 2 = дальше 3-й страницы не листаем, сразу обновляем\n  refresh_slot: 49\n  next_page_slot: 50\n  next_page_slot_serverpack: 51\n\nselection:\n  # Лот выбирается строго по НАИМЕНЬШЕЙ цене за единицу (цена / количество).\n  # Лучшая общая цена при расхождении проигрывает удельной — это и есть правило.\n  tie_epsilon: 0.000000001   # допуск, в пределах которого удельные цены считаются равными\n  prefer_small_stacks: true  # при равной удельной цене брать лот поменьше\n  small_stack_max: 4         # «мелкий лот» — это 1..4 шт\n  avoid_overshoot: true      # не брать лот крупнее остатка потребности, если есть меньше\n  name_blacklist:            # пропускать, даже если дешевле\n    - \"★\"\n    - \"TIER WHITE\"\n\nsearch:                      # что отправлять в /ah search\n  gunpowder: \"Порох\"\n  sugar_cane: \"Тростник\"\n  # Ищется «Тростник», а в заголовке страницы стоит «Сахарный тростник» — по нему\n  # модуль и узнаёт, что открылась нужная страница.\n  sugar_cane_title: \"Сахарный тростник\"\n  gold_ingot: \"Золотой слиток\"\n  gold_block: \"Золотой блок\"\n  diamond: \"Алмаз\"\n  apple: \"Яблоко\"\n  wood: \"Дерево\"\n  dynamite: \"Тнт обычный\"\n  redstone: \"Редстоуновая пыль\"\n\nprices:\n  # Потолок закупки за ОДНУ штуку. 0 = взять из ClickGui (там цена за 64 шт).\n  # Заданное здесь перекрывает интерфейс.\n  gunpowder: 0\n  sugar_cane: 0\n  gold_ingot: 0\n  gold_block: 0\n  diamond: 0\n  apple: 0\n  wood: 0\n  dynamite: 0\n  redstone: 0\n\ntargets:\n  # Докупать ровно столько — величины кратны рецепту, чтобы не перекупать.\n  charka_gold_ingot: 72      # 8 блоков * 9 слитков\n  charka_apple: 1\n  goldapple_gold_ingot: 8\n  goldapple_apple: 1\n  tierwhite_dynamite: 8\n  tierwhite_redstone: 9      # 9 пыли = 1 блок\n  firework_gunpowder: 60\n  firework_sugar_cane: 60\n  firework_paper: 60\n  exp_diamond: 1\n  exp_gold_ingot: 1\n  sword_emerald: 2\n\n# ==========================================================================\n#  Человеческий фактор.\n#  Ровные паузы и всегда самый дешёвый лот вычисляются по логам с одного взгляда.\n#  Здесь задаётся, насколько модуль «неидеален»: разброс пауз, вероятность взять\n#  не лучший лот, задумчивость и перекуры.\n#  enabled: false возвращает прежнее детерминированное поведение целиком.\n# ==========================================================================\nhumanization:\n  enabled: true\n\n  # --- тайминги. Пауза = <имя>_ms .. <имя>_ms + <имя>_jitter_ms.\n  #     Убрал <имя>_ms — база берётся из секции timings выше.\n  page_to_click_ms: 1800            # просмотр страницы перед кликом -> 1800..2400\n  page_to_click_jitter_ms: 600\n  page_to_click_lot_extra_ms: 12    # + столько за каждый лот на странице (вменяемо 5..20)\n\n  buy_cooldown_ms: 600              # между покупками на странице -> 600..1100\n  buy_cooldown_jitter_ms: 500\n\n  refresh_delay_ms: 1200            # между обновлениями, когда лотов нет -> 1200..2000\n  refresh_delay_jitter_ms: 800\n\n  suspicious_delay_ms: 300          # реакция на «Подозрительная цена» -> 300..900\n  suspicious_delay_jitter_ms: 600\n\n  sellgui_delay_ms: 800             # перед открытием /ah sellgui -> 800..1800\n  sellgui_delay_jitter_ms: 1000\n\n  confirm_delay_ms: 400             # перед «Подтвердить» в окне продажи -> 400..1200\n  confirm_delay_jitter_ms: 800\n\n  sold_notification_delay_ms: 1500  # реакция на «У Вас купили» -> 1500..6000\n  sold_notification_delay_jitter_ms: 4500\n\n  storage_step_delay_ms: 800        # слот 46 -> слот 52 при переполнении -> 800..1500\n  storage_step_delay_jitter_ms: 700\n\n  storage_clear_delay_ms: 12000     # пауза после перевыставления -> 12000..20000\n  storage_clear_delay_jitter_ms: 8000\n\n  rmb_click_delay_ms: 20-50         # между ПКМ при отделении стака (тик клиента — 50мс)\n\n  # --- задумчивость: пауза «отвлёкся» после нескольких действий подряд\n  thought_pause_every: 5-10         # раз в столько покупок/выставлений бросается монетка\n  thought_pause_chance: 0.18        # с такой вероятностью она выпадает\n  thought_pause_range_ms: 1000-3000\n\n  # --- выбор лота\n  best_select_chance: 0.9           # вероятность взять лучший по цене за штуку\n  top_n_random: 3                   # иначе — случайный из стольких лучших\n  max_price_premium_pct: 18         # но не дороже лучшего больше чем на столько процентов\n  total_price_bias_chance: 0.25     # вероятность клюнуть на минимальную ОБЩУЮ цену\n\n  # --- нехватка денег: не долбиться в стену бесконечно\n  empty_balance_max_attempts: 3-5   # после стольких неудач — перекур\n  empty_balance_cooldown_sec: 30-60\n\n  # --- цена при выставлении\n  round_price_to_nearest: 0         # >0 — округлять цену полного лота до кратного (1000, 5000)\n  always_round_remainder: true      # цену неполного остатка округлять вниз: 92 463 -> 92 000\n  remainder_round_to: 0             # шаг округления остатка; 0 — сам: 1000 от 10к, иначе 100\n\n  # --- поиск\n  search_variant_chance: 0.15       # вероятность взять написание из списка ниже\n  typo_chance: 0.05                 # вероятность опечатки — перестановки соседних букв\n  # Вариант обязан находить ТУ ЖЕ страницу: её заголовок сверяется с каноническим именем\n  # предмета из секции search. Поиск на сервере регистронезависим — регистр менять можно.\n  search_variants:\n    gunpowder:\n      - порох\n      - ПОРОХ\n    sugar_cane:\n      - Сахарный тростник\n      - тростник\n    gold_ingot:\n      - золотой слиток\n      - Золотой Слиток\n    gold_block:\n      - золотой блок\n    diamond:\n      - алмаз\n    apple:\n      - яблоко\n    wood:\n      - дерево\n    dynamite:\n      - ТНТ обычный\n      - тнт обычный\n    redstone:\n      - редстоуновая пыль\n\n# ==========================================================================\n#  Автоселл: базы пауз и ширина их разброса.\n#  Разброс разыгрывается ОДИН РАЗ НА СТАДИЮ и держится, пока она не сменится:\n#  порог опрашивается каждый тик, и свежий бросок срабатывал бы по первому\n#  мелкому выпавшему значению — то есть всегда ровно по базе.\n# ==========================================================================\nautosell:\n  action_extra: 500        # надбавка к каждой паузе действия\n  stage_jitter: 250        # ± к любой стадийной паузе\n  extra: 10-50             # гарантированная надбавка сверх любого разброса\n  timeout_jitter: 250      # 0..X к таймаутам восстановления\n\n  search: 700              # перед /ah search\n  paginate_search: 500     # перед листанием выдачи\n  wait_container: 1000     # ожидание окна аукциона\n  wait_split: 500          # после отделения стака\n  parse_price: 1000        # шаг разбора цен\n  parse_price_refresh: 900 # между обновлениями страницы при разборе\n  armor_scan: 700          # шаг скана брони\n  armor_scan_page: 2000    # между страницами скана брони\n  sword_scan: 700          # шаг скана меча\n  sword_scan_page: 2000    # между страницами скана меча\n  done: 500                # завершение круга\n\n  # Продажа лота: обычно быстро, изредка «задумался».\n  sell_fast: 500\n  sell_fast_jitter: 150    # -> 500..650\n  sell_slow: 650\n  sell_slow_jitter: 250    # -> 650..900\n  slow_chance: 0.2         # с такой вероятностью лот медленный\n\n  # Паузы, которые считаются заново на КАЖДЫЙ вызов, а не на стадию: в одной стадии\n  # их подряд много, и одно замороженное смещение сделало бы их одинаковыми.\n  sellgui_place: 200\n  sellgui_place_jitter: 80\n  sellgui_confirm: 220\n  sellgui_confirm_jitter: 80\n  take_items: 360\n  take_items_jitter: 210\n  take_from_shulker: 375\n  take_from_shulker_jitter: 225\n\n  # Таймауты восстановления «не открылось — заходим заново». Их разброс задан\n  # timeout_jitter выше и базу НЕ поднимает: выход из залипания не должен тормозить.\n  wait: 15000\n  wait_shulker_open: 2500\n  wait_sellgui_open: 5000\n  sellgui_afk: 20000\n\n# ==========================================================================\n#  Автосетап: тот же принцип — база и ширина разброса рядом.\n# ==========================================================================\nautosetup:\n  action_extra: 1000       # надбавка к каждой паузе\n  extra: 10-50             # гарантированная надбавка сверх любого разброса\n  timeout_jitter: 250\n\n  search: 780              # перед /ah search\n  search_jitter: 400\n  # Прогрузка страницы перед разбором. Считается МИМО action_extra (см. pageWait):\n  # с ним «две секунды» превращались в три с половиной, а листание — не действие\n  # руками, столько ждать незачем. Итог с надбавками — примерно 0.5–1.5 с.\n  page_load: 480\n  page_load_jitter: 800\n  page_view_ms: 500-1500   # сколько смотрим на страницу, прежде чем закрыть\n  close_cooldown_ms: 500-1500  # пауза после закрытия окна на сорванном заходе\n  cycle: 20080             # шаг основного цикла\n  cycle_jitter: 4000\n  anchor_wait: 11080       # пауза после смены анархии\n  anchor_wait_jitter: 2000\n  recover_timeout: 10000   # страница не пришла — заходим заново\n\n  # Пачки: сферы, талисманы и броня Крушителя ищутся одним запросом на всю группу.\n  # Страниц за скан — бросок из полосы; кончились раньше, чем выпало, — записываем\n  # то, что собрали.\n  group_pages_min: 9\n  group_pages_max: 15\n\n  extra_page_pct: 25       # шанс досмотреть вторую страницу по одиночному предмету\n  lowercase_pct: 35        # доля запросов /ah search строчными буквами\n");
   }

   public long longValue(String section, String key, long fallback) {
      return this.longValue(section + "." + key, fallback);
   }

   public int thoughtPauseEvery() {
      return (int)this.randomRangeValue("humanization.thought_pause_every", DEFAULT_HUMANIZATION_THOUGHT_PAUSE_EVERY_MIN, DEFAULT_HUMANIZATION_THOUGHT_PAUSE_EVERY_MAX);
   }

   public long sellConfirmDelayMillis(Stopwatch stopwatch) {
      return this.humanizedDelayMillis("confirm_delay", "timings.sell.confirm", DEFAULT_TIMINGS_SELL_CONFIRM, DEFAULT_HUMANIZATION_CONFIRM_DELAY_BASE_MILLIS, DEFAULT_HUMANIZATION_CONFIRM_DELAY_JITTER_MILLIS, stopwatch);
   }

   public double ignoreSoldChance() {
      return this.config.doubleValue("humanization.ignore_sold_chance", DEFAULT_HUMANIZATION_IGNORE_SOLD_CHANCE);
   }

   public long storageOpenDelayMillis(Stopwatch stopwatch) {
      return this.stageDelayMillis("timings.storage.open_ah", DEFAULT_TIMINGS_STORAGE_OPEN_AH, stopwatch);
   }

   public long suspiciousPriceDelayMillis(Stopwatch stopwatch) {
      return this.humanizedDelayMillis("suspicious_delay", "timings.buy.suspicious_click", 0L, DEFAULT_HUMANIZATION_SUSPICIOUS_DELAY_BASE_MILLIS, DEFAULT_HUMANIZATION_SUSPICIOUS_DELAY_JITTER_MILLIS, stopwatch);
   }

   private long longValue(String key, long fallback) {
      return this.config.longValue(key, fallback);
   }

   public int randomTopLotCount() {
      return (int)this.longValue("humanization.top_n_random", DEFAULT_HUMANIZATION_TOP_N_RANDOM);
   }

   public long craftAimDelayMillis() {
      return this.longValue("timings.craft.aim", DEFAULT_TIMINGS_CRAFT_AIM);
   }

   public long zeroMoneyRetryDelayMillis(Stopwatch stopwatch) {
      return this.stageDelayMillis("timings.buy.zero_money_retry", DEFAULT_TIMINGS_BUY_ZERO_MONEY_RETRY, stopwatch);
   }

   public double typoChance() {
      return this.config.doubleValue("humanization.typo_chance", DEFAULT_HUMANIZATION_TYPO_CHANCE);
   }

   public long roundPriceToNearest() {
      return this.longValue("humanization.round_price_to_nearest", 0L);
   }

   public long thoughtPauseMillis() {
      return this.randomRangeValue("humanization.thought_pause_range_ms", DEFAULT_HUMANIZATION_THOUGHT_PAUSE_RANGE_MS_MIN, DEFAULT_HUMANIZATION_THOUGHT_PAUSE_RANGE_MS_MAX);
   }

   public long afkYawDegreesRange() {
      return this.randomRangeValue("afk.turn_deg", DEFAULT_AFK_TURN_DEG_MIN, DEFAULT_AFK_TURN_DEG_MAX);
   }

   public boolean preferSmallStacks() {
      return this.config.booleanValue("selection.prefer_small_stacks", true);
   }

   public int serverPackNextPageSlot() {
      return (int)this.longValue("paging.next_page_slot_serverpack", DEFAULT_PAGING_NEXT_PAGE_SLOT_SERVERPACK);
   }

   public long storageStepDelayMillis(Stopwatch stopwatch) {
      return this.humanizedDelayMillis("storage_step_delay", "timings.storage.slot46_to_52", DEFAULT_TIMINGS_STORAGE_SLOT46_TO_52, DEFAULT_HUMANIZATION_STORAGE_STEP_DELAY_BASE_MILLIS, DEFAULT_HUMANIZATION_STORAGE_STEP_DELAY_JITTER_MILLIS, stopwatch);
   }

   public boolean turnOnAfkRefusal() {
      return this.config.booleanValue("afk.turn_on_refusal", true);
   }

   public long afterSellOpenDelayMillis(Stopwatch stopwatch) {
      return this.stageDelayMillis("timings.sell.after_open", DEFAULT_TIMINGS_SELL_AFTER_OPEN, stopwatch);
   }

   private long[] rangeBounds(String key, long minDefault, long maxDefault) {
      String text = this.config.stringValue(key, "");
      if (text.isEmpty()) {
         return new long[]{minDefault, maxDefault};
      }

      String[] parts = text.split("\\s*(?:\\.\\.|[-–—:])\\s*");
      long lower = parts.length > 0 ? MagnitudeNumberParser.parseOrDefault(parts[0], LOWER_PARSE_FAILURE) : EMPTY_LOWER_SENTINEL;
      long upper = parts.length > 1
         ? MagnitudeNumberParser.parseOrDefault(parts[1], UPPER_PARSE_FAILURE)
         : lower;
      if (lower == INVALID_LOWER_SENTINEL) {
         return new long[]{minDefault, maxDefault};
      }

      if (upper == INVALID_UPPER_SENTINEL || upper < lower) {
         upper = lower;
      }

      return new long[]{lower, upper};
   }

   public double bestSelectChance() {
      return this.config.doubleValue("humanization.best_select_chance", DEFAULT_HUMANIZATION_BEST_SELECT_CHANCE);
   }

   public long buyConfirmDelayMillis(Stopwatch stopwatch) {
      return this.stageDelayMillis("timings.buy.confirm_click", 0L, stopwatch);
   }

   private long stageDelayMillis(String key, long fallback, Stopwatch stopwatch) {
      long baseDelay = this.config.longValue(key, fallback);
      long jitterRange = this.config.longValue(key + "_jitter", 0L);
      return jitterRange > 0L && stopwatch != null
         ? baseDelay + Math.floorMod(stopwatch.getLastReset(), jitterRange + 1L)
         : baseDelay;
   }

   public long pageFlipDelayMillis(Stopwatch stopwatch) {
      return this.stageDelayMillis("timings.buy.page_flip", DEFAULT_TIMINGS_BUY_PAGE_FLIP, stopwatch);
   }

   private long stableJitterMillis(String delayName, long jitterRange, Stopwatch stopwatch) {
      if (jitterRange <= 0L) {
         return 0L;
      } else {
         return stopwatch == null
            ? ThreadLocalRandom.current().nextLong(jitterRange + 1L)
            : Math.floorMod(mix64(stopwatch.getLastReset() * STAGE_SEED_MULTIPLIER + delayName.hashCode()), jitterRange + 1L);
      }
   }
}
