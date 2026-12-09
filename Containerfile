# syntax=docker/dockerfile:1

FROM node:22-bookworm AS web
WORKDIR /build/web
RUN corepack enable
COPY web/package.json web/pnpm-lock.yaml ./
RUN pnpm install --frozen-lockfile
COPY web/ ./
RUN pnpm build

FROM maven:3.9-eclipse-temurin-21 AS server
WORKDIR /build
COPY server-java/ ./server-java/
COPY --from=web /build/web/dist ./web/dist
RUN mvn -B -ntp -f server-java/pom.xml -Pfrontend -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre-jammy
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 shyid \
    && useradd --uid 10001 --gid 10001 --home-dir /app --no-create-home --shell /usr/sbin/nologin shyid

WORKDIR /app
COPY --from=server --chown=10001:10001 /build/server-java/target/shyid-server-0.1.0-SNAPSHOT.jar /app/app.jar

USER 10001:10001
EXPOSE 8088

ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -Dfile.encoding=UTF-8"

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=5 \
  CMD curl -fsS http://localhost:8088/healthz || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
