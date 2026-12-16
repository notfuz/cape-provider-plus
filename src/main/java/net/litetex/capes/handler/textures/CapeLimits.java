package net.litetex.capes.handler.textures;

import java.io.IOException;


/**
 * Protects against capes that would exhaust the GPU/RAM. 2K capes (2048x1024) are fine, 4K is the maximum.
 */
public final class CapeLimits
{
	/**
	 * Maximum width of the cape sheet (the sheet is always 2:1)
	 */
	public static final int MAX_SHEET_WIDTH = 4096;
	
	/**
	 * Maximum amount of RAM used by the frames of ONE animated cape
	 */
	public static final long MAX_ANIMATION_BYTES = 256L * 1024 * 1024;
	
	public static void checkDimensions(final int width, final int height) throws IOException
	{
		if(width <= 0 || height <= 0)
		{
			throw new IOException("Invalid cape size " + width + "x" + height);
		}
		if(width > MAX_SHEET_WIDTH || height > MAX_SHEET_WIDTH / 2)
		{
			throw new IOException("Cape is too big: " + width + "x" + height
				+ " (max. " + MAX_SHEET_WIDTH + "x" + MAX_SHEET_WIDTH / 2 + ")");
		}
	}
	
	/**
	 * @return the sheet width (64, 128, 256, ...) the image is placed on
	 */
	@SuppressWarnings("checkstyle:MagicNumber")
	public static int sheetWidthFor(final int width, final int height)
	{
		int sheetWidth = 64;
		int sheetHeight = 32;
		while(sheetWidth < width || sheetHeight < height)
		{
			sheetWidth *= 2;
			sheetHeight *= 2;
		}
		return sheetWidth;
	}
	
	private CapeLimits()
	{
	}
}
