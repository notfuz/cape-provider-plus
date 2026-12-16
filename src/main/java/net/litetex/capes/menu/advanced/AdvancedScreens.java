package net.litetex.capes.menu.advanced;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;


/**
 * Opens the YetAnotherConfigLib based settings if the library is installed, otherwise the built-in screen.
 */
public final class AdvancedScreens
{
	private static final String YACL_MOD_ID = "yet_another_config_lib_v3";
	
	public static Screen create(final Screen parent)
	{
		if(FabricLoader.getInstance().isModLoaded(YACL_MOD_ID))
		{
			return YaclAdvancedScreen.create(parent);
		}
		return new AdvancedMenuScreen(parent, Minecraft.getInstance().options);
	}
	
	private AdvancedScreens()
	{
	}
}
