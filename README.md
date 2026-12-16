# Cape Provider Plus

<img align="right" src="src/main/resources/assets/icon.png" width="192" />

**An all-in-one cape mod for Fabric.**

Cape Provider Plus brings together capes from multiple providers while giving you the ability to use your own custom capes. It supports animated GIFs, high-resolution textures up to 4096x2048, custom cape providers, and offline-mode servers.

Cape Provider Plus is a fork of [Cape Provider](https://github.com/litetex-oss/mcm-cape-provider) by litetex, which is itself a rework of the [Capes](https://github.com/CaelTheColher/Capes) mod.

It retains the original mod ID (`cape-provider`) and therefore replaces Cape Provider and Cape Provider X. Do not install these mods alongside Cape Provider Plus.

## Features

| Feature | Description |
|---|---|
| **Custom Capes** | Import your own `.png` and `.gif` capes through the My Capes menu. Drag and drop files, assign display names, switch between capes, and remove them whenever you like. |
| **Remote Capes** | Add capes directly from URLs. GitHub raw links and regular GitHub blob links are supported. |
| **Animated Capes** | GIF support across custom capes and cape providers, with additional handling for missing timing information, inconsistent animation speeds, and unusual dimensions. |
| **High-Resolution Capes** | Supports cape textures up to 4096x2048, including animated textures with memory limits to prevent excessive RAM usage. |
| **Multiple Providers** | Includes Mojang, OptiFine, MinecraftCapes, LabyMod, Cosmetica, Sneaky Capes, PiCapes, and SkinMC. Providers can be enabled, disabled, and reordered individually. |
| **Offline-Mode Support** | Cape rendering also works on offline-mode servers. Players are identified by username, and locally configured capes can be displayed for offline players. |
| **Debug Logging** | Optional diagnostic logging provides information about providers, texture resolution, image dimensions, and animation frames. |
| **Developer Support** | Supports simple local providers, configurable remote providers, mod-integrated capes, and a programmatic API. |

## Installation

1. Install [Fabric Loader](https://fabricmc.net/) and [Fabric API](https://modrinth.com/mod/fabric-api).
2. Download Cape Provider Plus and place the JAR file in your `mods` directory.
3. Launch Minecraft.
4. Open **Options → Skin Customization → Cape Options** or access the configuration through Mod Menu.
5. Open **My Capes** to import your own cape.

[Mod Menu](https://modrinth.com/mod/modmenu) and [YetAnotherConfigLib](https://modrinth.com/mod/yacl) are optional dependencies that provide an improved configuration experience.

## Configuration and Storage

Cape Provider Plus stores its configuration and custom cape files in:

```text
config/cape-provider/
├── config.json
└── simple-custom/
    └── <cape-name>/
        ├── cape.png
        ├── cape.gif
        ├── name.txt
        └── owners.txt
```

- `config.json` contains the mod's configuration and provider settings.
- `simple-custom/` contains locally configured cape providers.
- `cape.png` or `cape.gif` contains the cape texture.
- `name.txt` defines the cape's display name.
- `owners.txt` specifies which players can use the cape.

Custom capes imported through My Capes are automatically stored in this directory.

## High-Resolution and Animated Capes

Cape Provider Plus supports both standard and high-resolution cape textures, as well as animated GIFs.

### Texture Requirements

- Static PNG textures must follow the standard 64x32 cape layout or a scaled equivalent.
- Supported dimensions include 128x64, 256x128, 512x256, 1024x512, and 2048x1024.
- Classic 46x22 OptiFine capes are automatically adapted to the standard cape layout.
- Maximum texture dimensions are 4096x2048.
- Individual texture files must not exceed 32 MB.

Animated textures are subject to an additional memory limit of 256 MB for decoded animation frames. If an animation exceeds this limit, excess frames are discarded and a warning is written to the log.

For high-resolution animated capes, smaller frame counts are recommended. Stacked PNG sprite textures can also be used as an alternative to GIFs.

## Credits

**Cape Provider Plus**
- **notfuz** - Development, custom cape management, GIF and HD texture support, offline-mode support and project branding.

**Original projects and contributors**
- [litetex](https://github.com/litetex-oss) - Original Cape Provider project and foundational implementation.
- [Cael](https://github.com/CaelTheColher) and the [Capes contributors](https://github.com/CaelTheColher/Capes) - Original Capes mod.
- [xsyanic](https://github.com/xsyanic) - [Cape Provider X](https://github.com/picapes/cape-provider-x), including PiCapes and SkinMC provider integrations.

Licensed under [LGPL-2.1-or-later](LICENSE).

---

## Creating a Custom Cape Provider

Cape Provider Plus supports several approaches to adding custom cape providers. These range from simple local textures to remote providers and integrations implemented by other mods.

The following sections are ordered from the simplest approach to the most advanced.

### 1. Simple Local Provider

**Recommended for:**
- Players who want to add custom capes locally.
- Modpacks that distribute custom cape configurations.

The simplest way to create a cape provider is to place a cape texture inside the `config/cape-provider` directory.

Create a `cape.png` file in the directory, or use `cape.gif` for an animated cape.

The following optional files are also supported:

- `owners.txt` - Restricts the cape to specific player names or UUIDs. If omitted, the cape is available to everyone.
- `name.txt` - Sets a custom display name for the provider.

You can also use the **My Capes** interface to import and manage custom capes without manually creating these files.

For additional providers, create separate directories inside:

```text
config/cape-provider/simple-custom/
```

For example:

```text
config/cape-provider/simple-custom/my-custom-cape/
└── cape.png
```

### 2. Remote Provider Configuration

**Recommended for:**
- Players who want to retrieve capes from a remote URL.
- Developers hosting their own cape textures.

Remote providers can be configured through `config/cape-provider/config.json`.

Add an entry to the `remoteCustomProviders` section:

```jsonc
{
  "id": "cp1",
  "name": "CustomProvider1",
  "uriTemplate": "https://raw.githubusercontent.com/litetex-oss/mcm-cape-provider/refs/heads/dev/custom-cape-demo/uuid.png"
}
```

The URL template supports player-specific variables, allowing different players to receive different cape textures.

Supported variables include:

- `$id`
- `$name`
- `$idNoHyphen`
- `$uuid`

For example, the following configuration retrieves capes from SkinMC:

```jsonc
{
  "id": "skinmc",
  "name": "SkinMC",
  "uriTemplate": "https://skinmc.net/api/v1/skinmcCape/$id"
}
```

After editing the configuration, restart Minecraft and enable the provider in the cape settings.

For implementation details, see:
- [RemoteCustomProvider](https://github.com/litetex-oss/mcm-cape-provider/tree/dev/src/main/java/net/litetex/capes/provider/custom/remote/RemoteCustomProvider.java)
- [RemoteCustomProviderConfig](https://github.com/litetex-oss/mcm-cape-provider/tree/dev/src/main/java/net/litetex/capes/provider/custom/remote/RemoteCustomProviderConfig.java)

Texture resolvers can also be specified using the `textureResolverId` attribute.

### 3. Mod Integration

**Recommended for:**
- Mod developers who want to distribute capes for contributors, supporters, or community members.

Other Fabric mods can register custom cape providers through their resources and `fabric.mod.json` metadata.

This approach is similar to how [Mod Menu](https://github.com/TerraformersMC/ModMenu) handles mod metadata.

#### Local Provider (Recommended)

Local providers are the recommended approach because they do not require network communication.

To implement one:

1. Add the following metadata to your `fabric.mod.json`:

```json5
{
  "custom": {
    "cape": "Contributors"
  }
}
```

2. Create a `cape` directory inside your mod's resources.
3. Place your cape texture at `cape/cape.png`.
4. Create an `owners.txt` file containing the UUIDs or usernames of players who should receive the cape.

A more detailed configuration is also available:

```json5
{
  "custom": {
    "cape": {
      "name-extra": "Contributors",
      "owners": {
        "names": [
          "Notch"
        ]
      }
    }
  }
}
```

UUIDs can also be used instead of player names.

Cape Provider Plus uses this approach internally. Refer to its [fabric.mod.json](https://github.com/litetex-oss/mcm-cape-provider/tree/dev/src/main/resources/fabric.mod.json) and [cape resources](https://github.com/litetex-oss/mcm-cape-provider/tree/dev/src/main/resources/cape) for reference.

#### Remote Provider

Mods can also register remote cape providers directly through their metadata.

A basic implementation looks like this:

```json5
{
  "custom": {
    "cape": "https://raw.githubusercontent.com/litetex-oss/mcm-cape-provider/refs/heads/dev/custom-cape-demo/uuid.png"
  }
}
```

A more configurable implementation is available:

```json5
{
  "custom": {
    "cape": {
      "url": "https://example.org/textures/$uuid.png",
      "changeCapeUrl": "https://...",
      "rateLimitedReqPerSec": 20
    }
  }
}
```

The `url` field supports player-specific variables, including `$uuid`. The `rateLimitedReqPerSec` property controls the request rate and defaults to 20.

If using `$` in a URL template causes parsing issues, it can be escaped with `\` or replaced with `§`.

For further configuration options, see the remote provider documentation.

### 4. Programmatic Provider

For more advanced integrations, developers can implement a provider programmatically using the mod's API.

See the [Programmatic Provider documentation](https://github.com/litetex-oss/mcm-cape-provider/tree/dev/docs/PROGRAMMATIC_PROVIDER.md) for implementation details.

## Additional Information

### Texture Limits

Cape textures must not exceed the following limits:

| Property | Limit |
|---|---|
| Maximum dimensions | 4096x2048 |
| Maximum file size | 32 MB |
| Animated frame memory | 256 MB |

Textures exceeding the supported limits are ignored, with additional information available in the game log.

### Texture Resolvers

Cape Provider Plus includes several built-in texture resolvers for handling static and animated cape textures.

| Resolver ID | Animation | Format | Example |
|---|---|---|---|
| `default` / `null` | No | PNG | [Static cape](https://raw.githubusercontent.com/litetex-oss/mcm-cape-provider/refs/heads/dev/custom-cape-demo/uuid.png) |
| `sprite` | Yes | Stacked PNG | [Animated cape](https://raw.githubusercontent.com/litetex-oss/mcm-cape-provider/refs/heads/dev/custom-cape-demo/animated.png) |
| `gif` | Yes | GIF | [Animated GIF](https://raw.githubusercontent.com/litetex-oss/mcm-cape-provider/refs/heads/dev/custom-cape-demo/animated.gif) |

GIF textures are detected automatically through their file headers, so a resolver ID does not need to be specified.

Stacked PNG sprites generally use less memory than equivalent GIF animations and can be a better choice for more demanding textures.

Animated textures can also be paused or disabled through the mod's configuration.

<!-- modrinth_exclude.start -->

## Contributing

Contributions are welcome. See the [contributing guide](CONTRIBUTING.md) for information about development setup, project structure, and contribution guidelines.

<!-- modrinth_exclude.end -->