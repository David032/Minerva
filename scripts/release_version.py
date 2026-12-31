"""Calculate and update Resonant's Maven release version."""

import argparse
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


MAVEN_NAMESPACE = "http://maven.apache.org/POM/4.0.0"
PROJECT_ARTIFACT_ID = "Resonant"
VERSION_PATTERN = re.compile(r"^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(-SNAPSHOT)?$")


class ReleaseVersionError(ValueError):
    """Raised when a Maven project version cannot be safely released."""


def parse_version(version):
    """Return a version's numeric components and snapshot status."""
    match = VERSION_PATTERN.fullmatch(version)
    if not match:
        raise ReleaseVersionError(
            f"Unsupported project version {version!r}; expected MAJOR.MINOR.PATCH with an optional -SNAPSHOT suffix"
        )
    return tuple(int(match.group(index)) for index in range(1, 4)), bool(match.group(4))


def calculate_release_version(current_version, release_type):
    """Calculate the next minor or major semantic version."""
    (major, minor, patch), _ = parse_version(current_version)
    if release_type == "minor":
        return f"{major}.{minor + 1}.0"
    if release_type == "major":
        return f"{major + 1}.0.0"
    raise ReleaseVersionError(f"Unsupported release type {release_type!r}; choose minor or major")


def read_project_version(pom_path):
    """Read the Maven project's direct version element from its POM."""
    root = ET.parse(pom_path).getroot()
    version_element = root.find(f"{{{MAVEN_NAMESPACE}}}version")
    if version_element is None or not version_element.text:
        raise ReleaseVersionError(f"{pom_path} has no project version")
    return version_element.text.strip()


def update_project_version(pom_path, new_version):
    """Update only the Maven project version while preserving POM formatting."""
    parse_version(new_version)
    current_version = read_project_version(pom_path)
    project_version = re.compile(
        rf"(<artifactId>\s*{re.escape(PROJECT_ARTIFACT_ID)}\s*</artifactId>\s*<version>)([^<]+)(</version>)"
    )
    contents = Path(pom_path).read_text(encoding="utf-8")
    matches = list(project_version.finditer(contents))
    if len(matches) != 1 or matches[0].group(2).strip() != current_version:
        raise ReleaseVersionError(f"The project version in {pom_path} could not be safely matched")
    updated_contents, count = project_version.subn(
        lambda match: f"{match.group(1)}{new_version}{match.group(3)}",
        contents,
        count=1,
    )
    if count != 1:
        raise ReleaseVersionError(
            f"Could not uniquely locate the {PROJECT_ARTIFACT_ID} project version in {pom_path}"
        )
    Path(pom_path).write_text(updated_contents, encoding="utf-8")


def write_github_outputs(output_path, version):
    """Write release version and image tag components to a GitHub Actions output file."""
    (major, minor, _), is_snapshot = parse_version(version)
    if is_snapshot:
        raise ReleaseVersionError("A snapshot version cannot be published")
    with Path(output_path).open("a", encoding="utf-8") as output:
        output.write(f"version={version}\n")
        output.write(f"minor_tag={major}.{minor}\n")
        output.write(f"major_tag={major}\n")


def main(argv=None):
    """Run the release-version command-line interface."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("bump", "set", "read"))
    parser.add_argument("value", nargs="?", help="minor or major for bump; a version for set")
    parser.add_argument("--pom", type=Path, default=Path("core/pom.xml"))
    parser.add_argument("--github-output", type=Path)
    arguments = parser.parse_args(argv)

    try:
        current_version = read_project_version(arguments.pom)
        if arguments.action == "bump":
            if arguments.value not in ("minor", "major"):
                raise ReleaseVersionError("Choose minor or major for a release bump")
            new_version = calculate_release_version(current_version, arguments.value)
            update_project_version(arguments.pom, new_version)
            if arguments.github_output:
                write_github_outputs(arguments.github_output, new_version)
            print(new_version)
        elif arguments.action == "set":
            if not arguments.value:
                raise ReleaseVersionError("Provide the version to set")
            update_project_version(arguments.pom, arguments.value)
            print(arguments.value)
        else:
            if arguments.value:
                raise ReleaseVersionError("The read action does not accept a version argument")
            if arguments.github_output is None:
                raise ReleaseVersionError("The read action requires --github-output")
            write_github_outputs(arguments.github_output, current_version)
            print(current_version)
    except (OSError, ET.ParseError, ReleaseVersionError) as error:
        print(f"release version error: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
