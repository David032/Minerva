---
layout: page
title: Additional reference
permalink: /reference/
---

This page keeps operational and integration details that do not belong in the short project overview. See [Features](features) for the application capabilities.

## Environment settings

Copy `.env.example` to `.env` and set `POSTGRES_PASSWORD`; the same value is passed to Core and PostgreSQL. The example lists optional application and integration settings. Do not commit `.env` or share its contents. Compose settings can take precedence over `.env`; see the example's comments.

| Variable | Purpose |
| --- | --- |
| `IO_KEY`, `IO_USERNAME` | Optional Adafruit IO credentials. Set both to enable its feed tools. |
| `BRAVE_API_KEY` | Optional key for Brave web and image search. Without a non-blank key those tools are not registered. |
| `DISCORD_TOKEN` | Optional Discord bot token. |
| `DISCORD_CHANNEL_ID` | Discord text channel where Resonant accepts messages and slash commands. |
| `DISCORD_ACTIVITY_CHANNEL_ID` | Optional Discord text channel for heartbeat activity reports and explicitly requested messages. |
| `DISCORD_USER_ID` | Numeric Discord user ID required for opted-in proactive heartbeat messages. |
| `DISCORD_PROACTIVE_COOLDOWN` | Minimum interval between proactive heartbeat messages; defaults to `PT168H` and cannot be configured below seven days. |
| `VOICE_SERVICE_URL` | SimpleVoice base URL used for English voice choices, transcription, and speech synthesis. |
| `JOURNIV_URL`, `JOURNIV_EMAIL`, `JOURNIV_PASSWORD` | Optional Journiv connection settings. |

## Rebrand rollout and compatibility

The Resonant product and repository references are prepared for `David032/Resonant`. The actual GitHub repository rename is an owner-side operation that must happen separately after the code is reviewed and merged; this branch does not rename the live repository. Until then, the current repository URL remains `David032/Minerva`.

The Compose project names, service names, named volumes, `MINERVA_*` environment variables, `MINERVA_DATA_DIR` and `/MinervaOS` data path remain unchanged so existing deployments continue to find their data. Existing `customization.json` settings are untouched. Personal identity is stored separately in `memories/identity.json`, starts with no name or assumed pronouns, and displays `????????` until a name is saved. Legacy heartbeat files are not overwritten; review the generated `heartbeat.md.new` suggestion when one is present.

Dotstar brightness is independently stored in `memories/hardware-settings.json` and defaults to 6 on first use or when loading an older settings file. The supported hardware range is 0–31.

## Generation settings

The `/generation-settings` page and `GET /api/generation-settings` expose the current Ollama sampling values. Send a `PATCH /api/generation-settings` JSON object with `topK` (integer from 1 to 1,000), `topP` (number from 0 to 1), or both to update them immediately. Omitted values remain unchanged. The defaults are top-k `80` and top-p `0.95`; values are stored in `memories/generation-settings.json` under `MINERVA_DATA_DIR` (or `~/MinervaOS`).

Resonant reads the saved values for each new model request, including foreground and heartbeat responses, so changes do not require a restart. The assistant may also adjust either value with its generation-settings tool. Lower values narrow token choices and may make responses more focused, while higher values permit more variety and unpredictability; these are tendencies, not guarantees. Users can change or reset either value on the generation settings page.

## Optional integrations

### Adafruit IO

Set `IO_KEY` and `IO_USERNAME` in `.env` to enable Adafruit IO feed tools. Leave either value unset or blank to keep the integration disabled. Restart the `core` service after changing the values.

### Brave search

Set `BRAVE_API_KEY` in `.env` to register Brave web and image search tools. Leave it unset or blank to disable those tools; Resonant still starts without it. Restart the `core` service after changing the value.

### Discord

To connect Resonant to a Discord server:

