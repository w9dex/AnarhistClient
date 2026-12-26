package dev.core.command.commands;

import dev.core.command.Command;
import dev.features.combat.aura.neural.*;

import java.util.Locale;
import java.util.stream.Collectors;

public class NeuralCommand extends Command {

    private static final String USAGE = ".neural <record on|off|pause|status | train [cpu] | stop | verify | load | unload | clean | selftest | status | report | debug on|off | tune>";

    public NeuralCommand() {
        super("neural", USAGE, "Neural aim of the aura: record, train, model", "neuro", "nn");
        dev.boot.Ruhtles.EVENT_BUS.subscribe(NeuralManager.INSTANCE);
        NeuralManager.INSTANCE.startupLoad();
    }

    private static void say(String s) {
        NeuralMc.chat(s);
    }

    @Override
    public void run(String[] args) {
        if (args.length == 0) {
            status();
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "record", "rec" -> record(args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "status");
            case "train" -> {
                if (NeuralRecorder.isRecording()) NeuralRecorder.stop();
                boolean cpuOnly = args.length > 1 && args[1].equalsIgnoreCase("cpu");
                if (!NeuralTrainer.start(NeuralCommand::say, cpuOnly)) say("§cОбучение или самотест уже выполняется");
                else say("Обучение запущено в фоне (прогресс — в HUD «Neuro Recorder»)"
                        + (cpuOnly ? ", принудительно на CPU" : ": на видеокарте, если она поддерживает OpenCL, иначе на CPU (.neural train cpu — только процессор)"));
            }
            case "stop" -> {
                NeuralTrainer.stop();
                say("Остановка обучения запрошена");
            }
            case "verify" -> verify();
            case "load" -> {
                Thread t = new Thread(() -> {
                    boolean ok = OnnxSession.load(NeuralPaths.MODEL_ONNX);
                    say(ok ? "Модель загружена: " + OnnxSession.modelName() : "§cНе удалось загрузить модель: " + OnnxSession.lastError());
                }, "neural-load");
                t.setDaemon(true);
                t.start();
            }
            case "unload" -> {
                OnnxSession.unload();
                say("Модель выгружена, Aura вернётся к базовому регулятору");
            }
            case "clean" -> cleanOnly();
            case "selftest" -> {
                if (!NeuralTrainer.selfTest(NeuralCommand::say)) say("§cОбучение или самотест уже выполняется");
                else say("Самотест самоочистки запущен (синтетика, 10% шума)");
            }
            case "debug" -> {
                boolean on = args.length > 1 && args[1].equalsIgnoreCase("on");
                NeuralRotation.setDebug(on);
                say(on ? "Отладочная запись включена: debug.csv (наводка) и wire.csv (повороты, уходящие на сервер — пишутся и при ручной игре). Выключите: .neural debug off" : "Отладочная запись выключена, файлы в " + NeuralPaths.DIR);
            }
            case "tune" -> {
                HumanPolicy.rebuildAsync();
                say("Пересборка политики из датасета запущена (см. .neural status)");
            }
            case "status" -> status();
            case "report" -> {
                String r = NeuralTrainer.lastReport;
                say(r.isEmpty() ? "Отчёта ещё нет" : r.replace('\n', ' '));
            }
            case "dir", "path" -> say("Папка: " + NeuralPaths.DIR.toAbsolutePath());
            default -> usage(USAGE);
        }
    }

    private void record(String action) {
        switch (action) {
            case "on" -> {
                if (NeuralTrainer.isRunning()) {
                    say("§cИдёт обучение, запись недоступна");
                    return;
                }
                NeuralRecorder.start();
                say("Запись включена. Целься в игроков/мобов вручную (Aura должна быть выключена)");
            }
            case "off" -> {
                NeuralRecorder.stop();
                say(String.format(Locale.ROOT, "Запись остановлена: принято %d, брак %d, исправлено %d",
                        NeuralStats.accepted.get(), NeuralStats.rejected.get(), NeuralStats.corrected.get()));
            }
            case "pause" -> {
                NeuralRecorder.pause();
                say("Запись на паузе (повторите §fon§r для продолжения)");
            }
            default -> say(String.format(Locale.ROOT, "Запись: %s, принято %d, брак %d (%.0f%% годных), исправлено %d",
                    NeuralStats.recState.title, NeuralStats.accepted.get(), NeuralStats.rejected.get(),
                    NeuralStats.acceptRatio() * 100F, NeuralStats.corrected.get()));
        }
    }

    private void verify() {
        Thread t = new Thread(() -> {
            try {
                NeuralNet net = NeuralNet.load(NeuralPaths.MODEL_WEIGHTS);
                float diff = OnnxSession.verify(net, NeuralPaths.MODEL_ONNX, 128);
                if (Float.isNaN(diff)) say("§cПроверка не удалась: " + OnnxSession.lastError());
                else say(String.format(Locale.ROOT, "Расхождение Java ↔ ONNX Runtime: %.2e %s", diff,
                        diff < 1e-4F ? "(ОК)" : "§c(слишком большое)"));
            } catch (Exception e) {
                say("§cНет весов для проверки: " + e.getMessage());
            }
        }, "neural-verify");
        t.setDaemon(true);
        t.start();
    }

    private void cleanOnly() {
        Thread t = new Thread(() -> {
            int[] files = new int[1];
            NeuralDataset raw = NeuralDataset.readDir(NeuralPaths.DATASET, files);
            DatasetCleaner.Result r = DatasetCleaner.clean(raw);
            say("Очистка (без обучения): было " + raw.n + ", осталось " + r.data.n + ", исправлено меток " + r.corrected
                    + (r.dropped.isEmpty() ? "" : ", отброшено: " + r.dropped.entrySet().stream()
                    .map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining(", "))));
        }, "neural-clean");
        t.setDaemon(true);
        t.start();
    }

    private void status() {
        say(String.format(Locale.ROOT, "Запись: %s | Обучение: %s%s | Модель: %s | Политика: %s",
                NeuralStats.recState.title, NeuralStats.phase.title,
                NeuralStats.phaseDetail.isEmpty() ? "" : " (" + NeuralStats.phaseDetail + ")",
                OnnxSession.isReady() ? OnnxSession.modelName() + String.format(Locale.ROOT, ", %.0f мкс/тик", OnnxSession.lastInferenceMicros())
                        : "нет" + (OnnxSession.lastError().isEmpty() ? "" : " [" + OnnxSession.lastError() + "]"),
                HumanPolicy.status()));
    }

    @Override
    public java.util.List<String[]> suggestions(String[] words, int index) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        String first = index > 0 ? words[0].toLowerCase(java.util.Locale.ROOT) : "";
        if (index == 0) {
            add(out, "record", "record your aim while you fight without the aura", "train", "train the model on the records",
                "stop", "stop the training", "status", "what is going on now", "report", "the result of the last training",
                "load", "load the model", "unload", "unload the model", "verify", "compare Java and ONNX outputs",
                "clean", "clean the dataset", "selftest", "check the network math", "debug", "write the debug csv",
                "tune", "the tuning values", "dir", "the folder with the model and records");
        } else if (index == 1 && first.equals("record")) {
            add(out, "on", "start recording", "off", "stop recording", "pause", "pause recording", "status", "how much is recorded");
        } else if (index == 1 && first.equals("train")) {
            add(out, "cpu", "train on the processor only");
        } else if (index == 1 && first.equals("debug")) {
            add(out, "on", "write debug.csv", "off", "stop writing");
        }
        return out;
    }
}
