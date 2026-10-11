# 后端镜像：多阶段构建，构建上下文是 mianshiya-next-backend 目录。
#
#   docker build -t mianshiya-backend .
#
# 国内直连 Docker Hub 和 Maven Central 都很慢，所以基础镜像和 Maven 仓库都做成了构建参数，
# 换源不用改 Dockerfile：docker build --build-arg MAVEN_MIRROR=https://.../public .

# ---------- 构建阶段 ----------
ARG BUILDER_IMAGE=docker.m.daocloud.io/library/maven:3.9-eclipse-temurin-11
ARG RUNTIME_IMAGE=docker.m.daocloud.io/library/eclipse-temurin:11-jre-jammy

FROM ${BUILDER_IMAGE} AS builder

# Maven 镜像源写进独立的 settings 文件：/root/.m2 会被下面的缓存挂载盖住，
# 所以这份配置必须放在挂载目录之外，否则镜像源不生效、还是会去中央仓库慢慢下载
ARG MAVEN_MIRROR=https://maven.aliyun.com/repository/public
RUN printf '<settings><mirrors><mirror><id>mirror</id><mirrorOf>central</mirrorOf><url>%s</url></mirror></mirrors></settings>' "${MAVEN_MIRROR}" > /opt/maven-settings.xml

WORKDIR /build
# lib/ 是 system scope 依赖（hotkey-client），pom 按 ${project.basedir}/lib 引它，缺文件依赖解析直接失败
COPY pom.xml ./
COPY lib ./lib
COPY src ./src
# 用 BuildKit 缓存挂载复用本地仓库，而不是 dependency:go-offline 单独分层：
# go-offline 会把 system scope 的本地 jar 也当成要去仓库下载的 artifact，直接构建失败（实测），
# 而缓存挂载在「改一行业务代码」的场景下同样不会重新下载依赖，还不用维护一个预热层
RUN --mount=type=cache,target=/root/.m2 mvn -B -s /opt/maven-settings.xml -DskipTests package

# ---------- 运行阶段 ----------
FROM ${RUNTIME_IMAGE}

# 运行镜像默认没有 curl，健康检查要用它探端口
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

# 业务进程不用 root 跑，容器被突破时少一层默认权限
RUN groupadd --gid 1001 app && useradd --uid 1001 --gid app --no-create-home --shell /usr/sbin/nologin app

WORKDIR /app
COPY --from=builder /build/target/mianshiya-next-backend-*.jar app.jar
# Sentinel 规则文件落在 ${user.dir}/sentinel（见 SentinelRulesManager），日志默认落在 ${user.home}/logs/csp，
# 而运行用户是 --no-create-home 建的，home 目录不存在、也创建不了 → 启动直接失败。
# 所以规则目录和日志目录都在镜像里建好，日志目录再用 JVM 参数指到这里；
# 想保留 Dashboard 调整过的规则，compose 里给 /app/sentinel 挂卷
RUN mkdir -p /app/sentinel /app/logs/csp && chown -R app:app /app

# 堆上限按容器内存的百分比给，避免写死 -Xmx 之后改 memory limit 要重新构建镜像
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom -Dcsp.sentinel.log.dir=/app/logs/csp"
ENV SPRING_PROFILES_ACTIVE=prod

USER app
EXPOSE 8101

# /user/get/login 未登录时返回 HTTP 200 + code 40100：不碰数据库、不依赖种子数据，
# 能证明 Tomcat 和路由已经起来了（Druid 初始连接池建不起来的话应用根本启动不到这一步）
HEALTHCHECK --interval=10s --timeout=5s --start-period=60s --retries=6 \
    CMD curl -fsS http://127.0.0.1:8101/api/user/get/login > /dev/null || exit 1

# sh -c + exec：让 java 成为 PID 1，docker stop 发出的 SIGTERM 才能传到 JVM，
# 配合 server.shutdown=graceful 把在途请求处理完再退出
CMD ["sh", "-c", "exec java ${JAVA_OPTS} -jar /app/app.jar --spring.profiles.active=${SPRING_PROFILES_ACTIVE}"]
