FROM azul/zulu-openjdk-alpine:25-jre-headless-latest

RUN apk add --no-cache libgcc

# Run as non-root user
RUN addgroup -g 322 -S lavalink && \
    adduser -u 322 -S lavalink lavalink

WORKDIR /opt/Lavalink

RUN chown -R lavalink:lavalink /opt/Lavalink

USER lavalink

RUN mkdir -p plugins

ARG TARGETARCH
COPY LavalinkServer/build/libs/Lavalink-linux-musl-${TARGETARCH}.jar Lavalink.jar

ENTRYPOINT ["java", "--sun-misc-unsafe-memory-access=allow", "--enable-native-access=ALL-UNNAMED", "-jar", "Lavalink.jar"]
