plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

kotlin {
    jvmToolchain(17)
}

application {
    mainClass.set("com.heybuddy.cli.MainKt")
    applicationName = "heybuddy"
}

dependencies {
    implementation(project(":shared"))
    implementation(project(":telemetry"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.websockets)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.jline.terminal)
    implementation(libs.jline.terminal.jni)
    // Ktor logs through slf4j; a CLI prints only its own lines.
    runtimeOnly(libs.slf4j.nop)

    testImplementation(kotlin("test"))
    testImplementation(project(":server"))
    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.jar {
    manifest {
        attributes("Implementation-Version" to project.version)
    }
}

tasks.test {
    useJUnitPlatform()
    // Tests start real tmux; an inherited TMUX would point them at the developer's own tmux server.
    environment.remove("TMUX")
}
