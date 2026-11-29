import java.util.Properties

plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.kotlinx.serialization.json)

    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}

// The GA4 IDs come from the git-ignored local.properties at build time; without them analytics is off.
val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val measurementId = localProperties.getProperty("heybuddy.ga.mac.measurementId").orEmpty().trim()
val apiSecret = localProperties.getProperty("heybuddy.ga.mac.apiSecret").orEmpty().trim()

val analyticsConfig = tasks.register("analyticsConfig") {
    val outputDir = layout.buildDirectory.dir("generated/analyticsConfig")
    inputs.property("measurementId", measurementId)
    inputs.property("apiSecret", apiSecret)
    outputs.dir(outputDir)
    doLast {
        val file = outputDir.get().file("heybuddy/analytics.properties").asFile
        file.parentFile.mkdirs()
        file.writeText("measurementId=$measurementId\napiSecret=$apiSecret\n")
    }
}

sourceSets.main {
    resources.srcDir(analyticsConfig)
}

// Dev only: sends one of each event to GA4's validation endpoint, then one real event.
tasks.register<JavaExec>("checkAnalytics") {
    group = "verification"
    description = "Validates the GA4 events against Google's debug endpoint"
    mainClass.set("com.heybuddy.telemetry.AnalyticsCheckKt")
    classpath = sourceSets["main"].runtimeClasspath
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) })
}