1. Create an application and bot in the [Discord Developer Portal](https://discord.com/developers/applications). On its Bot page, enable the privileged **Message Content Intent** and obtain the bot token.
2. Use the application's OAuth2 URL generator to invite the bot with the `bot` and `applications.commands` scopes and permission to view channels, read message history and send messages in the channels you want it to use.
3. Set `DISCORD_TOKEN` and `DISCORD_CHANNEL_ID` in the Compose `.env` file. Set `DISCORD_ACTIVITY_CHANNEL_ID` for heartbeat activity reports and explicitly requested messages, and set your numeric `DISCORD_USER_ID` for proactive delivery. Optionally set `DISCORD_PROACTIVE_COOLDOWN` (an ISO-8601 duration, default `PT168H`, minimum `PT168H`), then apply the configuration with `docker compose up -d core` (add `-f prod-compose.yaml` after `compose` for production).

Leave `DISCORD_TOKEN` unset or blank to disable Discord. Resonant accepts messages in `DISCORD_CHANNEL_ID` and in threads whose parent is that channel; replies stay in the thread. Other channels and unrelated threads are ignored. Explicitly requested outbound messages and heartbeat activity reports use `DISCORD_ACTIVITY_CHANNEL_ID`.

Proactive heartbeat messages require a valid numeric `DISCORD_USER_ID` and the **Heartbeat messages on Discord** opt-in at `/personality`, which is off by default and saved immediately. When enabled, proactive messages mention the configured recipient and go to `DISCORD_CHANNEL_ID`, not the activity channel. Resonant uses the recipient's most recently active, unarchived conversation thread when known, otherwise the parent conversation channel; missing or archived threads fall back only to that parent. A cooldown and duplicate-message guard prevent repeated proactive posts.

Heartbeat results use an explicit `PERSONAL:` or `INFORMATIONAL:` prefix for their activity context; unlabelled results are informational. `PERSONAL:` describes activity centred on Resonant's own interests, preferences, personality, or reflections, not the end user's. For each eligible proactive result, Resonant randomly chooses voice with a 70% chance for personal activity and 15% for informational activity, otherwise sending text. All proactive messages share a rolling seven-day minimum cooldown, regardless of modality; `DISCORD_PROACTIVE_COOLDOWN` defaults to `PT168H` and may be configured longer, but not shorter. Voice messages also have a separate rolling 24-hour limit. When voice is unavailable or its daily limit blocks a voice choice, Resonant sends text only if the shared weekly cooldown allows delivery. A failed voice send is not retried as text, to avoid possible duplicate delivery. Routine replies are always text. Keep the token secret and reset it in the Developer Portal if it is exposed.

Commands are registered globally after Discord reports that the bot is ready. Check the `core` logs for `Discord slash commands registered` or a registration error; Discord may take time to show global command changes. If commands are missing, check the bot was installed in the server with `applications.commands`, and check the server's integration settings and channel permissions allow members to use application commands. If proactive heartbeat messages are missing, check that the UI opt-in is enabled, `DISCORD_CHANNEL_ID` is available to the bot, the numeric `DISCORD_USER_ID` is valid, and channel permissions allow sending. Heartbeat runs that are skipped, fail, return `NO_PROACTIVE_MESSAGE`, or are inside the configured cooldown do not send a user-facing message. Discord delivery is best-effort and is not retried.

### Journiv

To connect the optional Journiv integration:

1. Start a Journiv server reachable from Resonant. For a new account, the server must allow password registration. Journiv may make its first account an administrator; provision your own administrator first if that is not intended. For an existing account, use its existing password.
2. Set `JOURNIV_URL`, `JOURNIV_EMAIL` and `JOURNIV_PASSWORD` in `.env`. Docker Compose uses values from the shell in preference to `.env` if both are set.
3. Apply the configuration with `docker compose up -d core` (add `-f prod-compose.yaml` after `compose` for production) and check the `core` logs for connection or authentication errors after activity is recorded. Leave `JOURNIV_URL` unset or empty to disable the integration.

From a Compose container, use a hostname reachable from that container; `localhost` refers to the Resonant container itself. Use HTTPS when traffic crosses an untrusted network and keep credentials private.

Resonant creates or reuses its own journal and records concise AI-generated summaries of completed text, image and audio interactions and heartbeat outcomes. Image and audio files are not sent to Journiv. A daily entry is created when there is activity, and the assistant can read prior entries. `JOURNIV_TIME_ZONE` selects the IANA time zone for daily entries; it defaults to `MINERVA_TIME_ZONE`, or UTC. `JOURNIV_RETRY_INTERVAL` sets the retry interval in milliseconds (default 60000).

Pending activity is stored in PostgreSQL for retry after a restart or outage. Until summarisation succeeds, this queue contains the original request and response text, including audio transcripts; after summarisation only the summary remains pending. Database backups and the Journiv server may therefore contain sensitive information. Keep the database, backups, `.env` and Journiv account private. The summariser uses the configured AI model and may omit or misrepresent details. Failures are logged and retried; database write failures cannot be queued.

Each delivered summary includes a visible event marker used to recognise retries. Do not remove these markers while activity may still be pending. Updates preserve existing entry content and reject conflicting edits, but Journiv does not expose an atomic daily-entry upsert. Run only one Resonant instance per Journiv account to avoid concurrent duplicate entries. Avoid renaming Resonant's dated entries. If several matching journals or daily entries exist, delivery stops and logs an error for manual resolution. Changing the server URL or account leaves existing queued events blocked rather than sending them to the new account; restore the original settings to deliver them.

The `ContinuousIntegration` Journiv test uses `JOURNIV_TEST_URL` when supplied and creates then deletes a dedicated test account. Point it only at a disposable server with password registration enabled; integration tests are not run locally.

## Logging and privacy

The conversation logging advisor records the current user message and completed assistant response at INFO level, including heartbeat requests. For streamed responses it logs at most 10,000 UTF-16 characters followed by `[truncated]`. Logs are written to the console and to `logs` under `MINERVA_DATA_DIR` (or `~/MinervaOS` by default). These logs can contain sensitive conversation text; keep them private. Set `LOGGING_LEVEL_COM_MINERVA_ADVISORS=OFF` to disable the advisor's logs.

Media attachments are not logged by the advisor; image requests and responses are also logged separately by the conversation manager. Heartbeat logs record run IDs, tool names, whether calls returned or raised exceptions, and bounded tool results and assistant responses. A separate `memories/heartbeat-memories.json` file keeps the latest 100 timestamped heartbeat outcomes and action counts for the About page, even when Journiv is not connected. Tool inputs and direct memory-tool results are omitted, but other results and assistant responses may contain memory contents or secrets. A returned result is not necessarily a successful action. Generic filesystem and shell operations can change memory files without producing memory-change events. Logs are not included in local backups.

## Local backup and restore

Backups are local ZIP archives and are never uploaded or synced. They contain a PostgreSQL custom-format dump (including conversation/session and chat-memory tables) and user-managed `skills`, `memories`, the `library` media collection, `personality.md` and `heartbeat.md`. Logs, temporary uploads, Ollama models, `.env` values and database credentials are excluded. The archive has a versioned manifest and SHA-256 checksums.

With the Compose stack running, create a backup at a path outside the repository:

```sh
python3 scripts/minerva_backup.py backup --output /path/to/minerva-backup.zip
```

For the production Compose file, add `-f prod-compose.yaml` before `backup`:

```sh
python3 scripts/minerva_backup.py -f prod-compose.yaml backup --output /path/to/minerva-backup.zip
```

Existing backup files are not overwritten unless `--force` is provided.

Restore replaces the PostgreSQL database and backed-up user data; it does not merge. It requires the explicit `--replace` confirmation:

```sh
python3 scripts/minerva_backup.py restore --archive /path/to/minerva-backup.zip --replace
```

Restore also requires the Compose `core` and `db` services to be running. The script validates the archive and database dump before stopping Resonant, stages file changes, and retains rollback data until both database and file restoration succeed. Resonant is stopped while the database and files are captured or restored, then restarted. Keep backups private: conversations and memories may contain sensitive personal data.

The Compose data volume is mounted at `/MinervaOS`. On first startup after upgrading from the previous `core-data:/home` layout, Resonant copies existing data from `/MinervaOS/app/MinervaOS` into the new locations and leaves the original files in place. If destination data already exists, it is preserved and a warning identifies the legacy copy for manual review.

## Related project

[BraincraftHMI](https://github.com/David032/BraincraftHMI) is a simple server wrapper for Adafruit's BrainCraft HAT. Resonant controls its Dotstar LEDs directly; display integration is deferred to [#171](https://github.com/David032/Resonant/issues/171).
