# Asura 26.3 — Source feature bridge

This archive integrates the supplied source client into Asura's client source set. The source client's runtime/event system is initialized first; Asura exposes the requested source modules in its own ClickGUI through SourceBridgeModule adapters. Supported source setting types (boolean, number, mode, multi-mode, keybind, and color) are mirrored into Asura settings and synchronized while enabled. Color alpha is preserved. Preview and text widgets have no equivalent Asura control and remain at their source defaults.

Requested modules bridged: NameTags, ESP, Arrows, ShulkerPreview, TNTTimer, InvokerSpheres, FortniteDamage, TrapTimer, ArrowPredict, Zoom, TargetESP, JumpCircle, FastExp, AutoTool, AutoTotem, AutoSwap, ItemScroller, GuiMove, ElytraSwap, NoWeb, NoSlow, Freecam, TriggerBot, AimAssist.

The previous Asura registrations for AimAssist, TriggerBot, NameTag, and Prediction are removed from ModuleManager; ArrowPredict is the replacement for Prediction. HMI and MiniHands source files and mixins are removed. The obsolete Asura NameTag module is removed; the source NameTags module is retained.

Build target: Minecraft 26.3, Java 25, Fabric Loader 0.20.1. This environment did not have Java 25 or Gradle dependency network access, so compile/runtime verification must be performed with Java 25 and Gradle online.
\n\nThe bridge adapter also recognizes subclasses of setting types (for example LanguageSetting extends ModeSetting).\n