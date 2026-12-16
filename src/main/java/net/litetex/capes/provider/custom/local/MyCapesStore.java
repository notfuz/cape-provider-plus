package net.litetex.capes.provider.custom.local;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;

import net.litetex.capes.Capes;
import net.litetex.capes.provider.CapeProvider;
import net.litetex.capes.provider.suppliers.SimpleFilesystemProviders;
import net.minecraft.util.StringUtil;


/**
 * Manages the capes of the "My Capes" menu.
 * <p>
 * Every cape lives in its own directory below {@code config/cape-provider/simple-custom/<name>/} and is therefore
 * picked up by {@link SimpleFilesystemProviders} as well (also after a restart):
 * <ul>
 *     <li>{@code cape.png} or {@code cape.gif}</li>
 *     <li>{@code name.txt} - display name</li>
 *     <li>{@code owners.txt} - only the player that added the cape sees it</li>
 * </ul>
 */
public final class MyCapesStore
{
	private static final Logger LOG = LoggerFactory.getLogger(MyCapesStore.class);
	
	public static final String SIMPLE_CUSTOM_DIR = "simple-custom";
	public static final String PROVIDER_ID_PREFIX = "local-simple-fs-";
	
	private static final int MAX_DIR_NAME_LENGTH = 40;
	
	public record Entry(String dirName, String displayName, boolean animated)
	{
		public String providerId()
		{
			return MyCapesStore.providerId(this.dirName);
		}
	}
	
	
	public static String providerId(final String dirName)
	{
		return PROVIDER_ID_PREFIX + dirName.toLowerCase(Locale.ROOT);
	}
	
	public static Path baseDir(final Capes capes)
	{
		return capes.configDir().resolve(SIMPLE_CUSTOM_DIR);
	}
	
	public static boolean isSupportedCape(final byte[] data)
	{
		return isPng(data) || isGif(data);
	}
	
	@SuppressWarnings("checkstyle:MagicNumber")
	private static boolean isPng(final byte[] data)
	{
		return data.length >= 8
			&& (data[0] & 0xFF) == 0x89
			&& data[1] == 'P'
			&& data[2] == 'N'
			&& data[3] == 'G';
	}
	
	private static boolean isGif(final byte[] data)
	{
		return data.length > 6
			&& data[0] == 'G'
			&& data[1] == 'I'
			&& data[2] == 'F'
			&& data[3] == '8';
	}
	
	public static List<Entry> list(final Capes capes)
	{
		final Path baseDir = baseDir(capes);
		if(!Files.isDirectory(baseDir))
		{
			return List.of();
		}
		
		try(final Stream<Path> stream = Files.list(baseDir))
		{
			return stream
				.filter(Files::isDirectory)
				.map(dir -> {
					final boolean png = Files.exists(dir.resolve(SimpleFilesystemProviders.CAPE_FILE_NAME));
					final boolean gif = Files.exists(dir.resolve(SimpleFilesystemProviders.ANIMATED_CAPE_FILE_NAME));
					if(!png && !gif)
					{
						return null;
					}
					final String dirName = dir.getFileName().toString();
					return new Entry(
						dirName,
						SimpleFilesystemProviders.getNameOverride(dir).orElse(dirName),
						!png);
				})
				.filter(Objects::nonNull)
				.sorted(Comparator.comparing(e -> e.displayName().toLowerCase(Locale.ROOT)))
				.toList();
		}
		catch(final IOException ioe)
		{
			LOG.warn("Failed to list my capes", ioe);
			return List.of();
		}
	}
	
	/**
	 * Copies the cape file into its own directory and registers it as provider.
	 */
	public static Entry importCape(
		final Capes capes,
		final Path source,
		final String displayName,
		final GameProfile owner) throws IOException
	{
		if(!Files.isRegularFile(source))
		{
			throw new IOException("Not a file: " + source.getFileName());
		}
		if(Files.size(source) > CapeProvider.DEFAULT_MAX_DOWNLOAD_BYTES)
		{
			throw new IOException("File is too big (max. " + CapeProvider.DEFAULT_MAX_DOWNLOAD_BYTES / 1_000_000 + " MB)");
		}
		
		return importCapeBytes(
			capes,
			Files.readAllBytes(source),
			displayName == null || displayName.isBlank()
				? stripExtension(source.getFileName().toString())
				: displayName,
			owner);
	}
	
