package dev.features.chain;

import dev.ui.kit.Lang;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

abstract class StationTask extends StepTask {
    enum Phase { FIND, PLACE, OPEN, WORK }

    private record Click(int slot, int button, ContainerInput input) {
    }

    protected Phase phase = Phase.FIND;
    protected @Nullable BlockPos station;
    protected final Set<BlockPos> tried = new HashSet<>();
    private final Deque<Click> clicks = new ArrayDeque<>();
    private int phaseTicks;
    private int placed;
    protected int clickGap = 2;
    private int clickWait;
    private int lastClick = -100;

    StationTask(Chain.Step step) {
        super(step);
    }

    boolean needsStation() {
        return true;
    }

    abstract boolean isStation(BlockState state);

    abstract String stationName();

    abstract @Nullable Predicate<ItemStack> placeable();

    abstract boolean menuReady(AbstractContainerMenu menu);

    abstract State work(AbstractContainerMenu menu);

    void openWithoutStation() {
    }

    protected void queue(int slot, int button, ContainerInput input) {
        clicks.add(new Click(slot, button, input));
    }

    protected boolean clicking() {
        return !clicks.isEmpty();
    }

    private void to(Phase next) {
        phase = next;
        phaseTicks = 0;
        lastClick = -100;
    }

    @Override
    void start() {
        to(needsStation() ? Phase.FIND : Phase.OPEN);
    }

    @Override
    State tick() {
        Minecraft mc = Hands.mc();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return State.RUNNING;
        phaseTicks++;
        ticks++;
        return switch (phase) {
            case FIND -> find();
            case PLACE -> place();
            case OPEN -> open(player);
            case WORK -> workTick(player);
        };
    }

    private State find() {
        station = Hands.nearest(this::isStation, 6, tried);
        if (station != null && Hands.inReach(station)) {
            to(Phase.OPEN);
            return State.RUNNING;
        }
        if (placeable() != null && placed < 2) {
            to(Phase.PLACE);
            return State.RUNNING;
        }
        return fail(Lang.format("No %s within reach", Lang.tr(stationName())));
    }

    private State place() {
        Predicate<ItemStack> item = placeable();
        if (item == null) return fail(Lang.format("No %s within reach", Lang.tr(stationName())));
        detail = Lang.tr("placing") + " " + Lang.tr(stationName());
        int slot = Hands.toHotbar(item);
        if (slot == -1) return fail(Lang.format("No %s within reach and none in the inventory", Lang.tr(stationName())));
        if (slot == -2) {
            if (phaseTicks > 100) return fail(Lang.format("Could not take the %s into the hotbar", Lang.tr(stationName())));
            return State.RUNNING;
        }
        BlockPos spot = Hands.placeSpot();
        if (spot == null) return fail(Lang.format("No room to place the %s", Lang.tr(stationName())));
        if (Hands.place(spot, slot)) {
            placed++;
            to(Phase.FIND);
        } else if (phaseTicks > 80) {
            return fail(Lang.format("Could not place the %s", Lang.tr(stationName())));
        }
        return State.RUNNING;
    }

    private State open(LocalPlayer player) {
        if (menuReady(player.containerMenu)) {
            to(Phase.WORK);
            clicks.clear();
            return State.RUNNING;
        }
        detail = Lang.tr("opening") + " " + Lang.tr(stationName());
        if (!needsStation()) {
            if (phaseTicks % 20 == 1) openWithoutStation();
            if (phaseTicks > 100) return fail("Could not open the inventory");
            return State.RUNNING;
        }
        if (station == null || !isStation(Hands.mc().level.getBlockState(station))) {
            to(Phase.FIND);
            return State.RUNNING;
        }
        if (player.containerMenu != player.inventoryMenu) Hands.close();
        else if (Hands.open(station, phaseTicks - lastClick >= 12)) lastClick = phaseTicks;
        if (phaseTicks > 120) {
            tried.add(station);
            to(Phase.FIND);
        }
        return State.RUNNING;
    }

    private State workTick(LocalPlayer player) {
        AbstractContainerMenu menu = player.containerMenu;
        if (!menuReady(menu)) {
            clicks.clear();
            to(needsStation() ? Phase.FIND : Phase.OPEN);
            return State.RUNNING;
        }
        if (!clicks.isEmpty()) {
            if (clickWait-- > 0) return State.RUNNING;
            Click click = clicks.poll();
            Hands.click(menu, click.slot, click.button, click.input);
            clickWait = clickGap - 1;
            return State.RUNNING;
        }
        State state = work(menu);
        if (state != State.RUNNING) Hands.close();
        return state;
    }

    protected void nextStation() {
        if (station != null) tried.add(station);
        Hands.close();
        clicks.clear();
        to(Phase.FIND);
    }

    @Override
    void stop() {
        LocalPlayer player = Hands.mc().player;
        if (player != null && (player.containerMenu != player.inventoryMenu || phase == Phase.WORK)) Hands.close();
    }
}
