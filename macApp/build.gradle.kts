import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvmToolchain(17)
}

// The heybuddy command ships inside the app: its jars go to the app resources, run by the app's own Java.
val cliRuntime: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        attribute(TargetJvmEnvironment.TARGET_JVM_ENVIRONMENT_ATTRIBUTE, objects.named(TargetJvmEnvironment.STANDARD_JVM))
    }
}

val cliJars = tasks.register<Sync>("cliJars") {
    from(cliRuntime)
    into(layout.buildDirectory.dir("cliResources/common/cli"))
}

dependencies {
    cliRuntime(project(":cli"))
    implementation(project(":server"))
    implementation(project(":base"))
    implementation(project(":telemetry"))
    implementation(libs.slf4j.api)

    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.jb.lifecycle.viewmodel)
    implementation(libs.jb.lifecycle.runtime)
    implementation(libs.jb.navigation.compose)
    implementation(libs.zxing.core)

    testImplementation(kotlin("test"))
}

compose.desktop {
    application {
        mainClass = "com.heybuddy.mac.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg)
            appResourcesRootDir.set(layout.buildDirectory.dir("cliResources"))
            packageName = "Hey Buddy"
            packageVersion = "1.0.0"
            description = "See and answer your Mac's Claude terminals from your phone."
            vendor = "Hey Buddy"
            // From suggestRuntimeModules, plus jdk.crypto.ec for HTTPS (the Tailscale download), which jdeps can't see.
            modules("java.instrument", "java.management", "java.naming", "jdk.jfr", "jdk.unsupported", "jdk.crypto.ec")

            macOS {
                bundleID = "com.heybuddy.mac"
            }
        }
    }
}

tasks.matching { it.name == "prepareAppResources" }.configureEach {
    dependsOn(cliJars)
}
