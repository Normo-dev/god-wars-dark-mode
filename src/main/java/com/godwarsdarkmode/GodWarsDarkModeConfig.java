package com.godwarsdarkmode;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

@ConfigGroup(GodWarsDarkModeConfig.GROUP)
public interface GodWarsDarkModeConfig extends Config
{
	String GROUP = "godwarsdarkmode";

	@Range(min = 0, max = 90)
	@ConfigItem(
		keyName = "darkness",
		name = "Snow darkness",
		description = "Higher values make pale ground darker and greyer. Zero keeps the original colours."
	)
	default int darkness()
	{
		return 65;
	}
}
