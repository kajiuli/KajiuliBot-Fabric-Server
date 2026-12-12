plugins {
    java
    kotlin("jvm")
    id("fabric-loom") version "1.20.2"
    id("com.gradleup.shadow")
}

repositories {
    maven("https://maven.fabricmc.net/")
    maven("https://maven.aliyun.com/repository/public")
    mavenCentral()
}

val minecraftVersion = "1.21.8"
val loaderVersion = "0.20.1"
val yarnVersion = "1.21.8+build.1"
val fabricApiVersion = "0.136.1+1.21.8"

dependencies {
    minecraft("com.mojang:minecraft:$minecraftVersion")
    mappings("net.fabricmc:yarn:$yarnVersion:v2")
    modImplementation("net.fabricmc:fabric-loader:$loaderVersion")
    modImplementation("net.fabricmc.fabric-api:fabric-api:$fabricApiVersion")

    implementation(project(":server-AdapterCommon"))
    include(project(":server-AdapterCommon")) { isTransitive = false }
    implementation(kotlin("stdlib"))
}

java {
    toolchain { languageVersion.set(JavaLanguageVersion.of(21)) }
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}
kotlin.jvmToolchain(21)

loom {
    // 服务端 mod：不需要客户端跑测
    runs { }
    mixin { defaultRefmapName.set("kajiulibot.refmap.json") }
}

tasks.processResources {
    val pluginVersion = rootProject.version.toString()
    inputs.property("version", pluginVersion)
    filteringCharset = "UTF-8"
    filesMatching("fabric.mod.json") { expand("version" to pluginVersion) }
}

tasks.shadowJar {
    archiveClassifier.set("shadow")
    // Fabric 端已提供，不进包
    dependencies {
        exclude(dependency("net.fabricmc:.*"))
    }
}

tasks.remapJar {
    inputFile.set(tasks.shadowJar.flatMap { it.archiveFile })
    archiveFileName.set("KajiuliBot-Fabric-${project.version}.jar")
}

tasks.build { dependsOn(tasks.remapJar) }