#!/usr/bin/env bash
# Downloads the production Compose configuration and starts Resonant in the target directory.
set -euo pipefail

readonly RAW_BASE="https://raw.githubusercontent.com/David032/Resonant/refs/heads/dev"
readonly PROD_FILE="prod-compose.yaml"
readonly ENV_EXAMPLE=".env.example"

if (($# > 1)); then
  echo "Usage: $0 [target-directory]" >&2
  exit 2
fi

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
TARGET_DIR="${1:-$SCRIPT_DIR}"

if ! command -v docker >/dev/null 2>&1; then
  echo "Error: Docker is required. Install Docker Engine and start its service, then re-run." >&2
  exit 1
fi

if docker compose version >/dev/null 2>&1; then
  compose() { docker compose "$@"; }
elif command -v docker-compose >/dev/null 2>&1; then
  compose() { docker-compose "$@"; }
else
  echo "Error: Docker Compose (the 'docker compose' plugin or 'docker-compose') is required." >&2
  exit 1
fi

if ! docker info >/dev/null 2>&1; then
  echo "Error: Docker is not responding. Start Docker and ensure your account can access it." >&2
  exit 1
fi

if command -v curl >/dev/null 2>&1; then
  download() { curl -fsSL "$1" -o "$2"; }
elif command -v wget >/dev/null 2>&1; then
  download() { wget -q "$1" -O "$2"; }
else
  echo "Error: curl or wget is required to download the production files." >&2
  exit 1
fi

for required_command in awk chmod cmp mkdir mktemp mv rm stat; do
  if ! command -v "$required_command" >/dev/null 2>&1; then
    echo "Error: $required_command is required to prepare the deployment files." >&2
    exit 1
  fi
done

readonly -a GPIO_DEVICES=("/dev/gpiochip0" "/dev/i2c-1" "/dev/spidev0.0")
declare -a GPIO_DEVICE_GIDS=()
for device in "${GPIO_DEVICES[@]}"; do
  if ! device_info="$(LC_ALL=C stat -c '%F:%g' -- "$device" 2>/dev/null)"; then
    echo "Error: required GPIO device $device is not available." >&2
    echo "Enable the required GPIO, I2C and SPI interfaces on the Raspberry Pi, then re-run." >&2
    exit 1
  fi
  device_type="${device_info%:*}"
  device_gid="${device_info##*:}"
  if [[ "$device_type" != "character special file" || ! "$device_gid" =~ ^[0-9]+$ ]]; then
    echo "Error: $device is not a character device with a valid numeric group ID." >&2
    exit 1
  fi
  GPIO_DEVICE_GIDS+=("$device_gid")
done
GPIO_GID="${GPIO_DEVICE_GIDS[0]}"
I2C_GID="${GPIO_DEVICE_GIDS[1]}"
SPI_GID="${GPIO_DEVICE_GIDS[2]}"

mkdir -p -- "$TARGET_DIR"
TARGET_DIR="$(cd -- "$TARGET_DIR" && pwd -P)"
PROD_PATH="$TARGET_DIR/$PROD_FILE"
ENV_PATH="$TARGET_DIR/.env"

if [[ -e "$ENV_PATH" || -L "$ENV_PATH" ]]; then
  if ! awk -F= '
    $1 == "POSTGRES_PASSWORD" {
      value = substr($0, index($0, "=") + 1)
      gsub(/^[[:space:]]+|[[:space:]]+$/, "", value)
      if (value != "" && value != "\"\"" && value != "\047\047") found = 1
    }
    END { exit !found }
  ' "$ENV_PATH"; then
    echo "Error: $ENV_PATH already exists but has no non-empty POSTGRES_PASSWORD." >&2
    echo "Set POSTGRES_PASSWORD in that file and re-run; the installer will not overwrite it." >&2
    exit 1
  fi
elif ! command -v openssl >/dev/null 2>&1 && {
  ! command -v od >/dev/null 2>&1 || ! command -v tr >/dev/null 2>&1;
}; then
  echo "Error: openssl, or both od and tr, are required to generate a secure PostgreSQL password." >&2
  exit 1
fi

cd -- "$TARGET_DIR"
umask 077
TEMP_FILES=()
cleanup() {
  for file in "${TEMP_FILES[@]}"; do
    rm -f -- "$file"
  done
}
trap cleanup EXIT

if [[ ! -e "$PROD_PATH" && ! -L "$PROD_PATH" ]]; then
  compose_tmp="$(mktemp "$TARGET_DIR/.prod-compose.XXXXXX")"
  TEMP_FILES+=("$compose_tmp")
  echo "Downloading production Compose file..."
  if ! download "$RAW_BASE/$PROD_FILE" "$compose_tmp"; then
    echo "Error: failed to download $PROD_FILE." >&2
    exit 1
  fi
  if [[ -e "$PROD_PATH" || -L "$PROD_PATH" ]]; then
    echo "Error: $PROD_PATH appeared during installation; leaving it unchanged." >&2
    exit 1
  fi
  mv -- "$compose_tmp" "$PROD_PATH"
  chmod 644 "$PROD_PATH"
fi

if [[ ! -e "$ENV_PATH" && ! -L "$ENV_PATH" ]]; then
  if command -v openssl >/dev/null 2>&1; then
    if ! postgres_password="$(openssl rand -hex 32)"; then
      echo "Error: could not generate a secure PostgreSQL password with openssl." >&2
      exit 1
    fi
  else
    if ! postgres_password="$(od -An -N32 -tx1 /dev/urandom | tr -d ' \n')"; then
      echo "Error: could not generate a secure PostgreSQL password from /dev/urandom." >&2
      exit 1
    fi
  fi
  if [[ ! "$postgres_password" =~ ^[[:xdigit:]]{64}$ ]]; then
    echo "Error: password generation did not return 32 random bytes." >&2
    exit 1
  fi

  example_tmp="$(mktemp "$TARGET_DIR/.env-example.XXXXXX")"
  env_tmp="$(mktemp "$TARGET_DIR/.env.XXXXXX")"
  TEMP_FILES+=("$example_tmp" "$env_tmp")
  echo "Downloading environment template..."
  if ! download "$RAW_BASE/$ENV_EXAMPLE" "$example_tmp"; then
    echo "Error: failed to download $ENV_EXAMPLE." >&2
    exit 1
  fi
  if ! awk -v password="$postgres_password" '
    BEGIN { count = 0 }
    /^POSTGRES_PASSWORD=/ {
      print "POSTGRES_PASSWORD=" password
      count++
      next
    }
    { print }
    END { if (count != 1) exit 1 }
  ' "$example_tmp" > "$env_tmp"; then
    echo "Error: $ENV_EXAMPLE must contain exactly one POSTGRES_PASSWORD= entry." >&2
    exit 1
  fi
  chmod 600 "$env_tmp"
  if [[ -e "$ENV_PATH" || -L "$ENV_PATH" ]]; then
    echo "Error: $ENV_PATH appeared during installation; leaving it unchanged." >&2
    exit 1
  fi
  mv -- "$env_tmp" "$ENV_PATH"
  unset postgres_password
  echo "Created $ENV_PATH with a generated PostgreSQL password (permissions 600)."
fi

update_gpio_group_ids() {
  local env_tmp
  env_tmp="$(mktemp "$TARGET_DIR/.env.XXXXXX")"
  TEMP_FILES+=("$env_tmp")
  if ! awk \
    -v gpio_gid="$GPIO_GID" \
    -v i2c_gid="$I2C_GID" \
    -v spi_gid="$SPI_GID" '
      function trim(value) {
        sub(/^[[:space:]]+/, "", value)
        sub(/[[:space:]]+$/, "", value)
        return value
      }
      {
        line = $0
        key = line
        sub(/^[[:space:]]*/, "", key)
        sub(/[[:space:]]*=.*/, "", key)
        if (key == "GPIO_GID" || key == "I2C_GID" || key == "SPI_GID") {
          count[key]++
          if (count[key] > 1) {
            duplicate = key
            next
          }
          value = line
          sub(/^[^=]*=/, "", value)
          value = trim(value)
          if (value == "" || value == "\"\"" || value == sprintf("%c%c", 39, 39)) {
            if (key == "GPIO_GID") print "GPIO_GID=" gpio_gid
            else if (key == "I2C_GID") print "I2C_GID=" i2c_gid
            else print "SPI_GID=" spi_gid
          } else {
            print line
          }
          next
        }
        print line
      }
      END {
        if (duplicate != "") {
          print "Error: duplicate " duplicate " entries in .env." > "/dev/stderr"
          exit 1
        }
        if (!count["GPIO_GID"]) print "GPIO_GID=" gpio_gid
        if (!count["I2C_GID"]) print "I2C_GID=" i2c_gid
        if (!count["SPI_GID"]) print "SPI_GID=" spi_gid
      }
    ' "$ENV_PATH" > "$env_tmp"; then
    echo "Error: could not safely update GPIO group IDs in $ENV_PATH." >&2
    exit 1
  fi
  if cmp -s "$ENV_PATH" "$env_tmp"; then
    return
  fi
  if [[ -L "$ENV_PATH" ]]; then
    echo "Error: $ENV_PATH is a symlink and needs GPIO group IDs; set them in the target file manually." >&2
    exit 1
  fi
  chmod 600 "$env_tmp"
  mv -- "$env_tmp" "$ENV_PATH"
  echo "Configured missing GPIO group IDs in $ENV_PATH (permissions 600)."
}

update_gpio_group_ids

# Compose gives shell variables precedence over .env; use the saved credentials and detected device groups.
unset POSTGRES_PASSWORD GPIO_GID I2C_GID SPI_GID || true
compose -f "$PROD_FILE" config --quiet
echo "Starting the production deployment..."
compose -f "$PROD_FILE" up -d
compose -f "$PROD_FILE" ps
echo "Resonant is running. Deployment files: $TARGET_DIR"
echo "Open http://localhost:8080; see https://github.com/David032/Resonant/blob/dev/docs/reference.md for optional integrations."
