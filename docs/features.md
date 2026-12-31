---
layout: page
title: Features
permalink: /features/
---

Resonant combines local conversation and memory features with optional tools and user-managed content. Details below describe the current implementation; some capabilities are still evolving.

## Conversation and memory

Resonant keeps conversation history and provides short- and long-term memory tools. Memory and chat data are stored with the local PostgreSQL database; backups and data-directory access should therefore be treated as sensitive.

Web chat and Discord analyse supported images and public links before responding. A message can include up to three JPEG, PNG, GIF or WebP images (5 MB each) and three distinct links. Public HTML pages, PDF URLs ending in `.pdf`, and direct supported image or video URLs can be analysed; inaccessible, unsupported, private-network and redirected links are reported as unavailable. Discord reports unsupported attachments rather than analysing them.

When a message or successfully analysed item contains a saved interest keyword scored 4 or 5, Resonant may consider retaining that item in its selective media library. Matching is literal and case-insensitive, so synonyms may not trigger consideration. Accepted images are saved locally without asking first, and confirmed saves are reported in both web chat and Discord. Accepted linked material is also stored locally; saved items can be removed at `/library`. Consider whether you have permission to retain third-party material before sharing it.

## Personality and About page

Upload a PDF, HTML page or image at `/personality`, or provide a public image URL. A ZIP can contain up to 10,000 nested files, with a 1 GB compressed limit, 2 GB total uncompressed non-CSS content and a 20 MB limit per non-CSS file. CSS files are ignored. Unsupported files and individual processing failures are reported.

HTML references to public images, GIFs and videos can be processed with size and time limits. Private-network and localhost URLs are rejected. The Docker image includes FFmpeg for video frame extraction; when running directly on a host, FFmpeg must be on `PATH`.

Resonant stores interest tags and a separate personality prompt in its local data directory. The companion can update validated palettes, layout, typography, speaking style and the selected SimpleVoice voice. Review or reset settings at `/personality`; available voices are shown from `GET /voices` through Resonant's `/api/voices` endpoint. Audio replies use the persisted voice selection. The generated `/about` biography reflects saved personality and interests, selected library media and recent local heartbeat activity; it refreshes when those sources change and can replace manual biography edits.

Open `/generation-settings` to adjust the persisted Ollama top-k and top-p sampling values. Changes apply to the next foreground or heartbeat model request without restarting Resonant; the companion can also make bounded changes and the page can restore the Ollama defaults.

Imports start after they are saved. If the worker queue rejects a job, queued jobs are retried every 10 seconds by default; set `MINERVA_PERSONALITY_IMPORT_POLL_INTERVAL` to a positive number of milliseconds to change the delay. Queued and interrupted imports are recovered on startup. A busy worker, unavailable database or delayed scheduler can delay processing.

Available palettes include Gothic, Cyberpunk, Futuristic, Occult, Grimdark, Dark, Forest, Ocean, Rose and Midnight.

The companion's personal identity is separate from the Resonant product name. Its name is shown as `????????` until it chooses and saves one based on stable personality evidence; pronouns may remain unset or use a supported/custom choice. Users can review or reset its name, pronouns and identity colour at `/personality`. Identity settings are stored in `memories/identity.json`; existing `customization.json`, `MINERVA_DATA_DIR` and `/MinervaOS` data are preserved.

The Hardware page has a separate 0–31 Dotstar brightness control. It applies the saved identity colour when LEDs are available and does not change the BrainCraft display backlight.

Base and heartbeat instructions discourage flattery and exaggerated agreement. The companion asks questions when intent is materially ambiguous or clarification would materially improve the result, not by default.

## Interest media library

Open `/library` to manage RSS feeds and Resonant's AI-curated media library. Submit a public PDF, HTML article, image or video URL, or upload a PDF, HTML file, JPEG, PNG, GIF or WebP image. Resonant evaluates each candidate against saved interests and personality preferences; rejected candidates are not retained.

