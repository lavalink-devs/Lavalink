import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinJvm
import org.apache.tools.ant.filters.ReplaceTokens
import org.springframework.boot.gradle.tasks.bundling.BootJar
import org.springframework.boot.gradle.tasks.run.BootRun
import java.util.zip.ZipFile

plugins {
    application
    kotlin("jvm")
    id("org.jetbrains.dokka")
    kotlin("plugin.serialization")
    alias(libs.plugins.maven.publish.base)
}

apply(plugin = "org.springframework.boot")
apply(plugin = "com.gorylenko.gradle-git-properties")
apply(plugin = "org.ajoberstar.grgit")
apply(plugin = "com.adarshr.test-logger")
apply(plugin = "kotlin")
apply(plugin = "kotlin-spring")

group = "dev.arbjerg.lavalink"
description = "Play audio to discord voice channels"

application {
    mainClass = "lavalink.server.Launcher"
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
}

kotlin {
    sourceSets {
        all {
            languageSettings.optIn("kotlinx.serialization.ExperimentalSerializationApi")
            languageSettings.optIn("nl.adaptivity.xmlutil.ExperimentalXmlUtilApi")
        }
    }
}

configurations {
    compileOnly {
        extendsFrom(annotationProcessor.get())
    }
}

dependencies {
    implementation(projects.protocol)
    implementation(projects.pluginApi) {
        exclude(group = "org.springframework.boot", module = "spring-boot-starter-tomcat")
    }

    implementation(libs.xmlutil.jdk)
    implementation(libs.xmlutil.serialization)

    implementation(libs.bundles.metrics)
    implementation(libs.spring.cloud.config)
    implementation(libs.bundles.spring) {
        exclude(group = "org.springframework.boot", module = "spring-boot-starter-tomcat")
    }

    implementation(libs.koe) {
        // This version of SLF4J does not recognise Logback 1.2.3
        exclude(group = "org.slf4j", module = "slf4j-api")
    }
    implementation(libs.koe.udpqueue) {
        exclude(module="udp-queue")
    }
    implementation(libs.bundles.libdave.natives)
    implementation(libs.bundles.udpqueue.natives) {
        exclude(group = "com.sedmelluq", module = "lava-common")
    }
    runtimeOnly(libs.libdave.ffm) {
        attributes {
            // The bytecode is not compatible with project's target (Java 17).
            // Koe loads the classes via reflection on compatible JVM versions.
            attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 22)
        }
    }

    implementation(libs.lavaplayer)
    implementation(libs.lavaplayer.ip.rotator)

    implementation(libs.lavadsp)
    implementation(libs.kotlin.reflect)
    implementation(libs.logback)
    implementation(libs.sentry.logback)
    implementation(libs.oshi) {
        // This version of SLF4J does not recognise Logback 1.2.3
        exclude(group = "org.slf4j", module = "slf4j-api")
    }

    testImplementation(libs.spring.boot.test)
}

