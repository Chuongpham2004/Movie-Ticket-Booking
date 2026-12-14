# Shared by every Spring service: docker build -f infra/docker/service.Dockerfile --build-arg SERVICE=movie-service .
# It packages the jar Gradle already built and tested, so the tested artifact is the shipped one.
FROM eclipse-temurin:21-jre-alpine AS layers
ARG SERVICE
WORKDIR /work
COPY services/${SERVICE}/build/libs/app.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination out

FROM eclipse-temurin:21-jre-alpine
RUN apk upgrade --no-cache && addgroup -S -g 10001 app && adduser -S -u 10001 -G app app
WORKDIR /app
# Least to most frequently changed, so a code change only pushes the last layer.
COPY --from=layers /work/out/dependencies/ ./
COPY --from=layers /work/out/spring-boot-loader/ ./
COPY --from=layers /work/out/snapshot-dependencies/ ./
COPY --from=layers /work/out/application/ ./
USER 10001
EXPOSE 8080
# Sized for the 320 MB container limit in compose.yaml.
ENV JAVA_TOOL_OPTIONS="-Xmx160m -XX:+UseSerialGC -XX:MaxMetaspaceSize=128m -XX:ReservedCodeCacheSize=48m -Xss512k -XX:+ExitOnOutOfMemoryError"
# The long start period is for small servers; a service is healthy as soon as one check passes.
HEALTHCHECK --interval=10s --timeout=3s --start-period=180s --start-interval=2s --retries=3 \
    CMD wget -q -O /dev/null http://127.0.0.1:8080/actuator/health/readiness || exit 1
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
