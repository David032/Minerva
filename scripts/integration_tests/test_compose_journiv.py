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


class ComposeJournivIntegrationTests(unittest.TestCase):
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
                        if configured:
                            contents.extend(f"{key}={value}" for key, value in values.items())
                        (project / ".env").write_text("\n".join(contents) + "\n", encoding="utf-8")

                        environment = {
                            key: value
                            for key, value in os.environ.items()
                            if key not in (*KEYS, "POSTGRES_PASSWORD") and not key.startswith("COMPOSE_")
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


if __name__ == "__main__":
    unittest.main()
