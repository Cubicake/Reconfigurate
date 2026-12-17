plugins {
    id("java-library")
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/") {
        content { includeGroup("org.geysermc.configurate") }
    }
}

dependencies {
    compileOnly("org.spongepowered:configurate-core:4.2.0")
    compileOnly("org.geysermc.configurate:configurate-yaml:4.3.0") {
        isTransitive = false
    }
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}
