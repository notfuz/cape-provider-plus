package net.litetex.capes.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.litetex.capes.Capes;


/**
 * Extra logging for troubleshooting. Enable it in the Advanced menu ("Debug logging") or with
 * {@code -Dcapeprovider.debug=true}. Messages end up in {@code logs/latest.log} prefixed with {@code [CP-DEBUG]}.
 */
public final class CapeDebug
{
	private static final Logger LOG = LoggerFactory.getLogger("CapeProvider");
	
	public static boolean enabled()
	{
		if(Boolean.getBoolean("capeprovider.debug"))
		{
			return true;
		}
		try
		{
			return Capes.instance().config().isDebugLogging();
		}
		catch(final RuntimeException ex)
		{
			return false;
		}
	}
	
	public static void log(final String message, final Object... args)
	{
		if(enabled())
		{
			LOG.info("[CP-DEBUG] " + message, args);
		}
	}
	
	private CapeDebug()
	{
	}
}
