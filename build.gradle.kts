subprojects {
    apply(plugin = "java-library")

    group = "io.blockdesigner"
    version = "0.4.28"

    repositories {
        mavenCentral()
    }

    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion = JavaLanguageVersion.of(26)
    }

    tasks.withType<JavaCompile>().configureEach {
        options.release = 25
        options.encoding = "UTF-8"
        options.compilerArgs.addAll(listOf("-Xlint:all,-serial,-processing,-classfile", "-parameters"))
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        // The UI tests load the full Minecraft assets; the default 512 MB is too tight for editing a real build.
        maxHeapSize = "2g"
        jvmArgs("--enable-native-access=ALL-UNNAMED", "--sun-misc-unsafe-memory-access=allow")
        testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    }
}

// Dev Run: builds and runs the working tree.
tasks.register("runDev") {
    group = "application"
    description = "Builds and runs the app from the working tree."
    dependsOn(":app:run")
}

// Main Run: exports the code committed on main to build/main-run and runs the app from that copy.
val exportMain = tasks.register("exportMain") {
    group = "application"
    description = "Exports the code committed on main to build/main-run."
    val out = layout.buildDirectory.dir("main-run").get().asFile
    doLast {
        delete(out)
        out.mkdirs()
        val archive = layout.buildDirectory.file("main-run.tar").get().asFile
        val git = ProcessBuilder("git", "archive", "--format=tar", "main")
            .directory(rootProject.projectDir).redirectOutput(archive).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        if (git.waitFor() != 0) throw GradleException("git archive main failed.")
        val tar = ProcessBuilder("tar", "-xf", archive.absolutePath, "-C", out.absolutePath)
            .redirectError(ProcessBuilder.Redirect.INHERIT).start()
        if (tar.waitFor() != 0) throw GradleException("Extracting main-run.tar failed.")
        archive.delete()
    }
}

tasks.register<Exec>("runMain") {
    group = "application"
    description = "Builds and runs the code committed on main (exported to build/main-run)."
    dependsOn(exportMain)
    workingDir = layout.buildDirectory.dir("main-run").get().asFile
    commandLine("./gradlew", ":app:run", "--console=plain")
    standardInput = System.`in`
}