	/**
	 * Stores the cape data in its own directory and registers it as provider.
	 */
	public static Entry importCapeBytes(
		final Capes capes,
		final byte[] data,
		final String displayName,
		final GameProfile owner) throws IOException
	{
		final boolean gif = isGif(data);
		if(!gif && !isPng(data))
		{
			throw new IOException("Unsupported file - only .png and .gif capes are supported");
		}
		validateImage(data, gif);
		
		final String cleanName = displayName == null || displayName.isBlank() ? "cape" : displayName.trim();
		
		final Path baseDir = baseDir(capes);
		Files.createDirectories(baseDir);
		final String dirName = findFreeDirName(baseDir, cleanName);
		final Path dir = baseDir.resolve(dirName);
		Files.createDirectory(dir);
		
		try
		{
			Files.write(
				dir.resolve(gif
					? SimpleFilesystemProviders.ANIMATED_CAPE_FILE_NAME
					: SimpleFilesystemProviders.CAPE_FILE_NAME),
				data);
			Files.writeString(dir.resolve(SimpleFilesystemProviders.NAME_FILE_NAME), cleanName, StandardCharsets.UTF_8);
			writeOwners(dir, owner);
		}
		catch(final IOException | RuntimeException ex)
		{
			deleteFiles(dir);
			throw ex;
		}
		
		return registerFromDir(capes, dirName, dir);
	}
	
	/**
	 * Blocking! Downloads a cape from a link. GitHub "blob" links are converted to raw links.
	 */
	public static byte[] download(final String link) throws IOException, InterruptedException
	{
		final URI uri;
		try
		{
			uri = URI.create(toDirectLink(link.trim()));
		}
		catch(final IllegalArgumentException iae)
		{
			throw new IOException("Invalid link");
		}
		if(!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme()))
		{
			throw new IOException("Only http(s) links are supported");
		}
		
