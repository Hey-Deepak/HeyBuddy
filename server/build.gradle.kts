plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    api(project(":shared"))
    api(libs.kotlinx.coroutines.core)

    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.websockets)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.pty4j)
    implementation(libs.logback.classic)

    testImplementation(kotlin("test"))
    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.test {
    useJUnitPlatform()
    // Tests start real tmux; an inherited TMUX would point them at the developer's own tmux server.
    environment.remove("TMUX")
}

// Dev only: the server without the Mac app, on a throwaway data dir, printing the pairing link.
tasks.register<JavaExec>("runDev") {
    group = "application"
    description = "Runs the Hey Buddy server with a temp data dir and prints the pairing link"
    mainClass.set("com.heybuddy.server.DevRunnerKt")
    classpath = sourceSets["main"].runtimeClasspath
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) })
}
