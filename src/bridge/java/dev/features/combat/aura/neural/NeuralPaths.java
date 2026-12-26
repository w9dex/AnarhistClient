package dev.features.combat.aura.neural;

import java.nio.file.Files;
import java.nio.file.Path;

public final class NeuralPaths {

    public static final Path DIR = net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().resolve("ruhtles").resolve("neural");
    public static final Path DATASET = DIR.resolve("dataset");
    public static final Path CLEAN = DIR.resolve("clean");
    public static final Path MODEL_ONNX = DIR.resolve("model.onnx");
    public static final Path MODEL_ONNX_TMP = DIR.resolve("model.new.onnx");
    public static final Path MODEL_WEIGHTS = DIR.resolve("model.nnw");
    public static final Path REPORT = DIR.resolve("quality_report.json");

    private NeuralPaths() {
    }

    public static void ensureDirs() {
        try {
            Files.createDirectories(DATASET);
            Files.createDirectories(CLEAN);
        } catch (Exception ignored) {
        }
    }
}
