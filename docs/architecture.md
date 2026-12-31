---
layout: page
title: Architecture
permalink: /architecture/
---

Resonant is a small set of cooperating services. Docker Compose provides the default local development and Raspberry Pi 5 deployments.

## Services

- **Core** is the Java web application. It serves the user interface and API, coordinates assistant requests, and supplies tools, advisors and imported Markdown skills.
- **PostgreSQL** stores application records, including chat and reminder data. User-managed media, skills, personality settings and other files are kept in Resonant's data directory.
- **Ollama** runs the configured language model locally and is the default model endpoint for the core service.
- **Voice** is the companion service built from the `SimpleVoice` submodule.

The development Compose file builds the core and voice images from the checked-out source. The production Compose file uses published images. Both connect the services on a private Compose network and persist their data in named volumes.

## Data flow

The browser communicates with Core over HTTP on port 8080. Core uses PostgreSQL for structured application data, Ollama for local model requests and Voice for speech functionality. Assistant tools can use local data or optional external integrations when configured.

Resonant's user-managed files are stored under `/MinervaOS` in the core data volume. Database data, Ollama models and voice caches use separate volumes, so removing one service's data does not require deleting the others.

## GPIO hardware

GPIO access is disabled by default. The development Compose service explicitly keeps it disabled, so local runs and CI do not require a Raspberry Pi or attached sensors. The production Compose service enables Pi4J's FFM provider and maps only `/dev/gpiochip0`, `/dev/i2c-1` and `/dev/spidev0.0` into Core. The installer reads each device's numeric group ID and fills missing `GPIO_GID`, `I2C_GID` and `SPI_GID` entries in `.env`, preserving values that are already set. For manual Compose setup, obtain the IDs with `stat -c '%g' <device>`. The container remains the unprivileged `app` user.

On the Raspberry Pi 5 header, the default hardware configuration uses I2C bus 1 and BME280 address `0x76`. The BrainCraft HAT display uses SPI0 CE0, GPIO 25 for display data/command and GPIO 26 for its backlight; its three Dotstar LEDs use GPIO 5 for data and GPIO 6 for clock. Override `MINERVA_GPIO_I2C_BUS`, `MINERVA_GPIO_I2C_ADDRESS`, `MINERVA_BRAINCRAFT_DISPLAY_HEIGHT` or `MINERVA_BRAINCRAFT_DOTSTAR_LED_COUNT` if the attached hardware differs. Enable I2C and SPI on the host before running the installer; it stops with an error if the required device nodes are not present.

The BME280 tools report an explicit unavailable status when GPIO is disabled or the sensor cannot be initialised. The BrainCraft HAT facade exposes availability checks and throws an explicit error if a caller requests an unavailable peripheral. Physical device operation must be smoke-tested on the target Pi; Compose configuration and unit tests do not emulate the kernel device drivers.

## Repository layout

- `core/` contains the Java application, resources, tests and Maven build.
- `SimpleVoice/` is the Voice service submodule.
- `db/` contains database-related local files; credentials belong in the ignored `.env`, not in tracked files.
- `scripts/` contains local backup and restore support.
- `.github/workflows/` contains CI, image publishing and documentation publishing workflows.
