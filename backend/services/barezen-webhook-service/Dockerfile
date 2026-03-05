# 服务镜像：运行时只保留 JRE
FROM eclipse-temurin:21-jre-alpine AS runtime

WORKDIR /app

COPY target/*.jar app.jar

# 业务端口与管理端口；管理端口不发布到公网
EXPOSE 8080 19090

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
