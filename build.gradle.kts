plugins {
    id("java-library")
}

val patchedConfigurateYamlJar = rootProject.file("libraries/configurate-yaml/yaml-4.3.0-SNAPSHOT-cubi.jar")

repositories {
    mavenCentral()
}

dependencies {
    compileOnly("org.spongepowered:configurate-core:4.2.0")
    compileOnly(files(patchedConfigurateYamlJar))
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}
