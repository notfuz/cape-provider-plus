package net.litetex.capes.menu.provider;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.Blaze3D;

import net.litetex.capes.Capes;
import net.litetex.capes.provider.CapeProvider;
import net.litetex.capes.provider.custom.local.MyCapesStore;
import net.litetex.capes.ui.playerpreview.PreviewPlayerScreen;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.ScrollableLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;


/**
 * "My Capes": drop a .png/.gif cape onto the window, name it and it is stored in
 * {@code config/cape-provider/simple-custom/<name>/}. Click a cape to wear it.
 */
@SuppressWarnings("checkstyle:MagicNumber")
public class MyCapesScreen extends PreviewPlayerScreen<ViewModel>
{
	private static final Logger LOG = LoggerFactory.getLogger(MyCapesScreen.class);
	
	private static final int DELETE_BUTTON_WIDTH = 24;
	
	private final LinearLayout contentLayout = LinearLayout.vertical().spacing(5);
	
	private final MultiLineTextWidget lblDropHint;
	private final EditBox txtName;
	private final Button btnAdd;
	private final EditBox txtUrl;
	private final Button btnAddUrl;
	private final Button btnOpenFolder;
	private final MultiLineTextWidget lblStatus;
	private final MultiLineTextWidget lblCapes;
	private final Button btnUnequip;
	
	private final List<CapeRow> capeRows = new ArrayList<>();
	
	private ScrollableLayout scrollableLayout;
	
	private Path pendingFile;
	private String pendingDeleteDirName;
	private boolean changedCapes;
	
	public MyCapesScreen(final Minecraft client, final Screen lastScreen)
	{
		this(client, lastScreen, null);
	}
	
	private MyCapesScreen(final Minecraft client, final Screen lastScreen, @Nullable final Component status)
	{
		super(client, lastScreen, "My Capes", new ViewModel());
		
		this.lblDropHint = new MultiLineTextWidget(
			Component.literal("Drag and drop a cape file (.png or animated .gif) into this window, or paste a link below"),
			this.font);
		this.contentLayout.addChild(this.lblDropHint);
		
		this.txtName = new EditBox(this.font, 20, 20, Component.literal("Cape name"));
		this.txtName.setMaxLength(60);
		this.txtName.setHint(Component.literal("Name your cape"));
		this.contentLayout.addChild(this.txtName);
		
		this.btnAdd = Button.builder(Component.literal("Add cape"), _ -> this.addPendingCape()).build();
		this.btnAdd.active = false;
		this.contentLayout.addChild(this.btnAdd);
		
		this.txtUrl = new EditBox(this.font, 20, 20, Component.literal("Cape link"));
		this.txtUrl.setMaxLength(2000);
		this.txtUrl.setHint(Component.literal("Or paste a link to a .png/.gif (e.g. GitHub raw)"));
		this.contentLayout.addChild(this.txtUrl);
		
		this.btnAddUrl = Button.builder(Component.literal("Add from link"), _ -> this.addFromLink()).build();
		this.contentLayout.addChild(this.btnAddUrl);
		
		this.btnOpenFolder = Button.builder(
				Component.literal("Open capes folder"),
				_ -> this.openCapesFolder())
			.build();
		this.contentLayout.addChild(this.btnOpenFolder);
		
		this.lblStatus = new MultiLineTextWidget(status != null ? status : Component.empty(), this.font);
		this.contentLayout.addChild(this.lblStatus);
		
		this.lblCapes = new MultiLineTextWidget(Component.empty(), this.font);
		this.contentLayout.addChild(this.lblCapes);
		
		final Capes capes = Capes.instance();
		final List<MyCapesStore.Entry> entries = MyCapesStore.list(capes);
		this.lblCapes.setMessage(entries.isEmpty()
			? Component.literal("You have no capes yet").withStyle(ChatFormatting.GRAY)
			: Component.literal("Your capes (click to wear):"));
		
		this.btnUnequip = Button.builder(Component.literal("Don't use my capes"), _ -> this.unequipAll()).build();
		this.btnUnequip.active = entries.stream().anyMatch(e -> MyCapesStore.isEquipped(capes, e));
		this.contentLayout.addChild(this.btnUnequip);
		
		for(final MyCapesStore.Entry entry : entries)
		{
			final CapeRow row = new CapeRow(entry);
			this.capeRows.add(row);
			this.contentLayout.addChild(row.layout);
		}
	}
	
	// region Rows
	
	private class CapeRow
	{
		final MyCapesStore.Entry entry;
		final LinearLayout layout = LinearLayout.horizontal().spacing(4);
		final Button btnWear;
		final Button btnDelete;
		
		CapeRow(final MyCapesStore.Entry entry)
		{
			this.entry = entry;
			this.btnWear = Button.builder(this.wearLabel(), _ -> MyCapesScreen.this.wear(entry)).build();
			this.btnDelete = Button.builder(Component.literal("X"), _ -> MyCapesScreen.this.delete(entry)).build();
			this.layout.addChild(this.btnWear);
			this.layout.addChild(this.btnDelete);
		}
		
