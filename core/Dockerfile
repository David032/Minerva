# syntax=docker/dockerfile:1

FROM maven:4.0.0-rc-7-eclipse-temurin-26 AS build
WORKDIR /workspace

COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -DskipTests dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -DskipTests package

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
    && groupadd --system --force dialout \
    && groupadd --system --force spi \
    && useradd --system --uid 10001 --gid 10001 --groups gpio,i2c,dialout,spi --create-home app


COPY --from=build /workspace/target/*-SNAPSHOT.jar /app/app.jar
RUN mkdir -p /MinervaOS && chown -R app:app /app /MinervaOS
USER app

ENV JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 --enable-native-access=ALL-UNNAMED"
EXPOSE 8080

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
