FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY . .
RUN ./gradlew :worker:bootJar --no-daemon -q
RUN cd /app/worker/build/libs && /bin/sh -c 'for f in worker-*.jar; do case "$f" in *-plain*) ;; *) cp "$f" app.jar; break ;; esac; done'

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/worker/build/libs/app.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]
