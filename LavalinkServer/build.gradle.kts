import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinJvm
import org.apache.tools.ant.filters.ReplaceTokens
import org.springframework.boot.gradle.tasks.bundling.BootJar
import org.springframework.boot.gradle.tasks.run.BootRun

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

    // Jars that bundle natives for every platform next to their classes.
    // For the musl build they are repacked into one jar with only the musl natives.
    val muslRepackedJars = listOf("lavaplayer-natives", "lavadsp", "native-loader")
    fun isMuslRepackedJar(name: String) = muslRepackedJars.any { name.matches(Regex("${Regex.escape(it)}-\\d.*\\.jar")) }

    val nativesJar = create<Jar>("muslNativesJar") {
        configurations.runtimeClasspath.get().filter { isMuslRepackedJar(it.name) }.forEach { file ->
            from(zipTree(file).matching {
                exclude { it.path.startsWith("natives/") && !it.path.startsWith("natives/linux-musl-") }
                exclude("META-INF/MANIFEST.MF")
            })
        }

        archiveBaseName = "musl-natives"
        archiveClassifier = "musl"
        // Only bundled into Lavalink-musl.jar, keep it out of build/libs
        destinationDirectory = layout.buildDirectory.dir("tmp/muslNatives")
    }


    withType<BootJar> {
        archiveFileName = "Lavalink.jar"

        if (findProperty("targetPlatform") == "musl") {
            archiveFileName = "Lavalink-musl.jar"
            // Exclude non-musl natives (repacked jars are re-added via the custom jar below)
            exclude {
                isMuslRepackedJar(it.name) ||
                    (it.name.startsWith("udpqueue-native-") && !it.name.contains("-musl-")) ||
                    (it.name.startsWith("natives-") && !it.name.contains("-musl-")) // libdave
            }

            // Add custom jar
            classpath(nativesJar.outputs)
            dependsOn(nativesJar)
        }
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
