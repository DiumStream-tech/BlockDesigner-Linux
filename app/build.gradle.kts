import org.gradle.api.tasks.bundling.Compression
import org.gradle.api.tasks.bundling.Tar

plugins {
    application
    alias(libs.plugins.javafx)
}

javafx {
    version = libs.versions.javafx.get()
    modules = listOf("javafx.controls")
}

dependencies {
    implementation(project(":render"))
    implementation(project(":worldgen"))
    implementation(project(":plugin-api"))
    implementation(libs.jna.platform)
    implementation(libs.atlantafx)
    implementation(libs.ikonli.javafx)
    implementation(libs.ikonli.feather)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj)
    testRuntimeOnly(libs.junit.launcher)
}

val packageVersion = project.version.toString().removeSuffix("-SNAPSHOT")

val versionResource = tasks.register("versionResource") {
    val out = layout.buildDirectory.dir("generated/version")
    inputs.property("version", packageVersion)
    outputs.dir(out)
    doLast {
        val f = out.get().file("io/blockdesigner/app/version.properties").asFile
        f.parentFile.mkdirs()
        f.writeText("version=$packageVersion\n")
    }
}
sourceSets.main { resources.srcDir(versionResource) }

application {
    mainClass = "io.blockdesigner.app.Main"
    applicationDefaultJvmArgs = listOf(
        "--enable-native-access=javafx.graphics,ALL-UNNAMED",
        "--sun-misc-unsafe-memory-access=allow",
        "-Dprism.forceGPU=true",
        // Avoid posix_spawn permission failures when launching system helpers (for example tar) on some Linux setups.
        "-Djdk.lang.Process.launchMechanism=FORK",
    )
}

val jdkBin = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(26) }
    .map { it.metadata.installationPath.dir("bin") }
val jpackage = jdkBin.map { it.file("jpackage").asFile.absolutePath }
val distDir = rootProject.layout.projectDirectory.dir("dist")
val linuxIcon = rootProject.file("packaging/icon-1024.png")
val runtimeModules = listOf(
    "java.base", "java.desktop", "java.logging", "java.management", "java.naming", "java.net.http", "java.prefs",
    "java.scripting", "java.sql", "java.xml", "java.xml.crypto", "jdk.unsupported", "jdk.unsupported.desktop",
    "jdk.zipfs", "jdk.crypto.ec", "jdk.charsets", "jdk.localedata", "jdk.accessibility",
).joinToString(",")
val linuxArch = System.getProperty("os.arch").lowercase().let {
    when (it) {
        "aarch64", "arm64" -> "arm64"
        "x86_64", "amd64" -> "x64"
        else -> throw GradleException("Unsupported Linux architecture: ${System.getProperty("os.arch")}")
    }
}

fun linuxJpackageArgs(type: String, destination: String): List<String> {
    val lib = layout.buildDirectory.dir("install/app/lib").get().asFile.absolutePath
    val opts = listOf(
        "--enable-native-access=ALL-UNNAMED",
        "--sun-misc-unsafe-memory-access=allow",
        "-Dprism.forceGPU=true",
        // Use fork/exec instead of posix_spawn for ProcessBuilder helpers on affected Linux systems.
        "-Djdk.lang.Process.launchMechanism=FORK",
    )
    return listOf(
        jpackage.get(), "--type", type, "--dest", destination,
        "--name", "BlockDesigner", "--app-version", packageVersion, "--vendor", "DiumStream Linux Fork",
        "--description", "Unofficial Linux port of BlockDesigner",
        "--input", lib, "--main-jar", "app-${project.version}.jar", "--main-class", "io.blockdesigner.app.Main",
        "--icon", linuxIcon.absolutePath, "--add-modules", runtimeModules,
        "--jlink-options", "--strip-debug --no-header-files --no-man-pages",
    ) + opts.flatMap { listOf("--java-options", it) }
}

// Linux distributions only: portable app image, .tar.gz archive and Debian package.
val linuxAppImage = tasks.register<Exec>("linuxAppImage") {
    group = "distribution"
    description = "Builds a self-contained Linux app image in dist/BlockDesigner."
    dependsOn(tasks.named("installDist"))
    workingDir = rootProject.projectDir
    doFirst {
        if (!System.getProperty("os.name").lowercase().contains("linux"))
            throw GradleException("The Linux app image must be built on Linux.")
        distDir.asFile.mkdirs()
        delete(distDir.dir("BlockDesigner"))
    }
    commandLine(linuxJpackageArgs("app-image", distDir.asFile.absolutePath))
}

tasks.register<Tar>("linuxPortable") {
    group = "distribution"
    description = "Builds a portable Linux tar.gz containing the app image and bundled Java runtime."
    dependsOn(linuxAppImage)
    compression = Compression.GZIP
    archiveExtension = "tar.gz"
    archiveFileName = "BlockDesigner-$packageVersion-linux-$linuxArch.tar.gz"
    destinationDirectory = distDir
    from(distDir.dir("BlockDesigner")) { into("BlockDesigner") }
}

tasks.register<Exec>("linuxDeb") {
    group = "distribution"
    description = "Builds a Debian package with an application-menu shortcut (requires dpkg-deb)."
    dependsOn(tasks.named("installDist"))
    workingDir = rootProject.projectDir
    doFirst {
        if (!System.getProperty("os.name").lowercase().contains("linux"))
            throw GradleException("The Debian package must be built on Linux.")
        distDir.asFile.mkdirs()
    }
    commandLine(linuxJpackageArgs("deb", distDir.asFile.absolutePath) + listOf(
        "--file-associations", rootProject.file("packaging/linux/bdproj.properties").absolutePath,
        "--linux-package-name", "blockdesigner", "--linux-shortcut",
        "--linux-menu-group", "Utility", "--linux-app-category", "Graphics"
    ))
}

// PluginManagerTest loads the example plugins inside the test suite.
tasks.named<Test>("test") {
    dependsOn(":examples:hello-plugin:jar", ":examples:palette-tools:jar")
    systemProperty("blockdesigner.examplePluginDir", rootProject.file("examples/hello-plugin/build/libs").absolutePath)
    systemProperty("blockdesigner.paletteToolsDir", rootProject.file("examples/palette-tools/build/libs").absolutePath)
}
