// RBI Terrain: a terrain editor for real and made-up places. rbiterrain-core is the engine and command line,
// rbiterrain-app the window. Built with Java 21 for Java 8, so one build runs on Windows 7 to 11, old and new Linux,
// FreeBSD and Mac. No dependencies but JUnit 5 for the tests. The version comes from -PrbiterrainVersion=1.2.3; local builds are
// 0.0.0-dev.

allprojects {
    group = "xyz.etworks.rbiterrain"
    version = providers.gradleProperty("rbiterrainVersion").getOrElse("0.0.0-dev")
}

subprojects {
    apply(plugin = "java")

    repositories {
        mavenCentral()
    }

    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion.set(JavaLanguageVersion.of(21))
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(8)
        options.compilerArgs.addAll(listOf("-Xlint:all,-serial,-processing,-options", "-Werror"))
    }

    dependencies {
        "testImplementation"(platform("org.junit:junit-bom:5.11.3"))
        "testImplementation"("org.junit.jupiter:junit-jupiter")
        "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        systemProperty("java.awt.headless", "true")
        testLogging {
            events("failed", "skipped")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }

    // The same tests on Java 8 itself: ./gradlew test8 (CI does this on Windows and Linux).
    val test = tasks.named<Test>("test")
    val toolchains = extensions.getByType<JavaToolchainService>()
    tasks.register<Test>("test8") {
        testClassesDirs = test.get().testClassesDirs
        classpath = test.get().classpath
        javaLauncher.set(toolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(8)) })
    }

    tasks.withType<Jar>().configureEach {
        isPreserveFileTimestamps = false
        isReproducibleFileOrder = true
    }
}