The REST API accepts one `url` or `file` field at `POST /api/library`. An accepted candidate returns HTTP 201; a rejected candidate returns HTTP 200 with `accepted: false`; remote download failures return HTTP 502. Use `GET /api/library` to list items, `GET /api/library/{id}` for metadata and extracted text, `GET /api/library/{id}/content` to download content, and `DELETE /api/library/{id}` to remove an item.

For bounded listings, use `GET /api/library/page?limit=20` (limit 1-100, default 20). Pass the response's `nextCursor` as the `cursor` parameter for the next page until it is null. Items are newest first, with UUIDs breaking timestamp ties. Pages are not snapshots: items added before the current cursor appear when starting from the first page, and deleted items disappear. The unbounded list endpoint and companion list tool still return all items.

Library files remain authoritative. Resonant rebuilds a PostgreSQL metadata index from them at startup and after an interrupted update, including after a backup restore. Startup reports invalid metadata or missing content. Do not edit library files while Resonant is running, and run only one instance against the library and database.

PDF uploads and public PDF URLs are limited to 20 MB; public PDF URLs must end in `.pdf`. HTML uploads are limited to 20 MB and public HTML articles to 2 MB. Uploaded images and remotely fetched media are limited to 5 MB each. HTML documents can reference at most 50 public media items with a 20 MB combined limit; at most 12 prepared images or video frames are sent to the model at once. URLs are limited to 2,048 characters and must use public HTTP(S) destinations on standard ports; private-network addresses and redirects are not allowed.

Accepted files and provenance are stored under `library` in Resonant's persistent data directory and included in local backups. PostgreSQL must permit creation of the index table and index.

## Skills

Open `/skills` to import a ZIP archive or public HTTPS ZIP/Git repository. Sources may contain one skill at the root or multiple nested skill directories. Each skill's `SKILL.md` needs `name` and `description` fields in YAML front matter. ZIP uploads are limited to 10 MB. Imports reject unsafe archives, local/private network URLs and name collisions without replacing existing skills. Imported skills are available immediately.

The companion can also find and install skills using its import tool. It uses web search when `BRAVE_API_KEY` is configured; otherwise, provide a source URL. Treat imported skill instructions as third-party content.

## Reminders

Create, list and cancel one-time reminders in chat, or manage them from the chat page. Reminders are stored in PostgreSQL and survive application restarts. Upcoming reminders remain visible until acknowledged; after downtime, overdue reminders are recovered as due.

Set `MINERVA_TIME_ZONE` to an IANA time-zone ID for local date/time input without an explicit offset; it defaults to UTC. Times in daylight-saving gaps are rejected, ambiguous local times use the earlier offset, and past reminders are rejected. The page polls for due reminders while open; reminders do not send browser or operating-system notifications when the page is closed.

The server checks for due reminders every 5 seconds by default. Set `MINERVA_REMINDERS_POLL_INTERVAL` to a positive number of milliseconds to change that interval. The page refreshes its reminder list every 15 seconds while open, so display may lag by roughly the sum of those intervals. Scheduler load or database outages can cause further delay.

## Heartbeat and routines

Resonant can run a scheduled companion check using `heartbeat.md` in the root of its data directory (`MINERVA_DATA_DIR`, or `~/MinervaOS` by default). By default, it checks at the top of each UTC hour. A missing or empty file is ignored. If an AI request is active at a scheduled tick, that tick is skipped rather than queued.

Set `MINERVA_HEARTBEAT_ENABLED=false` to disable the heartbeat, or use `MINERVA_HEARTBEAT_CRON` and `MINERVA_HEARTBEAT_ZONE` to change its schedule. The heartbeat is stateless: each run starts without conversation history, and logs an approximate request-size breakdown. Model calls are retried at most 3 times (`SPRING_AI_RETRY_MAX_ATTEMPTS`) with short backoff, and the HTTP read timeout defaults to 30 minutes (`SPRING_HTTP_CLIENTS_READ_TIMEOUT`). A running heartbeat holds the exclusive AI activity slot; new AI requests receive a busy message and can be retried after it finishes.

