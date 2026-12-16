# Cape Provider Plus - Online Cape Upload System

## Overview

The goal is to give players a way to upload and manage their own capes through a website or directly in Minecraft.

Players would be able to upload a cape using their Minecraft account, and other people using Cape Provider Plus would automatically be able to see it. This would essentially give the mod its own shared cape service without relying entirely on third-party providers.

**Current status:** Research and planning. Development has not started yet. Some technical details still need to be tested and confirmed before implementation.

## 1. Minecraft Account Verification

Before allowing someone to upload a cape, we need a reliable way to confirm that they actually own the Minecraft account they're uploading it for.

Fortunately, this doesn't require running a Minecraft server. We can use Mojang's existing session verification system through a regular HTTPS API.

The general idea is:

1. The mod requests a verification challenge from the API using `POST /v1/auth/challenge`. The API responds with a randomly generated `serverId`.
2. While logged into Minecraft, the mod uses the player's existing session to authenticate with Mojang through `minecraftSessionService.joinServer(profileId, accessToken, serverId)`.
3. The mod sends the username and original `serverId` back to our API through `POST /v1/auth/verify`.
4. The API checks Mojang's session service using `GET https://sessionserver.mojang.com/session/minecraft/hasJoined?username=<name>&serverId=<same>`.
5. If Mojang confirms the session, the API receives the player's profile and UUID, then issues a temporary authentication token tied to that account.

This is similar to what happens when joining an online-mode Minecraft server, except we handle the verification through our own API instead.

An important part of this approach is that the player's Minecraft access token never needs to leave the game client.

### Website Authentication

The website cannot perform the same verification itself because it doesn't have access to the player's Minecraft session.

Instead, the intended approach is to let the mod handle authentication and then pass a temporary login ticket to the website.

The process would look something like this:

- The player starts the authentication process in Minecraft.
- The mod completes the Mojang verification.
- The API generates a one-time website login ticket.
- The mod opens the website using a link such as `/login?ticket=...`.
- The website exchanges that ticket for a web session.

This would allow players to manage their capes through either the in-game interface or the website without having to enter their Minecraft credentials manually.

**Something to investigate:** Mojang's `hasJoined` endpoint may have IP-based rate limits. Since serverless platforms can share outbound IP addresses, we should avoid unnecessary verification requests and cache authentication sessions where appropriate.

## 2. Hosting and Infrastructure

One of the main goals is to keep hosting costs as low as possible, ideally without requiring a credit card just to get started.

Cloudflare looks like a promising option because it offers several services that could cover most of what this project needs.

| Component | Proposed service | Notes |
|---|---|---|
| API | Cloudflare Workers | Handles authentication, uploads, and cape lookups. The free plan advertises 100,000 requests per day. |
| Database | Cloudflare D1 | Stores account information, cape metadata, and other database records. |
| File storage | Workers KV or R2 | Stores uploaded cape textures. KV has storage limitations that may make it unsuitable for larger animated capes. |
| Website | Cloudflare Pages | Hosts the website and communicates with the API. |

These are initial suggestions rather than final decisions. Pricing, storage limits, and service requirements need to be checked before choosing the infrastructure.

In particular, we still need to confirm whether Cloudflare allows account creation and use of these free services without adding a payment method.

Other services worth looking into include:

- **Supabase:** Provides a database and file storage through its free tier.
- **Render:** Can host an API, although free services may go to sleep when inactive.
- **GitHub Pages:** Could be useful for hosting static files and metadata. PiCapes already uses this approach for its `server.json`.

### Handling API Usage

The biggest concern with a free hosting plan is request usage.

Whenever someone joins a server, their client may need to look up capes belonging to other players. With enough players, these requests could add up quickly.

There are a few ways we could reduce unnecessary traffic:

- **Caching:** The mod already caches textures. We could extend this with HTTP `ETag` and `Cache-Control` headers to avoid repeatedly requesting unchanged data.
- **CDN caching:** Cape textures could be served through Cloudflare's CDN using long-lived cache headers and unique filenames based on their content hash.
- **Batch requests:** Instead of requesting every player's cape individually, the mod could send a single request containing multiple UUIDs.