		Component wearLabel()
		{
			final boolean equipped = MyCapesStore.isEquipped(Capes.instance(), this.entry);
			final MutableComponent label = Component.literal(this.entry.displayName());
			if(equipped)
			{
				label.withStyle(ChatFormatting.GREEN);
			}
			if(this.entry.animated())
			{
				label.append(Component.literal(" [GIF]").withStyle(ChatFormatting.GRAY));
			}
			return label;
		}
		
		void refresh()
		{
			this.btnWear.setMessage(this.wearLabel());
			this.btnDelete.setMessage(this.entry.dirName().equals(MyCapesScreen.this.pendingDeleteDirName)
				? Component.literal("?").withStyle(ChatFormatting.RED)
				: Component.literal("X"));
		}
	}
	
	// endregion
	// region Layout
	
	@Override
	protected int initSelfManagedDrawableChildsDeterminePreviewX(final int contentY, final int contentWidth)
	{
		this.lblDropHint.setMaxWidth(contentWidth);
		this.txtName.setWidth(contentWidth);
		this.btnAdd.setWidth(contentWidth);
		this.txtUrl.setWidth(contentWidth);
		this.btnAddUrl.setWidth(contentWidth);
		this.btnOpenFolder.setWidth(contentWidth);
		this.lblStatus.setMaxWidth(contentWidth);
		this.lblCapes.setMaxWidth(contentWidth);
		this.btnUnequip.setWidth(contentWidth);
		for(final CapeRow row : this.capeRows)
		{
			// Reserve space for the scrollbar
			row.btnWear.setWidth(contentWidth - DELETE_BUTTON_WIDTH - 4 - 12);
			row.btnDelete.setWidth(DELETE_BUTTON_WIDTH);
		}
		
		this.scrollableLayout = new ScrollableLayout(
			this.minecraft,
			this.contentLayout,
			this.layout.getContentHeight(),
			ScrollableLayout.ReserveStrategy.RIGHT);
		this.scrollableLayout.visitWidgets(this::addSelfManagedDrawableChild);
		this.scrollableLayout.setPosition(DEFAULT_SPACING, contentY);
		this.scrollableLayout.arrangeElements();
		
		return DEFAULT_SPACING
			+ contentWidth
			+ DEFAULT_SPACING;
	}
	
	private void setStatus(final Component message)
	{
		this.lblStatus.setMessage(message);
		// Otherwise multi line text might be incorrectly aligned
		if(this.scrollableLayout != null)
		{
			this.scrollableLayout.arrangeElements();
		}
	}
	
	private static Component error(final String message)
	{
		return Component.literal(message).withStyle(ChatFormatting.RED);
	}
	
	/**
	 * Recreates the screen so that the list is up-to-date
	 */
	private void reopen(final Component status)
	{
		final MyCapesScreen screen = new MyCapesScreen(this.minecraft, this.lastScreen, status);
		screen.changedCapes = this.changedCapes;
		this.minecraft.setScreenAndShow(screen);
	}
	
	// endregion
	// region Actions
	
	@Override
	public void onFilesDrop(final List<Path> files)
	{
		if(files.isEmpty())
		{
			return;
		}
		
		final Path file = files.getFirst();
		try
		{
			if(!Files.isRegularFile(file))
			{
				throw new IOException("Not a file");
			}
			if(Files.size(file) > CapeProvider.DEFAULT_MAX_DOWNLOAD_BYTES)
			{
				throw new IOException("File is too big (max. "
					+ CapeProvider.DEFAULT_MAX_DOWNLOAD_BYTES / 1_000_000 + " MB)");
			}
			
			final byte[] header = new byte[16];
			try(final InputStream in = Files.newInputStream(file))
			{
				in.readNBytes(header, 0, header.length);
			}
			if(!MyCapesStore.isSupportedCape(header))
			{
				throw new IOException("Only .png and .gif capes are supported");
			}
		}
		catch(final IOException ioe)
		{
			this.pendingFile = null;
			this.btnAdd.active = false;
			this.setStatus(error("Can't use " + file.getFileName() + ": " + ioe.getMessage()));
			return;
		}
		
		this.pendingFile = file;
		final String fileName = file.getFileName().toString();
		final int dot = fileName.lastIndexOf('.');
		this.txtName.setValue(dot > 0 ? fileName.substring(0, dot) : fileName);
		this.btnAdd.active = true;
		this.setFocused(this.txtName);
		this.setStatus(Component.literal("Name your cape and press \"Add cape\"")
			.withStyle(ChatFormatting.YELLOW));
	}
	
