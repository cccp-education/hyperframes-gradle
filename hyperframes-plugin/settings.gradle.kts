@file:Suppress("UnstableApiUsage")

pluginManagement {
    repositories {
        mavenLocal()
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention").version("1.0.0")
    // CNV-20.6 / CNV-21-5 / CNV-25 — channel, repositories, workspace catalogue
    // `ws`, JitPack shim and centralized nmcp Central Portal settings are
    // supplied by the shared settings plugin (data below).
    id("education.cccp.build.workspace") version "0.0.61"
}

workspaceConventions {
    catalogVersion = "0.0.279"
    jitpackCatalogVersion = "0.0.136"
    jitpackConventionsVersion = "0.0.19"
    projectName = "hyperframes-plugin"
}