For example:

`POST /v1/capes`

```json
{
  "uuids": [
    "player-uuid-1",
    "player-uuid-2"
  ]
}
```

If the project eventually grows beyond the free tier, we can look into Cloudflare Workers Paid, currently listed at $5 per month, or move the service to a small VPS.

## 3. Proposed API Structure

The following is an initial outline of the endpoints the service would need. The exact request and response formats can be refined during development.

| Method | Endpoint | Purpose |
|---|---|---|
| `POST` | `/v1/auth/challenge` | Creates a new Minecraft account verification challenge. |
| `POST` | `/v1/auth/verify` | Verifies the player's Minecraft session and issues an authentication token. |
| `GET` | `/v1/cape/{uuid}` | Retrieves cape information for a specific player. |
| `POST` | `/v1/capes` | Looks up capes for multiple players at once. |
| `PUT` | `/v1/me/cape` | Uploads or replaces the authenticated player's cape. |
| `DELETE` | `/v1/me/cape` | Removes the authenticated player's cape. |
| `GET` | `/v1/gallery` | Retrieves capes available in the public gallery. |
| `POST` | `/v1/capes/{id}/report` | Reports a cape for moderation. |

For compatibility with existing cape providers, the lookup endpoint should return a relatively simple response.

For example:

```json
{
  "textureUrl": "https://example.com/capes/<hash>.png",
  "animated": false
}
```

This is similar to the response format used by PiCapes, which should make integrating the service into Cape Provider Plus relatively straightforward.

### Upload Validation

We should never rely on the Minecraft client to validate uploaded files. All validation needs to happen on the server as well.

Before accepting a cape, the API should:

- Check the actual file signature (magic bytes) rather than trusting the file extension.
- Enforce the same file size and dimension limits used by the mod.
- Reject files exceeding 32 MB or 4096x2048 pixels.
- Attempt to decode the image to make sure it is actually a valid texture.
- Remove unnecessary image metadata before storing the file.

This helps prevent invalid uploads and reduces the chance of someone abusing the service with malformed files.

## 4. Moderation, Privacy and Legal Considerations

Since uploaded capes would be distributed to other players automatically, moderation needs to be considered before the service becomes publicly available.

Allowing unrestricted uploads could result in inappropriate or offensive textures being displayed to people who have no control over what other players upload.

Some basic safeguards should be in place from the beginning:

- **Moderation:** Uploaded capes should either go through an approval process or have a reliable reporting and takedown system.
- **Account limits:** Limit uploads per account and allow only one active cape per Minecraft account.
- **Privacy:** Only store the Minecraft UUID and information genuinely needed to operate the service. Avoid collecting unnecessary personal information.
- **Transparency:** Include a privacy notice explaining what information is stored and why.
- **Takedowns:** Provide a way to report content and request its removal.

We should also review the Minecraft EULA and usage guidelines before making the service publicly available, particularly regarding the distribution of user-uploaded cosmetic content.

## 5. Development Roadmap

Rather than building the website, backend, and in-game interface all at once, it makes more sense to develop the service in smaller stages.

**Phase 1 - Mod Integration**

Start with a read-only cape provider that retrieves cape information from the API. This lets us test the service without having to implement uploads immediately.

**Phase 2 - Backend Development**

Set up the API, database, and file storage. Implement Minecraft account verification, cape uploads, and player lookups.

**Phase 3 - In-Game Uploads**

Add an upload option to the existing My Capes interface. Players should be able to upload, replace, and remove their online cape without leaving Minecraft.

**Phase 4 - Website**

Build a website where players can log in, manage their capes, browse the public gallery, and report inappropriate uploads. Moderation tools will also be needed before opening the service to everyone.

---

The end goal is to make Cape Provider Plus more than just a mod that retrieves capes from other services. Having our own upload system would give players a place to share their custom capes while keeping everything integrated with the existing mod.