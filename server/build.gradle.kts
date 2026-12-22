import com.apollographql.apollo.annotations.ApolloExperimental
import io.ktor.plugin.features.DockerImageRegistry

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.ktor)
    alias(libs.plugins.apollo)
    id("devi.kotlin.common")
}

group = "org.vorkinn.devi"

version = "1.0.0"

application {
    mainClass = "org.vorkinn.devi.ApplicationKt"
}

// The server's container image, which .github/workflows/deploy.yml pushes with `publishImage`. `buildImage` builds it
// to
// build/jib-image.tar without pushing. environmentVariables would end up in the image, so no secret goes there.
ktor {
    docker {
        jreVersion = JavaVersion.VERSION_21
        // Not the plugin's default, 21-jre: it's on Ubuntu 26.04, whose image ships pebble, built with a vulnerable Go,
        // and was behind on glibc's security fixes.
        customBaseImage = "eclipse-temurin:21-jre-noble"
        localImageName = "devi-server"
        imageTag = providers.environmentVariable("IMAGE_TAG").orElse("latest")
        externalRegistry =
            DockerImageRegistry.externalRegistry(
                username = providers.environmentVariable("REGISTRY_USERNAME"),
                password = providers.environmentVariable("REGISTRY_PASSWORD"),
                project = provider { "devi-server" },
                hostname = provider { "ghcr.io" },
                namespace = provider { "nvor-labs" },
            )
    }
}

// /data, where docker-compose.yml mounts its volume. A new volume takes over the image's permissions, and the server
// runs as nobody, so it has to be open to everyone.
jib {
    extraDirectories {
        permissions = mapOf("/data" to "777")
    }
}

dependencies {
    implementation(project(":core"))
    runtimeOnly(libs.logback) // Configured by logback.xml; no code names it.
    implementation(libs.google.auth.oauth2)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.rpc.krpc.ktor.server)
    implementation(libs.kotlinx.rpc.krpc.serialization.json)
    implementation(libs.ktor.server.auth)
    implementation(libs.ktor.server.auth.jwt)
    implementation(libs.ktor.serverCore)
    implementation(libs.ktor.serverNetty)
    implementation(libs.hivemq.mqttClient)
    implementation(libs.jsch)
    implementation(libs.snakeyaml.engine)
    implementation(libs.apollo.runtime)
    implementation(libs.apollo.adapters.core)
    testImplementation(libs.ktor.serverTestHost)
    testImplementation(libs.kotlin.testJunit)
    testImplementation(libs.apollo.mockServer)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.kotlinx.rpc.krpc.ktor.client)
    testImplementation(libs.kotlinx.serialization.json)
    testImplementation(libs.testcontainers)
}

apollo {
    service("github") {
        packageName.set("org.vorkinn.devi.github.graphql")
        introspection {
            endpointUrl.set("https://api.github.com/graphql")
            headers.put(
                "Authorization",
                providers.environmentVariable("GITHUB_TOKEN").orElse("").map { "Bearer $it" },
            )
            schemaFile.set(file("src/main/graphql/schema.graphqls"))
        }
        @OptIn(ApolloExperimental::class) generateDataBuilders.set(true)
        mapScalarToKotlinString("GitObjectID")
        mapScalarToKotlinString("URI")
        mapScalar(
            "DateTime",
            "kotlin.time.Instant",
            "com.apollographql.adapter.core.KotlinInstantAdapter",
        )
    }
}
