FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY . .
RUN ./gradlew :upload-api:bootJar --no-daemon -q
RUN cd /app/upload-api/build/libs && /bin/sh -c 'for f in upload-api-*.jar; do case "$f" in *-plain*) ;; *) cp "$f" app.jar; break ;; esac; done'

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/upload-api/build/libs/app.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
