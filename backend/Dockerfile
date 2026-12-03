# Build stage: the JDK image provides Java 25, so the Gradle toolchain needs no download.
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
RUN ./gradlew --no-daemon --quiet dependencies > /dev/null
COPY src src
RUN ./gradlew --no-daemon --quiet bootJar

FROM eclipse-temurin:25-jre
RUN useradd --system --uid 10001 szozsak
COPY --from=build /src/build/libs/app.jar /app/app.jar
USER szozsak
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
