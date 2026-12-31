# Resonant

Resonant is an experimental, local AI companion designed for the Raspberry Pi 5. It favours thoughtful responses over speed and combines a core Java application, local AI services, tools and Markdown skills.

## Highlights
* Configurable interests and knowledge. The companion can use user-provided media, links and items to develop its interests and preferences.
* Personal identity and customisation. It may choose its own name and pronouns from stable personality evidence; its appearance, speaking style and identity colour are independently configurable.
* A generated About page based on saved interests and activity.
* Optional heartbeat activity for research and saved RSS feeds, controlled by local instructions.
* Hardware controls. Select GPIO devices, adjust BrainCraft HAT Dotstar brightness and control the display backlight from the Hardware page.

## Quickstart
Install Docker. Then create a deployment directory & cd into it, before running either the installer, or grabbing the required files manually
```sh
mkdir resonant-deploy
cd resonant-deploy
```
### Installer
```sh
wget https://raw.githubusercontent.com/David032/Resonant/refs/heads/dev/scripts/installer.sh
bash installer.sh
```
The installer downloads the production Compose file and environment template, creates a private `.env` with a generated PostgreSQL password, and starts the deployment. Configure optional integrations in `.env`; see [Additional References](docs/reference.md).

###  Manual
- In that directory, run:
  ```sh
  wget https://raw.githubusercontent.com/David032/Resonant/refs/heads/dev/prod-compose.yaml
  wget https://raw.githubusercontent.com/David032/Resonant/refs/heads/dev/.env.example
  ```
- Copy the example environment file and set a long, random PostgreSQL password: `cp .env.example .env`
- Run `docker compose -f prod-compose.yaml up -d`
  - See [Additional References](docs/reference.md) for details on optional integrations

## Development Quickstart
### Requirements
- Docker Compose
- JDK 26
- Python 3 & UV

### Setup
Clone the repository with its submodules:

```sh
git clone --recurse-submodules https://github.com/David032/Resonant.git
cd Resonant
```

Copy the example environment file and set a long, random PostgreSQL password:

```sh
cp .env.example .env
```

The example lists optional settings and integrations. Some settings are overridden by the Compose files; see [Additional reference](docs/reference.md) for details.

Start Resonant:

```sh
docker compose up -d
```

Open [http://localhost:8080](http://localhost:8080). Keep `.env` private; it is ignored by Git. The development stack builds the application and supporting services locally.
Adafruit IO, Brave search, Discord and Journiv are optional integrations. Configure only the credentials for the integrations you want to use.
Open [http://localhost:8080/hardware](http://localhost:8080/hardware) to select GPIO devices, adjust Dotstar LED brightness and toggle the BrainCraft HAT backlight. Device selections take effect after restarting Resonant; brightness and backlight settings apply immediately when their hardware is available.

## Documentation

- [Architecture](docs/architecture.md)
- [Development and contributing](docs/development.md)
- [Features](docs/features.md)
- [Technology stack](docs/technology-stack.md)
- [Additional reference](docs/reference.md)
- [Networked Advisors](docs/networked-advisors.md)

The `docs/` pages are the source for [GitHub Pages](https://david032.github.io/Resonant/) and the [GitHub Wiki](https://github.com/David032/Resonant/wiki). Both are published automatically once the repository's publishing settings are enabled.

The GitHub repository rename to `David032/Resonant` is an owner-side operation and is not performed by this branch. The repository owner must rename it after this change is reviewed and merged; until then, use the existing `David032/Minerva` URL.
