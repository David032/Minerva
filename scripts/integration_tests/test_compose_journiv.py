"""Check Journiv environment settings in both Docker Compose configurations."""

import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[2]
KEYS = ("JOURNIV_URL", "JOURNIV_EMAIL", "JOURNIV_PASSWORD")


class ComposeConfigurationIntegrationTests(unittest.TestCase):
    """Exercise Compose interpolation without starting any containers."""

    def test_journiv_values_and_empty_defaults(self):
        examples = {
            "JOURNIV_URL": "https://journiv.example.test",
            "JOURNIV_EMAIL": "minerva@example.test",
            "JOURNIV_PASSWORD": "example-password",
        }
        for compose_name in ("compose.yaml", "prod-compose.yaml"):
            for configured in (False, True):
                with self.subTest(compose=compose_name, configured=configured):
                    with tempfile.TemporaryDirectory() as directory:
                        project = Path(directory)
                        shutil.copy(ROOT / compose_name, project / compose_name)
                        values = examples if configured else {key: "" for key in KEYS}
                        contents = ["POSTGRES_PASSWORD=example-password"]
                        if compose_name == "prod-compose.yaml":
                            contents.extend(("GPIO_GID=997", "I2C_GID=998", "SPI_GID=999"))
                        if configured:
                            contents.extend(f"{key}={value}" for key, value in values.items())
                        (project / ".env").write_text("\n".join(contents) + "\n", encoding="utf-8")

                        environment = {
                            key: value
                            for key, value in os.environ.items()
                            if key not in (*KEYS, "POSTGRES_PASSWORD", "GPIO_GID", "I2C_GID", "SPI_GID")
                            and not key.startswith("COMPOSE_")
                        }
                        result = subprocess.run(
                            ["docker", "compose", "-f", compose_name, "config", "--format", "json"],
                            cwd=project,
                            env=environment,
                            capture_output=True,
                            text=True,
                            check=True,
                        )
                        core_environment = json.loads(result.stdout)["services"]["core"]["environment"]
                        self.assertEqual(values, {key: core_environment[key] for key in KEYS})

    def test_gpio_hardware_is_enabled_only_in_production_compose(self):
        examples = {
            "GPIO_GID": "997",
            "I2C_GID": "998",
            "SPI_GID": "999",
            "POSTGRES_PASSWORD": "example-password",
        }
        expected_devices = {"/dev/gpiochip0", "/dev/i2c-1", "/dev/spidev0.0"}
        for compose_name, expected_enabled in (("compose.yaml", "false"), ("prod-compose.yaml", "true")):
            with self.subTest(compose=compose_name):
                with tempfile.TemporaryDirectory() as directory:
                    project = Path(directory)
                    shutil.copy(ROOT / compose_name, project / compose_name)
                    (project / ".env").write_text(
                        "\n".join(f"{key}={value}" for key, value in examples.items()) + "\n",
                        encoding="utf-8",
                    )

                    environment = {
                        key: value
                        for key, value in os.environ.items()
                        if key not in (*KEYS, *examples) and not key.startswith("COMPOSE_")
                    }
                    result = subprocess.run(
                        ["docker", "compose", "-f", compose_name, "config", "--format", "json"],
                        cwd=project,
                        env=environment,
                        capture_output=True,
                        text=True,
                        check=True,
                    )
                    core = json.loads(result.stdout)["services"]["core"]
                    self.assertEqual(expected_enabled, core["environment"]["MINERVA_GPIO_ENABLED"])
                    mapped_devices = {device["target"] for device in core.get("devices", [])}
                    if expected_enabled == "true":
                        self.assertEqual(expected_devices, mapped_devices)
                        self.assertEqual(["997", "998", "999"], core["group_add"])
                    else:
                        self.assertEqual(set(), mapped_devices)

    def test_on_device_leds_do_not_require_the_hmi_service(self):
        with tempfile.TemporaryDirectory() as directory:
            project = Path(directory)
            shutil.copy(ROOT / "compose.yaml", project / "compose.yaml")
            (project / ".env").write_text("POSTGRES_PASSWORD=example-password\n", encoding="utf-8")

            environment = {
                key: value
                for key, value in os.environ.items()
                if key not in ("POSTGRES_PASSWORD", "HMI_BASE_URL") and not key.startswith("COMPOSE_")
            }
            result = subprocess.run(
                ["docker", "compose", "-f", "compose.yaml", "config", "--format", "json"],
                cwd=project,
                env=environment,
                capture_output=True,
                text=True,
                check=True,
            )
            compose = json.loads(result.stdout)
            core = compose["services"]["core"]

            self.assertNotIn("hmi", compose["services"])
            self.assertNotIn("HMI_BASE_URL", core["environment"])
            self.assertNotIn("hmi", core["depends_on"])
            self.assertIn("networked-neopixel", compose["services"])


if __name__ == "__main__":
    unittest.main()
