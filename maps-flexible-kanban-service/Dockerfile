# 先在仓内 `mvn -DskipTests package`，再 docker compose --profile app build。
# 私有 Maven 依赖不在镜像里编。
ARG JRE_IMAGE=eclipse-temurin:17-jre-jammy
FROM ${JRE_IMAGE}
ARG APT_MIRROR=mirrors.aliyun.com
RUN if [ -f /etc/apt/sources.list ]; then \
      sed -i "s|archive.ubuntu.com|${APT_MIRROR}|g; s|security.ubuntu.com|${APT_MIRROR}|g" /etc/apt/sources.list; \
    fi \
    && apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY target/maps-flexible-kanban-*.jar /app/app.jar
ENV SPRING_PROFILES_ACTIVE=prd \
    KANBAN_DB=sqlite \
    KANBAN_DB_URL=jdbc:sqlite:/data/kanban.db
VOLUME ["/data"]
EXPOSE 8010
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
