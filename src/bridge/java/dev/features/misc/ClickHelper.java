package dev.features.misc;

import dev.core.event.game.KeyAction;
import dev.core.event.game.KeyEvent;
import dev.core.event.game.MouseButtonEvent;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.KeybindSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.inventory.InventoryActions;
import dev.game.inventory.ItemUse;
import dev.game.inventory.PlayerInv;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

public class ClickHelper extends Module {
    private static final String FUNTIME = "FunTime";
    private static final String HOLYWORLD = "HolyWorld";

    public record Bind(String label, KeybindSetting key, Item item, String server, boolean hold) {
    }

    public final ModeSetting server = add(new ModeSetting("Server", "Which server's items the keys are for", FUNTIME, List.of(FUNTIME, HOLYWORLD)));
    private final NumberSetting delay = add(new NumberSetting("Delay", "Milliseconds between swapping an item in and using it", 65, 0, 300, 5));

    private final List<Bind> binds = new ArrayList<>();

    private Bind current;
    private int previous = -1;
    private int swappedFrom = -1;
    private long readyAt;
    private boolean holding;
    private boolean released;

    public ClickHelper() {
        super("ClickHelper", "Throws and uses server items with a key each", Category.MISC);
        bind("Pearl", Items.ENDER_PEARL, null, false);
        bind("Chorus", Items.CHORUS_FRUIT, null, true);
        bind("Experience", Items.EXPERIENCE_BOTTLE, null, true);
        bind("Web", Items.COBWEB, null, false);
        bind("Disorientation", Items.ENDER_EYE, FUNTIME, false);
        bind("Reveal Dust", Items.SUGAR, FUNTIME, false);
        bind("Snowball", Items.SNOWBALL, FUNTIME, false);
        bind("Plast", Items.DRIED_KELP, FUNTIME, false);
        bind("Trap", Items.NETHERITE_SCRAP, FUNTIME, false);
        bind("Wind Charge", Items.WIND_CHARGE, FUNTIME, false);
        bind("Divine Aura", Items.PHANTOM_MEMBRANE, FUNTIME, false);
        bind("Fireball", Items.FIRE_CHARGE, FUNTIME, false);
        bind("Stun", Items.NETHER_STAR, HOLYWORLD, false);
        bind("HW Trap", Items.POPPED_CHORUS_FRUIT, HOLYWORLD, false);
        bind("Explosive Trap", Items.PRISMARINE_SHARD, HOLYWORLD, false);
        bind("Explosive", Items.FIRE_CHARGE, HOLYWORLD, false);
        bind("HW Snowball", Items.SNOWBALL, HOLYWORLD, false);
    }

    private void bind(String label, Item item, String server, boolean hold) {
        KeybindSetting key = new KeybindSetting(label + " Key", hold ? "Hold to use the item" : "Press to use the item", KeybindSetting.NONE);
        if (server != null) key.visibleWhen(() -> this.server.is(server));
        binds.add(new Bind(label, add(key), item, server, hold));
    }

    public List<Bind> active() {
        List<Bind> list = new ArrayList<>();
        for (Bind bind : binds) {
            if (bind.key.isBound() && (bind.server == null || server.is(bind.server))) list.add(bind);
        }
        return list;
    }

    @EventHandler
    private void onMouse(MouseButtonEvent event) {
        if (input(KeybindSetting.mouse(event.button), event.action)) event.setCancelled(true);
    }

    @EventHandler
    private void onKey(KeyEvent event) {
        if (input(event.key, event.action)) event.setCancelled(true);
    }

    private boolean input(int key, KeyAction action) {
        if (action == KeyAction.Release) {
            if (current != null && current.key.matches(key)) released = true;
            return false;
        }
        if (action != KeyAction.Press) return false;
        for (Bind bind : active()) {
            if (bind.key.matches(key)) return start(bind);
        }
        return false;
    }

    private boolean start(Bind bind) {
        Minecraft mc = Minecraft.getInstance();
        if (current != null || mc.player == null || mc.gui.screen() != null) return false;
        if (mc.player.getCooldowns().isOnCooldown(bind.item.getDefaultInstance())) return false;

        int hotbar = PlayerInv.findHotbar(stack -> stack.is(bind.item));
        if (hotbar >= 0) {
            previous = PlayerInv.inventory().getSelectedSlot();
            PlayerInv.select(hotbar);
            readyAt = 0;
        } else {
            int deep = PlayerInv.find(stack -> stack.is(bind.item));
            if (deep < 0 || InventoryActions.get().busy() || !InventoryActions.canClick()) return false;
            InventoryActions.get().enqueue(InventoryActions.Click.swap(InventoryActions.menuSlot(deep), PlayerInv.inventory().getSelectedSlot()));
            swappedFrom = deep;
            readyAt = System.currentTimeMillis() + delay.getInt();
        }
        current = bind;
        released = false;
        return true;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (current == null || mc.player == null) return;

        if (holding) {
            mc.options.keyUse.setDown(!released);
            if (released) finish();
            return;
        }
        if (InventoryActions.get().busy() || System.currentTimeMillis() < readyAt) return;
        if (!PlayerInv.inventory().getSelectedItem().is(current.item) || (current.hold && released)) {
            finish();
        } else if (current.hold) {
            holding = true;
            mc.options.keyUse.setDown(true);
        } else {
            ItemUse.use();
            finish();
        }
    }

    private void finish() {
        if (holding) Minecraft.getInstance().options.keyUse.setDown(false);
        if (swappedFrom >= 0 && InventoryActions.canClick()) {
            InventoryActions.get().enqueue(InventoryActions.Click.swap(InventoryActions.menuSlot(swappedFrom), PlayerInv.inventory().getSelectedSlot()));
        }
        if (previous >= 0) PlayerInv.select(previous);
        current = null;
        previous = -1;
        swappedFrom = -1;
        holding = false;
    }

    @Override
    protected void onDisable() {
        if (current != null && Minecraft.getInstance().player != null) finish();
        current = null;
    }
}