		try(final HttpClient client = HttpClient.newBuilder()
			.followRedirects(HttpClient.Redirect.NORMAL)
			.connectTimeout(Duration.ofSeconds(10))
			.build())
		{
			final HttpResponse<InputStream> response = client.send(
				HttpRequest.newBuilder(uri)
					.timeout(Duration.ofSeconds(20))
					.header("User-Agent", "CP")
					.GET()
					.build(),
				HttpResponse.BodyHandlers.ofInputStream());
			if(response.statusCode() / 100 != 2)
			{
				throw new IOException("Download failed: HTTP " + response.statusCode());
			}
			try(final InputStream in = response.body())
			{
				final byte[] data = in.readNBytes(CapeProvider.DEFAULT_MAX_DOWNLOAD_BYTES + 1);
				if(data.length > CapeProvider.DEFAULT_MAX_DOWNLOAD_BYTES)
				{
					throw new IOException("File is too big (max. " + CapeProvider.DEFAULT_MAX_DOWNLOAD_BYTES / 1_000_000 + " MB)");
				}
				return data;
			}
		}
	}
	
	static String toDirectLink(final String link)
	{
		// https://github.com/<user>/<repo>/blob/<branch>/<path> -> raw.githubusercontent.com
		final String prefix = "https://github.com/";
		if(link.startsWith(prefix) && link.contains("/blob/"))
		{
			return "https://raw.githubusercontent.com/" + link.substring(prefix.length()).replace("/blob/", "/");
		}
		return link;
	}
	
	/**
	 * Name suggestion from the last part of the link
	 */
	public static String nameFromLink(final String link)
	{
		try
		{
			final String path = URI.create(link.trim()).getPath();
			if(path != null && !path.isBlank())
			{
				final String last = path.substring(path.lastIndexOf('/') + 1);
				final String stripped = stripExtension(last);
				if(!stripped.isBlank())
				{
					return stripped;
				}
			}
		}
		catch(final IllegalArgumentException ignored)
		{
			// Use default
		}
		return "cape";
	}
	
	private static void validateImage(final byte[] data, final boolean gif) throws IOException
	{
		if(gif)
		{
			final BufferedImage image = ImageIO.read(new ByteArrayInputStream(data));
			if(image == null)
			{
				throw new IOException("The GIF can't be read");
			}
			return;
		}
		
		try(final NativeImage ignored = NativeImage.read(data))
		{
			// Only checking that it's readable
		}
	}
	
	private static void writeOwners(final Path dir, final GameProfile owner) throws IOException
	{
		final List<String> lines = new ArrayList<>();
		lines.add("# Only the player that added this cape sees it");
		if(owner != null)
		{
			lines.add(owner.id().toString());
			if(StringUtil.isValidPlayerName(owner.name()))
			{
				lines.add(owner.name());
			}
		}
		Files.write(dir.resolve(SimpleFilesystemProviders.OWNER_FILE_NAME), lines, StandardCharsets.UTF_8);
	}
	
	private static Entry registerFromDir(final Capes capes, final String dirName, final Path dir) throws IOException
	{
		final LocalCustomProviderConfig config = SimpleFilesystemProviders.tryCreate(
			providerId(dirName),
			dirName,
			dir);
		if(config == null)
		{
			throw new IOException("Failed to load the cape that was just added");
		}
		capes.registerProvider(new LocalCustomProvider(config));
		
		return new Entry(
			dirName,
			SimpleFilesystemProviders.getNameOverride(dir).orElse(dirName),
			!Files.exists(dir.resolve(SimpleFilesystemProviders.CAPE_FILE_NAME)));
	}
	
	private static String stripExtension(final String fileName)
	{
		final int dot = fileName.lastIndexOf('.');
		return dot > 0 ? fileName.substring(0, dot) : fileName;
	}
	
	/**
	 * Directory names have to be alphanumeric (see {@link SimpleFilesystemProviders}) and unique (case-insensitive).
	 */
	static String findFreeDirName(final Path baseDir, final String displayName) throws IOException
	{
		String base = displayName.chars()
			.filter(c -> c < 128 && Character.isLetterOrDigit(c))
			.collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
			.toString()
			.toLowerCase(Locale.ROOT);
		if(base.isEmpty())
		{
			base = "cape";
		}
		if(base.length() > MAX_DIR_NAME_LENGTH)
		{
			base = base.substring(0, MAX_DIR_NAME_LENGTH);
		}
		
		final Set<String> existing;
		try(final Stream<Path> stream = Files.list(baseDir))
		{
			existing = stream
				.map(p -> p.getFileName().toString().toLowerCase(Locale.ROOT))
				.collect(Collectors.toSet());
		}
		
		String candidate = base;
		for(int i = 2; existing.contains(candidate); i++)
		{
			candidate = base + i;
		}
		return candidate;
	}
	
	/**
	 * Short human readable info (size, frames, file size) - also useful for debugging HD/animated capes.
	 */
	public static String describe(final Capes capes, final Entry entry)
	{
		final Path dir = baseDir(capes).resolve(entry.dirName());
		final Path file = dir.resolve(entry.animated()
			? SimpleFilesystemProviders.ANIMATED_CAPE_FILE_NAME
			: SimpleFilesystemProviders.CAPE_FILE_NAME);
		try
		{
			final byte[] data = Files.readAllBytes(file);
			final String size = String.format(Locale.ROOT, "%.1f MB", data.length / 1_000_000.0);
			if(isPng(data))
			{
				// IHDR: width/height are big endian ints at offset 16 and 20
				final int width = ((data[16] & 0xFF) << 24) | ((data[17] & 0xFF) << 16)
					| ((data[18] & 0xFF) << 8) | (data[19] & 0xFF);
				final int height = ((data[20] & 0xFF) << 24) | ((data[21] & 0xFF) << 16)
					| ((data[22] & 0xFF) << 8) | (data[23] & 0xFF);
				return width + "x" + height + " PNG, " + size;
			}
			
			final var reader = ImageIO.getImageReadersBySuffix("GIF").next();
			try(final var in = ImageIO.createImageInputStream(new ByteArrayInputStream(data)))
			{
				reader.setInput(in);
				return reader.getWidth(0) + "x" + reader.getHeight(0)
					+ " GIF, " + reader.getNumImages(true) + " frames, " + size;
			}
			finally
			{
				reader.dispose();
			}
		}
		catch(final IOException | RuntimeException ex)
		{
			LOG.debug("Failed to describe {}", entry, ex);
			return "unreadable";
		}
	}
	
	/**
	 * Makes the cape the preferred one (first provider) and disables all other my-capes
	 */
	public static void equip(final Capes capes, final Entry entry)
	{
		final List<String> ids = new ArrayList<>(capes.config().getActiveProviderIds());
		ids.removeAll(list(capes).stream().map(Entry::providerId).toList());
		ids.addFirst(entry.providerId());
		capes.config().setActiveProviderIds(ids);
		capes.saveConfigAndMarkRefresh();
	}
	
	public static void unequipAll(final Capes capes)
	{
		final List<String> ids = new ArrayList<>(capes.config().getActiveProviderIds());
		if(ids.removeAll(list(capes).stream().map(Entry::providerId).toList()))
		{
			capes.config().setActiveProviderIds(ids);
			capes.saveConfigAndMarkRefresh();
		}
	}
	
	public static boolean isEquipped(final Capes capes, final Entry entry)
	{
		return capes.config().getActiveProviderIds().contains(entry.providerId());
	}
	
	/**
	 * Only removes the files that belong to a cape; additional (user) files are kept.
	 */
	public static void delete(final Capes capes, final Entry entry) throws IOException
	{
		final Path dir = baseDir(capes).resolve(entry.dirName());
		deleteFiles(dir);
		capes.unregisterProvider(entry.providerId());
		capes.saveConfigAndMarkRefresh();
	}
	
	private static void deleteFiles(final Path dir)
	{
		for(final String file : List.of(
			SimpleFilesystemProviders.CAPE_FILE_NAME,
			SimpleFilesystemProviders.ANIMATED_CAPE_FILE_NAME,
			SimpleFilesystemProviders.NAME_FILE_NAME,
			SimpleFilesystemProviders.OWNER_FILE_NAME))
		{
			try
			{
				Files.deleteIfExists(dir.resolve(file));
			}
			catch(final IOException ioe)
			{
				LOG.warn("Failed to delete {} in {}", file, dir, ioe);
			}
		}
		try
		{
			// Only succeeds if the directory is empty
			Files.deleteIfExists(dir);
		}
		catch(final IOException ioe)
		{
			LOG.debug("Directory {} not removed (not empty)", dir);
		}
	}
	
	private MyCapesStore()
	{
	}
}
