import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import java.util.spi.ToolProvider;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

/** Run in the project folder: java DumpApi.java  ->  api.txt */
public class DumpApi {
	static final String WANTED = ".*(Hand|FirstPerson|Lightmap|Camera|EntityRenderDispatcher|BlockEntityRenderDispatcher"
		+ "|LivingEntityRenderer|AvatarRenderer|ParticleEngine|WeatherEffect|CloudRenderer|Hud|ChatScreen|GameRenderer"
		+ "|AbstractContainerScreen|RenderTarget|RenderSystem|RenderPass|CommandEncoder|GpuDevice|GpuTexture|GpuBuffer|RenderPipeline|BindGroup|MultiPlayerGameMode|PlayerTabOverlay|BossHealthOverlay|SectionRender|LevelRenderer).*";

	public static void main(String[] args) throws Exception {
		List<Path> jars = new ArrayList<>();
		for (Path root : List.of(Path.of(".gradle"), Path.of(System.getProperty("user.home"), ".gradle", "caches"))) {
			if (!Files.isDirectory(root)) continue;
			try (Stream<Path> s = Files.walk(root)) {
				s.filter(p -> p.toString().endsWith(".jar") && p.toString().contains("26.3")).forEach(jars::add);
			}
		}
		Map<String, Path> classes = new TreeMap<>();
		for (Path jar : jars) {
			try (ZipFile zip = new ZipFile(jar.toFile())) {
				zip.stream().map(e -> e.getName())
					.filter(n -> n.endsWith(".class") && (n.startsWith("net/minecraft/client/")
						|| n.startsWith("com/mojang/renderpearl/") || n.startsWith("com/mojang/blaze3d/")))
					.filter(n -> n.substring(n.lastIndexOf('/') + 1, n.length() - 6).matches(WANTED))
					.forEach(n -> classes.putIfAbsent(n.substring(0, n.length() - 6).replace('/', '.'), jar));
			} catch (Exception ignored) {
			}
		}
		ToolProvider javap = ToolProvider.findFirst("javap").orElseThrow();
		try (PrintWriter out = new PrintWriter("api.txt", "UTF-8")) {
			for (var e : classes.entrySet()) {
				javap.run(out, out, "-p", "-s", "-cp", e.getValue().toString(), e.getKey());
			}
		}
		System.out.println("Classes: " + classes.size() + ", saved to api.txt");
	}
}
