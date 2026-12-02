# syntax=docker/dockerfile:1
FROM node:24.23.0-bookworm-slim AS frontend-deps
WORKDIR /build
RUN npm install --global --no-audit --no-fund --allow-scripts=pnpm pnpm@12.23.0 \
    && test "$(pnpm --version)" = "12.23.0"
COPY package.json pnpm-lock.yaml pnpm-workspace.yaml ./
RUN --mount=type=cache,target=/pnpm/store pnpm install --frozen-lockfile --store-dir /pnpm/store

FROM frontend-deps AS frontend-build
COPY index.html tsconfig*.json vite.config.ts ./
COPY public ./public
COPY src ./src
RUN pnpm build

FROM nginxinc/nginx-unprivileged:1.30.0-alpine AS frontend
COPY deploy/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=frontend-build /build/dist /usr/share/nginx/html
EXPOSE 8080

FROM eclipse-temurin:21.0.13.1_2-jdk-noble AS backend-build
RUN apt-get update \
    && apt-get install -y --no-install-recommends unzip \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /build
COPY backend/.mvn ./.mvn
COPY backend/mvnw backend/pom.xml ./
COPY backend/src/main ./src/main
RUN --mount=type=cache,target=/root/.m2 sh ./mvnw -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:21.0.13.1_2-jre-noble AS backend
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 admin \
    && useradd --uid 10001 --gid admin --no-create-home admin
WORKDIR /app
COPY --from=backend-build --chown=10001:10001 /build/target/admin.jar /app/admin.jar
USER 10001:10001
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=65 -XX:+ExitOnOutOfMemoryError -Duser.timezone=UTC"
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "/app/admin.jar"]
