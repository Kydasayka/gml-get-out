plugins {
    id("java")
    id("net.neoforged.moddev") version "2.0.148"
}

group = property("mod_group") as String
version = property("mod_version") as String

base {
    archivesName = "gml-get-out"
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
    withSourcesJar()
}

neoForge {
    version = property("neo_version") as String
    validateAccessTransformers = true

    runs {
        create("client") {
            client()
            jvmArguments.add("-Dmixin.debug.export=true")
            jvmArguments.add("-Dgmlgetout.dev=true")
        }
    }

    mods {
        create("gmlgetout") {
            sourceSet(sourceSets.main.get())
        }
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("io.github.rctcwyvrn:blake3:1.3")
    jarJar("io.github.rctcwyvrn:blake3:1.3") {
        version {
            strictly("[1.3,1.4)")
            prefer("1.3")
        }
    }

    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("com.google.code.gson:gson:2.11.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.slf4j:slf4j-api:2.0.16")
    testRuntimeOnly("org.slf4j:slf4j-simple:2.0.16")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:deprecation", "-Xlint:unchecked"))
}

/**
 * Built-in presets live in the repository-level presets/ folder so the exact files used by the jar can be uploaded
 * to GitHub for auto-update. This copies them into the mod resources without duplicating the JSON in src/.
 */
tasks.processResources {
    from("presets") {
        into("assets/gmlgetout/presets")
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    systemProperty("gmlgetout.test", "true")
    maxHeapSize = "1G"
}

tasks.jar {
    manifest {
        attributes(
            "Implementation-Title" to "GML: Get Out!",
            "Implementation-Version" to project.version,
            "Implementation-Vendor" to "GML: Get Out! contributors",
            "MixinConfigs" to "gmlgetout.mixins.json"
        )
    }
}
