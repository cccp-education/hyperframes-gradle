pluginManagement {
    // The plugin is built from this repository (no published version needed).
    includeBuild("../hyperframes-plugin")
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}
rootProject.name = "hyperframes-demo-gradle"
