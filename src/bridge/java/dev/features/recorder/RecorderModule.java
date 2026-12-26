package dev.features.recorder;

import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.features.recorder.Recorder;

import java.util.List;

public class RecorderModule extends Module {
    public final ModeSetting fps = add(new ModeSetting("FPS", "Frames per second of the video", "30", List.of("30", "60")));
    public final ModeSetting scale = add(new ModeSetting("Scale", "Size of the video compared to the game window, smaller is lighter on the game",
        "75%", List.of("100%", "75%", "50%")));
    public final NumberSetting quality = add(new NumberSetting("Quality", "JPEG quality of the frames, higher looks better and makes bigger files",
        80, 50, 95, 1));
    public final BooleanSetting gameSound = add(new BooleanSetting("Game sound", "Records the sound of the game with the video", true));

    public RecorderModule() {
        super("Recorder", "Records the game to a video file while enabled", Category.MISC);
    }

    @Override
    public boolean savesEnabledState() {
        return false;
    }

    @Override
    protected void onEnable() {
        Recorder.get().start();
    }

    @Override
    protected void onDisable() {
        Recorder.get().stop();
    }
}
