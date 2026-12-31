# syntax=docker/dockerfile:1

FROM maven:4.0.0-rc-7-eclipse-temurin-26 AS build
WORKDIR /workspace

COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -DskipTests dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -DskipTests package \
    && echo "Maven target artifacts:" \
    && ls -la /workspace/target \
    && set -- /workspace/target/Resonant-*.jar \
    && [ "$#" -eq 1 ] \
    && [ -f "$1" ] \
    && cp "$1" /workspace/app.jar

FROM eclipse-temurin:27-jre AS java-runtime

FROM ghcr.io/astral-sh/uv:python3.14-trixie-slim
COPY --from=java-runtime /opt/java/openjdk /opt/java/openjdk
ENV PATH="/opt/java/openjdk/bin:${PATH}"
WORKDIR /app

RUN apt-get update \
    && apt-get install --no-install-recommends --yes curl ffmpeg git gh libi2c-dev libgpiod-dev \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system --gid 10001 app \
    && groupadd --system --force gpio \
    && groupadd --system --force i2c \
    && groupadd --system --force spi \
    && groupadd --system --force dialout \
    && useradd --system --uid 10001 --gid 10001 --groups gpio,i2c,spi,dialout --create-home app

COPY --from=build /workspace/app.jar /app/app.jar
RUN test -s /app/app.jar

RUN cat <<'EOF' > /usr/local/bin/docker-entrypoint.sh
#!/usr/bin/env bash
set -euo pipefail

# Sync container group GIDs to match the host character devices mapped into the container
[ -e /dev/gpiochip0 ] && groupmod -o -g "$(stat -c '%g' /dev/gpiochip0)" gpio
[ -e /dev/i2c-1 ]     && groupmod -o -g "$(stat -c '%g' /dev/i2c-1)" i2c
[ -e /dev/spidev0.0 ] && groupmod -o -g "$(stat -c '%g' /dev/spidev0.0)" spi

# Drop root privileges to 'app' (10001:10001) and load its updated supplementary groups
exec setpriv --reuid=10001 --regid=10001 --init-groups java $JAVA_OPTS -jar /app/app.jar
EOF
RUN sed -i 's/\r$//' /usr/local/bin/docker-entrypoint.sh \
    && chmod 755 /usr/local/bin/docker-entrypoint.sh \
    && mkdir -p /MinervaOS \
    && chown -R app:app /app /MinervaOS

ENV JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 --enable-native-access=ALL-UNNAMED"
EXPOSE 8080

ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
