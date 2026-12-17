val arch = System.getProperty("os.arch").lowercase()
val lwjglNatives = when {
    arch.contains("aarch64") || arch.contains("arm64") -> "natives-linux-arm64"
    arch.contains("x86_64") || arch.contains("amd64") -> "natives-linux"
    else -> throw GradleException("Unsupported Linux architecture: ${System.getProperty("os.arch")}")
}

dependencies {
    api(project(":assets"))
    api(platform(libs.lwjgl.bom))
    api(libs.lwjgl)
    api(libs.lwjgl.glfw)
    api(libs.lwjgl.opengl)
    api(libs.joml)
    runtimeOnly(variantOf(libs.lwjgl) { classifier(lwjglNatives) })
    runtimeOnly(variantOf(libs.lwjgl.glfw) { classifier(lwjglNatives) })
    runtimeOnly(variantOf(libs.lwjgl.opengl) { classifier(lwjglNatives) })

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj)
    testRuntimeOnly(libs.junit.launcher)
}
