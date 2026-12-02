# Vaadin + Spring Boot + Maven wrapper, built and run the way v-herd does it.
# Build it locally the way v-herd does with: python3 vherd.py check
#
# Match the JDK to <java.version> in pom.xml (21 here).
FROM eclipse-temurin:21-jdk AS build
# The Node.js that Vaadin downloads needs libatomic, which this image does not carry.
RUN apt-get update && apt-get install -y --no-install-recommends libatomic1 && rm -rf /var/lib/apt/lists/*

WORKDIR /build
COPY . .

# v-herd passes these as --build-arg. Only the build stage sees them, so they never reach the
# runtime image or the application log. They do show in the v-herd build log, see SKILL.md.
ARG proKey=""
ARG offlinekey=""
# Maven profiles to activate, comma separated; empty activates none.
ARG mavenprofiles=""

# The cache mount keeps ~/.m2 between builds, which v-herd's BuildKit supports.
RUN --mount=type=cache,target=/root/.m2 \
    sh -c './mvnw -B clean package ${mavenprofiles:+-P${mavenprofiles}} -DskipTests \
        ${proKey:+-Dvaadin.proKey=${proKey}} ${offlinekey:+-Dvaadin.offlineKey=${offlinekey}}'

# Spring Boot 3.3 or newer: split the jar into layers. On older versions copy the jar instead.
RUN cp target/*.jar application.jar && \
    java -Djarmode=tools -jar application.jar extract --layers --destination extracted

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S app -G app
USER app
WORKDIR /application
COPY --from=build /build/extracted/dependencies/ ./
COPY --from=build /build/extracted/spring-boot-loader/ ./
COPY --from=build /build/extracted/snapshot-dependencies/ ./
COPY --from=build /build/extracted/application/ ./
# v-herd only routes to 8080.
EXPOSE 8080
# The heap takes this share of the container's hard memory limit; the rest is metaspace, threads
# and native memory. A runtime env var JAVA_TOOL_OPTIONS in the v-herd form overrides it.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "-jar", "application.jar"]
