package rs117.hd;

import com.google.inject.Provides;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import rs117.hd.dev.spawner.SpawnerTools;
import rs117.hd.model.ModelExporter;
import rs117.hd.model.ModelImporter;
import rs117.hd.utils.Props;
import rs117.hd.utils.ResourcePath;

import java.util.ArrayList;
import java.util.List;

import static rs117.hd.utils.ResourcePath.path;

@Slf4j
@Singleton
@PluginDescriptor(
	name = "117 HD Developer",
	description = "development and profiling tools for 117 HD",
	tags = {"117", "hd", "developer", "development", "profiler"}
)
public class DeveloperPlugin extends Plugin {
	public static final ResourcePath MODEL_EXPORTS = Props.getFile(
		"rlhd.model-exports-path", () -> path("..", "model-exports"));

	@Inject
	private ClientThread clientThread;

	@Inject
	private PluginManager pluginManager;

	@Inject
	private DeveloperConfig config;

	private static final Class<?>[] TOOLS = {
			ModelExporter.class,
			ModelImporter.class
	};

	private final List<DeveloperTool> tools = new ArrayList<>();

	// From 117 HD's injector, so it works with the running 117 HD's renderer, scene & managers
	@Nullable
	private volatile SpawnerTools spawnerTools;

	@Provides
	DeveloperConfig provideConfig(ConfigManager configManager) {
		return configManager.getConfig(DeveloperConfig.class);
	}

	@Override
	protected void startUp() {
		clientThread.invoke(() -> {
			var optional = pluginManager.getPlugins().stream()
				.filter(p -> p instanceof HdPlugin)
				.findFirst();
			if (optional.isEmpty())
				return false;

			injector = optional.get().getInjector();

			for (var toolClass : TOOLS) {
				try {
					DeveloperTool tool = (DeveloperTool) injector.getInstance(toolClass);
					tool.startUp();
					tools.add(tool);
				} catch (Throwable ex) {
					log.error("Failed to initialize devtool {}", toolClass, ex);
				}
			}

			var spawner = injector.getInstance(SpawnerTools.class);
			spawnerTools = spawner;
			if (config.spawner())
				spawner.startUp();

			return true;
		});
	}

	@Override
	protected void shutDown() {
		var spawner = spawnerTools;
		spawnerTools = null;
		if (spawner != null)
			spawner.shutDown();

		clientThread.invoke(() -> {
			for (var tool : tools) {
				try {
					tool.shutdown();
				} catch (Throwable ex) {
					log.error("Failed to cleanly destroy devtool {}", tool.getClass(), ex);
				}
			}
			tools.clear();
		});
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event) {
		if (!event.getGroup().equals(DeveloperConfig.CONFIG_GROUP) || !event.getKey().equals(DeveloperConfig.KEY_SPAWNER))
			return;
		var spawner = spawnerTools;
		if (spawner == null)
			return;
		if (config.spawner()) {
			spawner.startUp();
		} else {
			spawner.shutDown();
		}
	}
}
