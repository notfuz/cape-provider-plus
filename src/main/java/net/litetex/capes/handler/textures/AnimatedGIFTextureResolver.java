package net.litetex.capes.handler.textures;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;

import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mojang.blaze3d.platform.NativeImage;

import net.litetex.capes.handler.AnimatedNativeImageContainer;
import net.litetex.capes.util.CapeDebug;


/**
 * Decodes animated GIFs.
 * <p>
 * Sources:
 * <ul>
 *     <li>
 *         <a href="https://stackoverflow.com/questions/8933893/convert-each-animated-gif-frame-to-a-separate-bufferedimage">Overall idea from StackOverflow</a>
 *     </li>
 *     <li>
 *         <a href="https://github.com/dragon66/icafe/blob/290893b49c258ef83a646a8818770ba708e06baf/src/com/icafe4j/image/reader/GIFReader.java#L201">icafe4j's GIFReader</a>
 *     </li>
 * </ul>
 * </p>
 *
 * NOTE: Best effort - might not work with all GIFs
 */
public class AnimatedGIFTextureResolver implements TextureResolver
{
	private static final Logger LOG = LoggerFactory.getLogger(AnimatedGIFTextureResolver.class);
	
	public static final String ID = "gif";
	// 10 centiseconds
	private static final int DEFAULT_DELAY_CS = 10;
	
	@Override
	public String id()
	{
		return ID;
	}
	
	@Override
	public boolean animated()
	{
		return true;
	}
	
