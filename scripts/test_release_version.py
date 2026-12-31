import tempfile
import unittest
from pathlib import Path

import release_version


class ReleaseVersionTests(unittest.TestCase):
    def test_calculates_minor_and_major_versions_from_snapshot(self):
        self.assertEqual("0.6.0", release_version.calculate_release_version("0.5.2-SNAPSHOT", "minor"))
        self.assertEqual("1.0.0", release_version.calculate_release_version("0.5.2-SNAPSHOT", "major"))

    def test_calculates_versions_from_a_release_version(self):
        self.assertEqual("2.4.0", release_version.calculate_release_version("2.3.8", "minor"))
        self.assertEqual("3.0.0", release_version.calculate_release_version("2.3.8", "major"))

    def test_rejects_non_semantic_versions_and_unknown_release_types(self):
        with self.assertRaises(release_version.ReleaseVersionError):
            release_version.calculate_release_version("1.2-SNAPSHOT", "minor")
        with self.assertRaises(release_version.ReleaseVersionError):
            release_version.calculate_release_version("1.2.3", "patch")

    def test_updates_only_the_maven_project_version(self):
        pom = """<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <parent><version>4.2.0</version></parent>
  <groupId>com.minerva</groupId>
  <artifactId>Resonant</artifactId>
  <version>0.5.2-SNAPSHOT</version>
  <dependencies><dependency><version>1.2.3</version></dependency></dependencies>
</project>
"""
        with tempfile.TemporaryDirectory() as directory:
            pom_path = Path(directory) / "pom.xml"
            pom_path.write_text(pom, encoding="utf-8")

            release_version.update_project_version(pom_path, "0.6.0")

            contents = pom_path.read_text(encoding="utf-8")
            self.assertIn("<version>0.6.0</version>", contents)
            self.assertIn("<version>4.2.0</version>", contents)
            self.assertIn("<version>1.2.3</version>", contents)
            self.assertEqual("0.6.0", release_version.read_project_version(pom_path))

    def test_writes_only_release_image_tags(self):
        with tempfile.TemporaryDirectory() as directory:
            output_path = Path(directory) / "github-output"

            release_version.write_github_outputs(output_path, "1.2.3")

            self.assertEqual(
                "version=1.2.3\nminor_tag=1.2\nmajor_tag=1\n",
                output_path.read_text(encoding="utf-8"),
            )
            with self.assertRaises(release_version.ReleaseVersionError):
                release_version.write_github_outputs(output_path, "1.2.3-SNAPSHOT")


if __name__ == "__main__":
    unittest.main()
