import com.apollographql.apollo.annotations.ApolloExperimental

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.ktor)
    alias(libs.plugins.apollo)
}

group = "org.vorkinn.devi"
version = "1.0.0"
application {
    mainClass = "org.vorkinn.devi.ApplicationKt"
}

dependencies {
    api(project(":core"))
    implementation(libs.logback)
    implementation(libs.kotlinx.rpc.krpc.ktor.server)
    implementation(libs.kotlinx.rpc.krpc.serialization.json)
    implementation(libs.ktor.serverCore)
    implementation(libs.ktor.serverNetty)
    implementation(libs.apollo.runtime)
    implementation(libs.apollo.adapters.core)
    testImplementation(libs.ktor.serverTestHost)
    testImplementation(libs.kotlin.testJunit)
    testImplementation(libs.apollo.mockServer)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.kotlinx.rpc.krpc.ktor.client)
    testImplementation(libs.kotlinx.serialization.json)
}

apollo {
    service("github") {
        packageName.set("org.vorkinn.devi.github.graphql")
        introspection {
            endpointUrl.set("https://api.github.com/graphql")
            headers.put("Authorization", "Bearer ${System.getenv("GITHUB_TOKEN")}")
            schemaFile.set(file("src/main/graphql/schema.graphqls"))
        }
        @OptIn(ApolloExperimental::class)
        generateDataBuilders.set(true)
        mapScalarToKotlinString("URI")
        mapScalar(
            "DateTime",
            "kotlin.time.Instant",
            "com.apollographql.adapter.core.KotlinInstantAdapter",
        )
    }
}