tasks {
    build {
        doLast {
            println("Version: $version")
        }
    }

    processResources {
        val tokens = mapOf(
            "project.version"    to project.version,
            "project.groupId"    to project.group,
            "project.artifactId" to "Lavalink-Server",
            "env.BUILD_TIME"     to System.currentTimeMillis().toString()
        )

        filter(ReplaceTokens::class, mapOf("tokens" to tokens))
        copy {
            from("application.yml.example")
            into(layout.buildDirectory.dir("resources/main"))
        }
    }

    // https://stackoverflow.com/questions/41444916/multiple-artifacts-issue-with-deploying-zip-to-nexus
    named<AbstractArchiveTask>("bootDistTar") {
        archiveClassifier = "bootTar"
    }

    named<AbstractArchiveTask>("bootDistZip") {
        archiveClassifier = "bootZip"
    }

    named<Test>("test") {
        useJUnitPlatform()
    }

    val bootJar = named<BootJar>("bootJar") {
        archiveFileName = "Lavalink.jar"
    }

    // Lavalink-<platform>.jar with only the natives for that platform, built by `platformJars`.
    // Lavalink.jar keeps the natives for every platform.
    // Platforms are named like the native folders of lavaplayer (the Dockerfiles map Docker's TARGETARCH to them).
    // Libraries that don't ship a platform's folder keep the first fallback they do ship:
    // lavaplayer has armhf & aarch32 builds (picked by os.arch), the other libraries only arm.
    // lavaplayer also ships macOS natives per arch, the other libraries only the universal darwin build.
    val targetPlatforms = mapOf(
        "linux-x86-64" to listOf(),
        "linux-x86" to listOf(),
        "linux-aarch64" to listOf(),
        "linux-arm" to listOf(),
        "linux-armhf" to listOf("linux-arm"),
        "linux-aarch32" to listOf("linux-arm"),
        "linux-musl-x86-64" to listOf(),
        "linux-musl-aarch64" to listOf(),
        "linux-bionic-aarch64" to listOf(), // Android, e.g. Termux
        "win-x86-64" to listOf(),
        "win-x86" to listOf(),
        "win-aarch64" to listOf(),
        "darwin" to listOf(), // universal x86-64 & aarch64
        "darwin-aarch64" to listOf("darwin"),
        "darwin-x86-64" to listOf("darwin"),
    )
    fun pickPlatform(preferred: List<String>, available: Collection<String>) = preferred.firstOrNull { it in available }

    // Jars with one native platform each: udpqueue-native-<platform>-<version>.jar & natives-<platform>-<version>.jar (libdave)
    val singlePlatformJar = Regex("^(udpqueue-native|natives)-(.+?)-\\d+\\.\\d+\\.\\d+.*\\.jar$")
    // Platforms each of those libraries ships, e.g. udpqueue-native -> [linux-arm, linux-x86-64, ...]
    val singlePlatformJarPlatforms by lazy {
        configurations.runtimeClasspath.get().mapNotNull { singlePlatformJar.find(it.name) }
            .groupBy({ it.groupValues[1] }, { it.groupValues[2] })
    }

    // Jars that bundle natives for every platform next to their classes.
    // They are repacked into one jar with only the target platforms' natives.
    val repackedJars = listOf("lavaplayer-natives", "lavadsp", "native-loader")
    // Versions are releases (2.2.7) or commit snapshots (<40 hex chars>-SNAPSHOT)
    fun isRepackedJar(name: String) =
        repackedJars.any { name.matches(Regex("${Regex.escape(it)}-(\\d|[0-9a-f]{40}-SNAPSHOT).*\\.jar")) }

    val platformJars = targetPlatforms.map { (targetPlatform, fallbacks) ->
        val nativePlatforms = listOf(targetPlatform) + fallbacks
        val taskSuffix = targetPlatform.split("-").joinToString("") { it.replaceFirstChar(Char::uppercase) }

        val nativesJar = register<Jar>("nativesJar$taskSuffix") {
            val runtimeClasspath = configurations.runtimeClasspath.get()
            from(provider {
                runtimeClasspath.filter { isRepackedJar(it.name) }.map { file ->
                    val available = ZipFile(file).use { zip ->
                        zip.entries().asSequence()
                            .mapNotNull { it.name.split("/").takeIf { p -> p[0] == "natives" && p.size > 2 }?.get(1) }
                            .toSet()
                    }
                    val platform = pickPlatform(nativePlatforms, available)
                    zipTree(file).matching {
                        exclude { it.path.startsWith("natives/") && it.path.split("/")[1] != platform }
                        exclude("META-INF/MANIFEST.MF")
                    }
                }
            })

            archiveBaseName = "lavalink-natives"
            archiveClassifier = targetPlatform
            // Only bundled into Lavalink-<targetPlatform>.jar, keep it out of build/libs
            destinationDirectory = layout.buildDirectory.dir("tmp/platformNatives")
        }

        register<BootJar>("bootJar$taskSuffix") {
            group = "build"
            description = "Assembles Lavalink-$targetPlatform.jar with only the $targetPlatform natives."

            mainClass = bootJar.flatMap { it.mainClass }
            targetJavaVersion = bootJar.flatMap { it.targetJavaVersion }
            classpath(bootJar.map { it.classpath })
            resolvedArtifacts(configurations.runtimeClasspath.flatMap { it.incoming.artifacts.resolvedArtifacts })
            archiveFileName = "Lavalink-$targetPlatform.jar"

            // Exclude natives for other platforms (repacked jars are re-added via the custom jar below)
            exclude {
                isRepackedJar(it.name) ||
                    singlePlatformJar.find(it.name)?.let { m ->
                        m.groupValues[2] != pickPlatform(nativePlatforms, singlePlatformJarPlatforms.getValue(m.groupValues[1]))
                    } == true
            }

            // Add custom jar
            classpath(nativesJar)

            // Bouncy Castle (~8 MB) is only needed for PEM RSA keys in `encrypt.key`
            exclude { it.name.startsWith("bcprov-") }
        }
    }

    register("platformJars") {
        group = "build"
        description = "Assembles Lavalink-<platform>.jar for every platform."
        dependsOn(platformJars)
    }

    // Lavalink.jar keeps the natives for every platform, but of lavaplayer's macOS natives only the universal
    // darwin build: darwin-aarch64 & darwin-x86-64 are only needed for the smaller Lavalink-darwin-<arch>.jar
    val lavaplayerNatives = configurations.runtimeClasspath.map { it.filter { f -> f.name.startsWith("lavaplayer-natives-") } }
    val universalLavaplayerNatives = register<Jar>("universalLavaplayerNatives") {
        from(lavaplayerNatives.map { files -> files.map { zipTree(it) } }) {
            exclude("natives/darwin-*/**", "META-INF/MANIFEST.MF")
        }
        // Same name as the original, so the platform jars drop it like the original
        archiveFileName = lavaplayerNatives.map { it.singleFile.name }
        destinationDirectory = layout.buildDirectory.dir("tmp/universalNatives")
    }

    bootJar.configure {
        exclude { it.file in lavaplayerNatives.get() }
        classpath(universalLavaplayerNatives)
    }

    withType<BootRun> {
        dependsOn("compileTestJava")

        //pass in custom jvm args
        // source: https://stackoverflow.com/a/25079415
        // example: ./gradlew bootRun -PjvmArgs="--illegal-access=debug -Dwhatever=value"
        if (project.hasProperty("jvmArgs")) {
            val args = project.property("jvmArgs")
                .toString()
                .split("\\s".toPattern())

            jvmArgs?.addAll(args)
        }
    }
}

mavenPublishing {
    configure(KotlinJvm(JavadocJar.Dokka("dokkaHtml")))
    pom {
        name = "Lavalink Server"
        description = "Lavalink Server"
    }
}

publishing {
    publications {
        named<MavenPublication>("maven") {
            artifact(tasks.named("bootJar"))
        }
    }
}
