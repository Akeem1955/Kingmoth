# The KingMoth server image. It packages the distribution that `./gradlew :server:installDist` builds, so the
# Android modules never need an SDK inside the image build. Temurin's JRE image is glibc-based, which argon2-jvm's
# native library needs.
FROM eclipse-temurin:21-jre

RUN useradd --system --uid 10001 kingmoth
COPY build/install/server /opt/kingmoth-server
USER 10001

# Run through sh: an upload from Windows does not keep the start script's executable bit.
ENTRYPOINT ["sh", "/opt/kingmoth-server/bin/server"]
