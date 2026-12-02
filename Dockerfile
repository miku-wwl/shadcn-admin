# syntax=docker/dockerfile:1
FROM node:24.23.0-bookworm-slim@sha256:f3690d9da7fcdea20facb2f14f08cbd0f6e442164d8b4bae44f11e850597b48f AS frontend-deps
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

FROM nginxinc/nginx-unprivileged:1.30.2-alpine@sha256:de3e40ec8b7debd7194fc798d4bbfb102c7f8b012b2c73032816b5f72393acdd AS frontend
USER root
RUN apk upgrade --no-cache
USER 101:101
ENV TRUSTED_PROXY_CIDR=127.0.0.1/32 NGINX_ENVSUBST_FILTER="^TRUSTED_PROXY_CIDR$"
COPY deploy/nginx.conf /etc/nginx/templates/default.conf.template
COPY --from=frontend-build /build/dist /usr/share/nginx/html
EXPOSE 8080

FROM eclipse-temurin:21.0.13.1_2-jdk-noble@sha256:a6f73619f3c753f282c0c407c5b9b97ca0885745153883fe9aa3aa1c0ee5b22b AS backend-build
RUN apt-get update \
    && apt-get install -y --no-install-recommends unzip \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /build
COPY backend/.mvn ./.mvn
COPY backend/mvnw backend/pom.xml ./
COPY backend/src/main ./src/main
RUN --mount=type=cache,target=/root/.m2 sh ./mvnw -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:21.0.13.1_2-jre-noble@sha256:4a673699672c04b06a19246c9e8e9ddfc2ef1bfc92a9a0848700703029a4f28b AS backend
RUN apt-get update \
    && apt-get upgrade -y --no-install-recommends \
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