	@SuppressWarnings("checkstyle:MagicNumber")
	@Override
	public ResolvedTextureData resolve(final byte[] imageData, final boolean shouldOnlyResolveFirstFrame)
		throws IOException
	{
		final ImageReader reader = ImageIO.getImageReadersBySuffix("GIF").next();
		try(final ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(imageData)))
		{
			reader.setInput(in);
			int numImages = reader.getNumImages(true);
			if(shouldOnlyResolveFirstFrame)
			{
				numImages = Math.min(1, numImages);
			}
			
			final MetadataInfo metadataInfo = this.resolveMetaDataInfo(reader.getStreamMetadata());
			
			final int gifWidth = metadataInfo.logicalScreenWidth() > 0
				? metadataInfo.logicalScreenWidth()
				: reader.getWidth(0);
			final int gifHeight = metadataInfo.logicalScreenHeight() > 0
				? metadataInfo.logicalScreenHeight()
				: reader.getHeight(0);
			CapeLimits.checkDimensions(gifWidth, gifHeight);
			
			// Frames live twice in RAM while decoding (BufferedImage + NativeImage) - don't blow it up
			final int sheetWidth = CapeLimits.sheetWidthFor(gifWidth, gifHeight);
			final long frameBytes = (long)sheetWidth * (sheetWidth / 2) * 4 * 2;
			final int maxFrames = (int)Math.max(1, CapeLimits.MAX_ANIMATION_BYTES / frameBytes);
			if(numImages > maxFrames)
			{
				LOG.warn(
					"GIF has {} frames at {}x{}; only using the first {} to stay below the memory limit",
					numImages,
					gifWidth,
					gifHeight,
					maxFrames);
				numImages = maxFrames;
			}
			CapeDebug.log("Resolved GIF cape {}x{}, {} frames, sheet {}x{}",
				gifWidth, gifHeight, numImages, sheetWidth, sheetWidth / 2);
			
			final List<ImageFrame> imageFrames = this.resolveFrames(reader, metadataInfo, numImages);
			
			final boolean hasElytra = imageFrames.stream()
				.findFirst()
				.map(ImageFrame::image)
				.map(img -> Math.floorDiv(img.getWidth(), img.getHeight()) == 2)
				.orElse(false);
			
			return new AnimatedResolvedTextureData(
				imageFrames
					.stream()
					.map(imageFrame -> {
						final BufferedImage image = imageFrame.image();
						final int width = image.getWidth();
						final int height = image.getHeight();
						
						// Capes are laid out on a 64x32 sheet (or a power of two multiple of it)
						int frameSheetW = 64;
						int frameSheetH = 32;
						while(frameSheetW < width || frameSheetH < height)
						{
							frameSheetW *= 2;
							frameSheetH *= 2;
						}
						
						final NativeImage frame = new NativeImage(frameSheetW, frameSheetH, true);
						for(int x = 0; x < width; x++)
						{
							for(int y = 0; y < height; y++)
							{
								frame.setPixel(x, y, image.getRGB(x, y));
							}
						}
						return new AnimatedNativeImageContainer(frame, imageFrame.delay() * 10);
					})
					.toList(),
				hasElytra);
		}
		finally
		{
			reader.dispose();
		}
	}
	
	@SuppressWarnings({"checkstyle:MagicNumber", "PMD.CognitiveComplexity"})
	protected MetadataInfo resolveMetaDataInfo(final IIOMetadata metadata)
	{
		if(metadata == null)
		{
			return new MetadataInfo(-1, -1, null);
		}
		
		int width = -1;
		int height = -1;
		Color backgroundColor = null;
		
		final IIOMetadataNode globalRoot =
			(IIOMetadataNode)metadata.getAsTree(metadata.getNativeMetadataFormatName());
		
		final NodeList globalScreeDescriptor = globalRoot.getElementsByTagName("LogicalScreenDescriptor");
		if(globalScreeDescriptor.getLength() > 0)
		{
			final IIOMetadataNode screenDescriptor = (IIOMetadataNode)globalScreeDescriptor.item(0);
			if(screenDescriptor != null)
			{
				width = Integer.parseInt(screenDescriptor.getAttribute("logicalScreenWidth"));
				height = Integer.parseInt(screenDescriptor.getAttribute("logicalScreenHeight"));
			}
		}
		
		final NodeList globalColorTable = globalRoot.getElementsByTagName("GlobalColorTable");
		if(globalColorTable.getLength() > 0)
		{
			final IIOMetadataNode colorTable = (IIOMetadataNode)globalColorTable.item(0);
			if(colorTable != null)
			{
				final String bgIndex = colorTable.getAttribute("backgroundColorIndex");
				
				IIOMetadataNode colorEntry = (IIOMetadataNode)colorTable.getFirstChild();
				for(int safeGuard = 0; colorEntry != null && safeGuard < 1_000_000; safeGuard++)
				{
					if(colorEntry.getAttribute("index").equals(bgIndex))
					{
						final int red = Integer.parseInt(colorEntry.getAttribute("red"));
						final int green = Integer.parseInt(colorEntry.getAttribute("green"));
						final int blue = Integer.parseInt(colorEntry.getAttribute("blue"));
						
						backgroundColor = new Color(red, green, blue);
						break;
					}
					
					colorEntry = (IIOMetadataNode)colorEntry.getNextSibling();
				}
			}
		}
		return new MetadataInfo(width, height, backgroundColor);
	}
	
	protected List<ImageFrame> resolveFrames(
		final ImageReader reader,
		final MetadataInfo metadataInfo,
		final int numImages) throws IOException
	{
		final int logicalScreenWidth = metadataInfo.logicalScreenWidth();
		final int logicalScreenHeight = metadataInfo.logicalScreenHeight();
		
		BufferedImage baseImage = null;
		
		final List<ImageFrame> frames = new ArrayList<>(numImages);
		for(int frameIndex = 0; frameIndex < numImages; frameIndex++)
		{
			final BufferedImage image = reader.read(frameIndex);
			
			final int width = image.getWidth();
			final int height = image.getHeight();
			
			final int maxWidth = Math.min(width, logicalScreenWidth);
			final int maxHeight = Math.min(height, logicalScreenHeight);
			if(baseImage == null)
			{
				baseImage = new BufferedImage(logicalScreenWidth, logicalScreenHeight, BufferedImage.TYPE_INT_ARGB);
			}
			
			final FrameMetaData frameMetaData = this.resolveFrameMetaData(reader, frameIndex);
			final int imageX = frameMetaData.x();
			final int imageY = frameMetaData.y();
			
			final Rectangle area = new Rectangle(imageX, imageY, maxWidth, maxHeight);
			
			// Create a backup bufferedImage from the base image for the area of the current frame
			final BufferedImage backup = new BufferedImage(maxWidth, maxHeight, BufferedImage.TYPE_INT_ARGB);
			backup.setData(baseImage.getData(area));
			
			// Draw this frame to the base
			final Graphics2D g = baseImage.createGraphics();
			g.drawImage(image, imageX, imageY, null);
			
			// We need to clone the base image since we are going to dispose it later according to the disposal method
			final BufferedImage clone =
				new BufferedImage(logicalScreenWidth, logicalScreenHeight, BufferedImage.TYPE_INT_ARGB);
			clone.setData(baseImage.getData());
			
			if("restoreToBackgroundColor".equals(frameMetaData.disposal()))
			{
				final Composite oldComposite = g.getComposite();
				g.setComposite(AlphaComposite.Clear);
				g.fillRect(imageX, imageY, width, height);
				g.setComposite(oldComposite);
			}
			else if("restoreToPrevious".equals(frameMetaData.disposal()))
			{
				final Composite oldComposite = g.getComposite();
				g.setComposite(AlphaComposite.Src);
				g.drawImage(backup, imageX, imageY, null);
				g.setComposite(oldComposite);
			}
			g.dispose();
			
			frames.add(new ImageFrame(clone, frameMetaData.delay()));
		}
		return frames;
	}
	
	protected FrameMetaData resolveFrameMetaData(final ImageReader reader, final int frameIndex) throws IOException
	{
		final IIOMetadataNode root =
			(IIOMetadataNode)reader.getImageMetadata(frameIndex).getAsTree("javax_imageio_gif_image_1.0");
		// Single-frame/simple GIFs don't have to contain a GraphicControlExtension
		final IIOMetadataNode gce = (IIOMetadataNode)root.getElementsByTagName("GraphicControlExtension").item(0);
		int delay = DEFAULT_DELAY_CS;
		String disposal = "none";
		if(gce != null)
		{
			delay = Integer.parseInt(gce.getAttribute("delayTime"));
			disposal = gce.getAttribute("disposalMethod");
		}
		// Browsers treat 0/1 as "unspecified" and use 10cs; otherwise the animation would run unbearably fast
		if(delay <= 1)
		{
			delay = DEFAULT_DELAY_CS;
		}
		final NodeList children = root.getChildNodes();
		int x = 0;
		int y = 0;
		for(int nodeIndex = 0; nodeIndex < children.getLength(); nodeIndex++)
		{
			final Node nodeItem = children.item(nodeIndex);
			
			if("ImageDescriptor".equals(nodeItem.getNodeName()))
			{
				final NamedNodeMap map = nodeItem.getAttributes();
				
				x = Integer.parseInt(map.getNamedItem("imageLeftPosition").getNodeValue());
				y = Integer.parseInt(map.getNamedItem("imageTopPosition").getNodeValue());
			}
		}
		return new FrameMetaData(x, y, delay, disposal);
	}
	
	protected record FrameMetaData(int x, int y, int delay, String disposal)
	{
	}
	
	
	protected record MetadataInfo(int logicalScreenWidth, int logicalScreenHeight, Color backgroundColor)
	{
	}
	
	
	protected record ImageFrame(BufferedImage image, int delay)
	{
	}
}
