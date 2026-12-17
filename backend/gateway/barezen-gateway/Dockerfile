# 网关镜像：分层构建，运行时只保留 JRE
FROM eclipse-temurin:21-jre-alpine AS runtime

WORKDIR /app

# 非 root 运行，与其他服务保持一致
RUN addgroup -S app && adduser -S -G app -u 10001 app

COPY target/barezen-gateway-*.jar app.jar

RUN chown -R app:app /app

USER 10001

# 业务端口与管理端口；管理端口不发布到公网
EXPOSE 8080 19090

# 容器内存按 cgroup 上限计算，不依赖固定堆大小
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/app.jar"]