Ask Resonant to create, list, inspect, update, enable or disable a recurring routine, or to show its recent execution history. Definitions and outcomes are stored in PostgreSQL and included in database backups. Each enabled routine uses the heartbeat schedule; at most one routine is attempted per idle tick, choosing the least recently attempted first. Busy ticks are skipped. Disabling the heartbeat also disables routine execution.

The default limit is 50 routines, including disabled ones (`minerva.routines.max-count`, 1-1000). Names are limited to 200 characters and instructions to 4,000. The companion has up to 120 seconds per routine (`minerva.routines.timeout-seconds`, 1-600); timeouts and exceptions are recorded, and the latest 20 outcomes are available through the history tool. A successful outcome means the companion returned a response, not that every requested action succeeded. The normal heartbeat is skipped on a routine timeout.

Cancellation is cooperative: a timed-out tool or model call may ignore interruption and continue in the background. Further routines and heartbeats are skipped while that worker remains active. Routine timeouts do not bound the separate normal heartbeat. Use trusted, bounded instructions and tools. Run only one Resonant instance against a database; routine selection and restart recovery are not coordinated across instances. Execution history is retained without automatic deletion.

## Discord

Set `DISCORD_TOKEN` to enable the optional Discord bot, and enable the Message Content Intent for the application in the Discord Developer Portal. Set `DISCORD_CHANNEL_ID` to the conversation text channel where Resonant accepts messages and `/status`, `/resources`, and `/doing` slash commands. Messages in threads under that channel are also accepted and answered in the same thread; unrelated channels and threads are ignored. Set `DISCORD_ACTIVITY_CHANNEL_ID` to a text channel for heartbeat activity reports and explicitly requested messages.

Proactive heartbeat messages are disabled by default. Enable **Heartbeat messages on Discord** at `/personality` to opt in; the change is saved immediately and does not require an app restart. Proactive delivery also requires `DISCORD_TOKEN`, `DISCORD_CHANNEL_ID` and a valid numeric `DISCORD_USER_ID`. User-facing messages are sent to the configured conversation channel, never the activity channel. When the configured user has recently spoken in a conversation thread, proactive messages use that unarchived thread; if it is unavailable or archived, Resonant uses the configured parent conversation channel.

Heartbeat results carry an explicit `PERSONAL:` or `INFORMATIONAL:` activity label; unlabelled legacy results are treated as informational. `PERSONAL:` describes activity centred on Resonant's own interests, preferences, personality, or reflections, not the end user's. For each eligible proactive result, Resonant randomly chooses voice with a 70% chance for personal activity and 15% for informational activity, otherwise sending text. All proactive messages share a rolling seven-day minimum cooldown, regardless of modality; `DISCORD_PROACTIVE_COOLDOWN` defaults to `PT168H` and may be configured longer, but not shorter. Voice messages also have a separate rolling 24-hour limit. When voice is unavailable or its daily limit blocks a voice choice, Resonant sends text only if the shared weekly cooldown allows delivery. A failed voice send is not retried as text, avoiding possible duplicate delivery. Identical heartbeat messages are not repeated during the running process.

The status command reports the host operating system and application uptime. Resource usage reports JVM heap use, available processors, and host CPU and physical memory when the JVM provides those metrics. The activity command reports whether Resonant is idle, handling conversations, or running a heartbeat. Commands are registered as global Discord commands and may take time to appear after first startup.

## Tool search

Tool search is enabled by default. Set `MINERVA_TOOL_SEARCH_ENABLED=false` in the environment or Compose `.env` file and restart Resonant to disable it; when enabled it lets the companion and heartbeat discover tools on demand using a local keyword index. This can reduce the tool definitions sent to the model, but requires the configured model to search for and call tools reliably; keyword searches can miss relevant tools. If tools stop working, set it to `false` and restart to restore the normal tool-calling path. Resonant does not automatically retry failed tool calls because a tool may already have performed an action.
