pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/")
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        maven("https://maven.aliyun.com/repository/public")
        gradlePluginPortal()
        mavenCentral()
    }
    plugins {
        kotlin("plugin.lombok") version "2.4.21"
    }
}

include(":common-Bot")
project(":common-Bot").projectDir = file("common/Bot")

include(":server-AdapterCommon")
project(":server-AdapterCommon").projectDir = file("server/AdapterCommon")

include(":server-Fabric")
project(":server-Fabric").projectDir = file("server/Fabric")

rootProject.name = "KajiuliBot-Fabric-Server"
