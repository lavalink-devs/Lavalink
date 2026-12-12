FROM gcr.io/distroless/java25-debian13:nonroot

WORKDIR /opt/Lavalink/plugins
WORKDIR /opt/Lavalink

ARG TARGETARCH
COPY LavalinkServer/build/libs/Lavalink-linux-${TARGETARCH}.jar Lavalink.jar

ENTRYPOINT ["java", "--sun-misc-unsafe-memory-access=allow", "--enable-native-access=ALL-UNNAMED", "-jar"]

CMD ["Lavalink.jar"]
