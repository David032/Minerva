# Minerva

Minerva is an experimental, local AI assistant designed for the Raspberry Pi 5. It favours thoughtful responses over speed and combines a core Java application, local AI services and a few other bells and whistles.

## Highlights
* Configurable intrests & knowledge. Minerva can be provided with media, links or items that it'll use to work out what it's intrested in & how it feels about things
* Personality customisation. Minerva's appearence, personality & speaking style change based on it's intrests.
* Generates it's own 'About' page based on it's intrests & activity
* Independent activity. Minerva will occasionally go off and do something of it's own accord. It can: look at things it finds interesting, catch-up on news or other feeds, research more about a new interest, try to understand it's user(i.e. you) better, or just browse the web for a bit
* Hardware controls. Select connected GPIO devices and control the BrainCraft HAT backlight from the Hardware page

## Quickstart
Install Docker. Then create a deployment directory & cd into it, before running either the installer, or grabbing the required files manually
```sh
mkdir minerva-deploy
cd minerva-deploy
```
### Installer
```sh
wget https://raw.githubusercontent.com/David032/Minerva/refs/heads/dev/scripts/installer.sh
bash installer.sh
```
The installer downloads the production Compose file and environment template, creates a private `.env` with a generated PostgreSQL password, and starts the deployment. Configure optional integrations in `.env`; see [Additional References](docs/reference.md).

###  Manual
- In that directory, run `wget https://raw.githubusercontent.com/David032/Minerva/refs/heads/dev/prod-compose.yaml` and 
`wget https://raw.githubusercontent.com/David032/Minerva/refs/heads/dev/.env.example` to grab the latest production compose & example env file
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
git clone --recurse-submodules https://github.com/David032/Minerva.git
cd Minerva
```

Copy the example environment file and set a long, random PostgreSQL password:

```sh
cp .env.example .env
```

The example lists optional settings and integrations. Some settings are overridden by the Compose files; see [Additional reference](docs/reference.md) for details.

Start Minerva:

```sh
docker compose up -d
```

Open [http://localhost:8080](http://localhost:8080). Keep `.env` private; it is ignored by Git. The development stack builds the application and supporting services locally.
Adafruit IO, Brave search, Discord and Journiv are optional integrations. Configure only the credentials for the integrations you want to use.
Open [http://localhost:8080/hardware](http://localhost:8080/hardware) to select GPIO devices and toggle the BrainCraft HAT backlight. Device selections take effect after restarting Minerva; the backlight can be changed immediately when the display is available.

## Documentation

- [Architecture](docs/architecture.md)
- [Development and contributing](docs/development.md)
- [Features](docs/features.md)
- [Technology stack](docs/technology-stack.md)
- [Additional reference](docs/reference.md)
- [Networked Advisors](docs/networked-advisors.md)

The `docs/` pages are the source for [GitHub Pages](https://david032.github.io/Minerva/) and the [GitHub Wiki](https://github.com/David032/Minerva/wiki). Both are published automatically once the repository's publishing settings are enabled.
