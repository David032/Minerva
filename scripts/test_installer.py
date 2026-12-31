import os
import shutil
import stat
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
INSTALLER = ROOT / "scripts" / "installer.sh"
BASH = shutil.which("bash")


@unittest.skipUnless(BASH, "bash is required to test the installer")
class InstallerTests(unittest.TestCase):
    def setUp(self):
        self.temp_dir = tempfile.TemporaryDirectory()
        self.root = Path(self.temp_dir.name)
        self.target = self.root / "deployment directory"
        self.target.mkdir()
        self.script_copy = self.target / "installer.sh"
        shutil.copy2(INSTALLER, self.script_copy)
        self.bash_env = self.root / "mock_commands.sh"
        self.bash_env.write_bytes(
            b"""curl() {
  url=$2
  destination=$4
  printf '%s\\n' "$url" >> "$PWD/downloads"
  case "$url" in
    *prod-compose.yaml) contents='name: test
services:
  core: {}
  ' ;;
    *.env.example) contents='POSTGRES_PASSWORD=
GPIO_GID=
I2C_GID=
SPI_GID=
# optional configuration
BRAVE_API_KEY=
  ' ;;
    *) return 2 ;;
  esac
  if [ "${FAIL_DOWNLOAD:-}" = "$url" ]; then
    printf partial > "$destination"
    return 1
  fi
  printf '%s' "$contents" > "$destination"
}

docker() {
  if [ "$1" = compose ] && [ "$2" = version ]; then return 0; fi
  if [ "$1" = info ]; then return "${DOCKER_INFO_STATUS:-0}"; fi
  printf '%s\\n' "$*" >> "$PWD/compose"
  return "${COMPOSE_STATUS:-0}"
}

stat() {
  device="${4:-}"
  if [ "${MISSING_DEVICE:-}" = "$device" ]; then return 1; fi
  case "$device" in
    /dev/gpiochip0) printf 'character special file:997\\n' ;;
    /dev/i2c-1) printf 'character special file:998\\n' ;;
    /dev/spidev0.0) printf 'character special file:999\\n' ;;
    *) return 1 ;;
  esac
}
"""
        )
        if os.name == "nt":
            bash_env_path = subprocess.run(
                [BASH, "-lc", 'cygpath -u "$1"', "cygpath", str(self.bash_env)],
                capture_output=True,
                text=True,
                check=True,
            ).stdout.strip()
        else:
            bash_env_path = str(self.bash_env)
        self.environment = os.environ.copy()
        self.environment.update(
            {
                "BASH_ENV": bash_env_path,
                "POSTGRES_PASSWORD": "inherited-password-must-not-be-used",
            }
        )

    def tearDown(self):
        self.temp_dir.cleanup()

    def _run_installer(self, *args, environment=None):
        return subprocess.run(
            [BASH, str(self.script_copy), *map(str, args)],
            cwd=self.target,
            env=environment or self.environment,
            capture_output=True,
            text=True,
            check=False,
        )

    def test_installs_next_to_script_and_rerun_reuses_configuration(self):
        first = self._run_installer()
        self.assertEqual(0, first.returncode, first.stderr)

        env_path = self.target / ".env"
        compose_path = self.target / "prod-compose.yaml"
        generated_env = env_path.read_text(encoding="utf-8")
        self.assertRegex(generated_env, r"(?m)^POSTGRES_PASSWORD=[0-9a-f]{64}$")
        self.assertIn("GPIO_GID=997\n", generated_env)
        self.assertIn("I2C_GID=998\n", generated_env)
        self.assertIn("SPI_GID=999\n", generated_env)
        self.assertIn("BRAVE_API_KEY=", generated_env)
        downloads = (self.target / "downloads").read_text(encoding="utf-8")
        self.assertIn("refs/heads/dev/prod-compose.yaml", downloads)
        self.assertIn("refs/heads/dev/.env.example", downloads)
        self.assertEqual("inherited-password-must-not-be-used", self.environment["POSTGRES_PASSWORD"])
        self.assertNotIn("Generated POSTGRES_PASSWORD:", first.stdout)
        self.assertEqual(
            [
                "compose -f prod-compose.yaml config --quiet",
                "compose -f prod-compose.yaml up -d",
                "compose -f prod-compose.yaml ps",
            ],
            (self.target / "compose").read_text(encoding="utf-8").splitlines(),
        )
        if os.name != "nt":
            self.assertEqual(0o600, stat.S_IMODE(env_path.stat().st_mode))

        first_downloads = (self.target / "downloads").read_text(encoding="utf-8")
        existing_compose = compose_path.read_text(encoding="utf-8")
        second = self._run_installer()
        self.assertEqual(0, second.returncode, second.stderr)
        self.assertEqual(generated_env, env_path.read_text(encoding="utf-8"))
        self.assertEqual(existing_compose, compose_path.read_text(encoding="utf-8"))
        self.assertEqual(first_downloads, (self.target / "downloads").read_text(encoding="utf-8"))

    def test_preserves_existing_configuration_and_refuses_incomplete_environment(self):
        env_path = self.target / ".env"
        compose_path = self.target / "prod-compose.yaml"
        env_path.write_text("POSTGRES_PASSWORD=my-existing-database-secret\n", encoding="utf-8")
        compose_path.write_text("my-existing-compose\n", encoding="utf-8")

        result = self._run_installer()

        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(
            "POSTGRES_PASSWORD=my-existing-database-secret\n"
            "GPIO_GID=997\nI2C_GID=998\nSPI_GID=999\n",
            env_path.read_text(encoding="utf-8"),
        )
        self.assertEqual("my-existing-compose\n", compose_path.read_text(encoding="utf-8"))
        self.assertNotIn("my-existing-database-secret", result.stdout + result.stderr)

        env_path.write_text("BRAVE_API_KEY=preserve-me\n", encoding="utf-8")
        compose_log_before = (self.target / "compose").read_text(encoding="utf-8")
        result = self._run_installer()
        self.assertNotEqual(0, result.returncode)
        self.assertIn("will not overwrite it", result.stderr)
        self.assertEqual("BRAVE_API_KEY=preserve-me\n", env_path.read_text(encoding="utf-8"))
        self.assertEqual(compose_log_before, (self.target / "compose").read_text(encoding="utf-8"))

    def test_preserves_configured_group_ids_and_fills_missing_ones(self):
        env_path = self.target / ".env"
        env_path.write_text(
            "POSTGRES_PASSWORD=existing-password\nGPIO_GID=1234\nI2C_GID=\n",
            encoding="utf-8",
        )

        result = self._run_installer()

        self.assertEqual(0, result.returncode, result.stderr)
        environment = env_path.read_text(encoding="utf-8")
        self.assertIn("GPIO_GID=1234\n", environment)
        self.assertIn("I2C_GID=998\n", environment)
        self.assertIn("SPI_GID=999\n", environment)
        self.assertEqual(1, environment.count("GPIO_GID="))
        self.assertEqual(1, environment.count("I2C_GID="))
        self.assertEqual(1, environment.count("SPI_GID="))

    def test_missing_hardware_fails_before_deployment_files_are_changed(self):
        missing_environment = self.environment.copy()
        missing_environment["MISSING_DEVICE"] = "/dev/i2c-1"

        result = self._run_installer(environment=missing_environment)

        self.assertNotEqual(0, result.returncode)
        self.assertIn("required GPIO device /dev/i2c-1 is not available", result.stderr)
        self.assertFalse((self.target / "prod-compose.yaml").exists())
        self.assertFalse((self.target / ".env").exists())
        self.assertFalse((self.target / "downloads").exists())
        self.assertFalse((self.target / "compose").exists())

    def test_docker_unavailable_and_download_failure_do_not_start_services(self):
        unavailable_environment = self.environment.copy()
        unavailable_environment["DOCKER_INFO_STATUS"] = "1"
        result = self._run_installer(environment=unavailable_environment)
        self.assertNotEqual(0, result.returncode)
        self.assertIn("Docker is not responding", result.stderr)
        self.assertFalse((self.target / "prod-compose.yaml").exists())
        self.assertFalse((self.target / ".env").exists())
        self.assertFalse((self.target / "compose").exists())

        failing_environment = self.environment.copy()
        failing_environment["FAIL_DOWNLOAD"] = (
            "https://raw.githubusercontent.com/David032/Resonant/refs/heads/dev/prod-compose.yaml"
        )
        result = self._run_installer(environment=failing_environment)
        self.assertNotEqual(0, result.returncode)
        self.assertIn("failed to download prod-compose.yaml", result.stderr)
        self.assertFalse((self.target / "prod-compose.yaml").exists())
        self.assertFalse((self.target / ".env").exists())
        self.assertFalse((self.target / "compose").exists())

    def test_compose_failure_is_reported_without_claiming_success(self):
        failing_environment = self.environment.copy()
        failing_environment["COMPOSE_STATUS"] = "1"

        result = self._run_installer(environment=failing_environment)

        self.assertNotEqual(0, result.returncode)
        self.assertNotIn("Resonant is running", result.stdout)
        self.assertEqual(
            ["compose -f prod-compose.yaml config --quiet"],
            (self.target / "compose").read_text(encoding="utf-8").splitlines(),
        )


if __name__ == "__main__":
    unittest.main()
