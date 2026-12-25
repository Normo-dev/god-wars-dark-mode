package com.godwarsdarkmode;

import com.google.inject.Provides;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.PreMapLoad;
import net.runelite.api.hooks.DrawCallbacks;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

@PluginDescriptor(
	name = "God Wars Dark Mode",
	description = "Darkens bright snow, ice and scenery in God Wars Dungeon",
	tags = {"gwd", "snow", "ice", "brightness", "grey", "gray", "nex", "117hd"}
)
public class GodWarsDarkModePlugin extends Plugin
{
	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private GodWarsDarkModeConfig config;

	private final DungeonTerrain terrain = new DungeonTerrain();
	private volatile int darkness;
	private volatile boolean hd;
	private int reloadTicks;

	@Provides
	GodWarsDarkModeConfig provideConfig(ConfigManager manager)
	{
		return manager.getConfig(GodWarsDarkModeConfig.class);
	}

	@Override
	protected void startUp()
	{
		darkness = config.darkness();
		clientThread.invokeLater(() ->
		{
			hd = using117Hd();
			reloadDungeon();
		});
	}

	@Override
	protected void shutDown()
	{
		darkness = 0;
		clientThread.invokeLater(() ->
		{
			terrain.restoreScenery();
			reloadDungeon();
		});
	}

	@Subscribe
	public void onPreMapLoad(PreMapLoad event)
	{
		// The map loader runs on a worker thread. Only touch the incoming scene.
		if (event.getWorldView().isTopLevel())
		{
			terrain.shade(event.getScene(), darkness, hd);
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (GodWarsDarkModeConfig.GROUP.equals(event.getGroup()))
		{
			darkness = config.darkness();
			// Coalesce slider changes before rebuilding the scene and GPU buffers.
			clientThread.invokeLater(() -> reloadTicks = 2);
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		// HD can finish starting after us, or be toggled while inside a boss room.
		boolean active = using117Hd();
		if (active != hd)
		{
			hd = active;
			reloadDungeon();
			return;
		}
		if (reloadTicks > 0 && --reloadTicks == 0)
		{
			reloadDungeon();
		}
	}

	private boolean using117Hd()
	{
		// Both the zone and legacy renderers live in 117 HD's plugin classloader.
		// Check the active renderer without linking the plugin to an HD release.
		DrawCallbacks renderer = client.getDrawCallbacks();
		return renderer != null && renderer.getClass().getName().startsWith("rs117.hd.");
	}

	private void reloadDungeon()
	{
		reloadTicks = 0;
		if (client.getGameState() == GameState.LOGGED_IN
			&& DungeonTerrain.containsDungeon(client.getTopLevelWorldView().getScene()))
		{
			client.setGameState(GameState.LOADING);
		}
	}
}
