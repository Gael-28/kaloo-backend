FROM gradle:8.10-jdk21 AS build
WORKDIR /app
COPY . .
RUN chmod +x gradlew && ./gradlew installDist --no-daemon && rm -f build/install/*/bin/*.bat

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/build/install/* /app/
EXPOSE 8080
CMD ["sh", "-c", "exec /app/bin/*"]