	private void addPendingCape()
	{
		if(this.pendingFile == null)
		{
			return;
		}
		
		final Capes capes = Capes.instance();
		try
		{
			final MyCapesStore.Entry entry = MyCapesStore.importCape(
				capes,
				this.pendingFile,
				this.txtName.getValue(),
				this.minecraft.getGameProfile());
			MyCapesStore.equip(capes, entry);
			this.changedCapes = true;
			this.reopen(Component.literal("Added and wearing \"" + entry.displayName() + "\"")
				.withStyle(ChatFormatting.GREEN));
		}
		catch(final IOException | RuntimeException ex)
		{
			LOG.warn("Failed to add cape {}", this.pendingFile, ex);
			this.setStatus(error("Failed to add cape: " + ex.getMessage()));
		}
	}
	
	private void addFromLink()
	{
		final String link = this.txtUrl.getValue().trim();
		if(link.isEmpty())
		{
			this.setStatus(error("Paste a link first"));
			return;
		}
		
		final String typedName = this.txtName.getValue().trim();
		final String name = typedName.isEmpty() ? MyCapesStore.nameFromLink(link) : typedName;
		final Capes capes = Capes.instance();
		final GameProfile profile = this.minecraft.getGameProfile();
		
		this.btnAddUrl.active = false;
		this.setStatus(Component.literal("Downloading...").withStyle(ChatFormatting.YELLOW));
		
		CompletableFuture.supplyAsync(() -> {
			try
			{
				return MyCapesStore.download(link);
			}
			catch(final IOException ioe)
			{
				throw new CompletionException(ioe);
			}
			catch(final InterruptedException iex)
			{
				Thread.currentThread().interrupt();
				throw new CompletionException(iex);
			}
		}).whenComplete((data, ex) -> this.minecraft.execute(() -> {
			if(ex != null)
			{
				LOG.warn("Failed to download cape from {}", link, ex);
				final Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
				this.btnAddUrl.active = true;
				this.setStatus(error("Failed to download: " + cause.getMessage()));
				return;
			}
			
			try
			{
				final MyCapesStore.Entry entry = MyCapesStore.importCapeBytes(capes, data, name, profile);
				MyCapesStore.equip(capes, entry);
				this.changedCapes = true;
				this.reopen(Component.literal("Added and wearing \"" + entry.displayName() + "\"")
					.withStyle(ChatFormatting.GREEN));
			}
			catch(final IOException | RuntimeException ioe)
			{
				LOG.warn("Failed to add cape from {}", link, ioe);
				this.btnAddUrl.active = true;
				this.setStatus(error("Failed to add cape: " + ioe.getMessage()));
			}
		}));
	}
	
	private void wear(final MyCapesStore.Entry entry)
	{
		final Capes capes = Capes.instance();
		MyCapesStore.equip(capes, entry);
		this.changedCapes = true;
		this.pendingDeleteDirName = null;
		
		final CapeProvider provider = capes.getAllProviders().get(entry.providerId());
		this.viewModel.changeProviderTo(provider);
		
		this.capeRows.forEach(CapeRow::refresh);
		this.btnUnequip.active = true;
		this.setStatus(Component.literal("Wearing \"" + entry.displayName() + "\" ("
			+ MyCapesStore.describe(capes, entry) + ")").withStyle(ChatFormatting.GREEN));
	}
	
	private void unequipAll()
	{
		MyCapesStore.unequipAll(Capes.instance());
		this.changedCapes = true;
		this.viewModel.changeProviderTo(null);
		this.capeRows.forEach(CapeRow::refresh);
		this.btnUnequip.active = false;
		this.setStatus(Component.literal("Not using any of your capes").withStyle(ChatFormatting.GRAY));
	}
	
	private void delete(final MyCapesStore.Entry entry)
	{
		if(!entry.dirName().equals(this.pendingDeleteDirName))
		{
			// Ask for confirmation first
			this.pendingDeleteDirName = entry.dirName();
			this.capeRows.forEach(CapeRow::refresh);
			this.setStatus(Component.literal("Click X again to delete \"" + entry.displayName() + "\"")
				.withStyle(ChatFormatting.YELLOW));
			return;
		}
		
		try
		{
			MyCapesStore.delete(Capes.instance(), entry);
			this.changedCapes = true;
			this.reopen(Component.literal("Deleted \"" + entry.displayName() + "\"").withStyle(ChatFormatting.GRAY));
		}
		catch(final IOException | RuntimeException ex)
		{
			LOG.warn("Failed to delete cape {}", entry, ex);
			this.setStatus(error("Failed to delete cape: " + ex.getMessage()));
		}
	}
	
	private void openCapesFolder()
	{
		try
		{
			final Path dir = MyCapesStore.baseDir(Capes.instance());
			Files.createDirectories(dir);
			Blaze3D.openPath(dir);
		}
		catch(final IOException | RuntimeException ex)
		{
			LOG.warn("Failed to open capes folder", ex);
			this.setStatus(error("Failed to open folder: " + ex.getMessage()));
		}
	}
	
	// endregion
	
	@Override
	public void onClose()
	{
		super.onClose();
		Capes.instance().refreshIfMarked();
		
		if(this.changedCapes)
		{
			// Reset active providers for current PlayerHandler
			Capes.instance().playerCapeHandlerManager().onLoadTexture(this.minecraft.getGameProfile());
		}
	}
}
