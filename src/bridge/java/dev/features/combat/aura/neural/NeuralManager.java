package dev.features.combat.aura.neural;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.packet.PacketEvent;

import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicBoolean;

public final class NeuralManager {

    public static final NeuralManager INSTANCE = new NeuralManager();

    private static final int RETRY_TICKS = 100;

    private int tickCounter;
    private int nextAutoLoadTick;
    private final AtomicBoolean loadingModel = new AtomicBoolean(false);

    private volatile String pendingNotice;
    private volatile boolean startupLoadStarted;
    private int noModelWarnTick = -1;

    private NeuralManager() {
    }

    public void startupLoad() {
        if (startupLoadStarted) return;
        startupLoadStarted = true;
        tryAutoLoad(true);
        HumanPolicy.rebuildAsync();
    }

    private void tryAutoLoad(boolean announce) {
        if (OnnxSession.isReady() || OnnxSession.isManuallyUnloaded() || NeuralTrainer.isRunning()
                || !Files.exists(NeuralPaths.MODEL_ONNX) || !loadingModel.compareAndSet(false, true)) {
            return;
        }
        nextAutoLoadTick = tickCounter + RETRY_TICKS;
        Thread t = new Thread(() -> {
            try {
                boolean ok = OnnxSession.load(NeuralPaths.MODEL_ONNX);
                if (ok) {
                    if (announce) pendingNotice = "§aНейро-модель автоматически загружена: " + OnnxSession.modelName();
                } else {
                    pendingNotice = "§cНейро-модель не загрузилась: " + OnnxSession.lastError() + " §7(повтор через несколько секунд)";
                }
            } finally {
                loadingModel.set(false);
            }
        }, "neural-autoload");
        t.setDaemon(true);
        t.start();
    }

    @EventHandler(priority = 1000)
    private void onUpdate(TickEvent.Pre event) {
        tickCounter++;
        if (tickCounter >= nextAutoLoadTick) tryAutoLoad(false);
        String notice = pendingNotice;
        if (notice != null) {
            pendingNotice = null;
            NeuralMc.chat(notice);
        }
        if (!OnnxSession.isReady() && HumanPolicy.peek() == null && !OnnxSession.isManuallyUnloaded() && !NeuralTrainer.isRunning()
                && NeuralRotation.activeTarget != null
                && (noModelWarnTick < 0 || tickCounter - noModelWarnTick > 1200)) {
            noModelWarnTick = tickCounter;
            NeuralMc.chat("§cНейро: модель не загружена [" + OnnxSession.lastError()
                    + "] — Aura ведёт базовым регулятором. Запишите и обучите: §f.neural record on§c, затем §f.neural train");
        }
        NeuralFeatures.tick();
        NeuralRecorder.tick();
    }

    @EventHandler
    private void onPacket(PacketEvent.Send event) {
        if (!NeuralRotation.isDebug()) return;
        if (event.packet instanceof net.minecraft.network.protocol.game.ServerboundMovePlayerPacket move) {
            if (move.hasRotation()) NeuralRotation.wireLog(tickCounter, 'R', move.getYRot(0F), move.getXRot(0F));
        } else if (event.packet instanceof net.minecraft.network.protocol.game.ServerboundInteractPacket
                || event.packet instanceof net.minecraft.network.protocol.game.ServerboundAttackPacket) {
            NeuralRotation.wireLog(tickCounter, 'A', 0F, 0F);
        }
    }

    @EventHandler
    private void onWorld(WorldChangeEvent event) {
        NeuralFeatures.reset();
        DatasetQuality.reset();
    }

    public static void shutdown() {
        NeuralRecorder.stop();
        NeuralTrainer.stop();
        OnnxSession.unload();
    }
}
