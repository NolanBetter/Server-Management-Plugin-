plugins {
    java
}

group = "dev.nolanbetter"
val minecraft = providers.gradleProperty("minecraft").get()

repositories {
    maven("https://repo.papermc.io/repository/maven-public/")
    mavenCentral()
    maven("https://repo.opencollab.dev/main/")
}

dependencies {
    // The oldest version this runs on. Building against it keeps the jar working on that one and on newer ones.
    compileOnly("io.papermc.paper:paper-api:26.2.build.135-stable")
    compileOnly("io.netty:netty-transport:4.2.15.Final") // part of the server already
    compileOnly("org.apache.logging.log4j:log4j-core:2.26.0") // this too
    compileOnly("org.geysermc.floodgate:api:2.2.5-SNAPSHOT") { isTransitive = false }
    compileOnly("org.geysermc.cumulus:cumulus:1.1.2") { isTransitive = false }
    testImplementation("io.papermc.paper:paper-api:26.2.build.135-stable")
    testImplementation(platform("org.junit:junit-bom:5.13.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks {
    compileJava {
        options.encoding = "UTF-8"
        options.compilerArgs.add("-Xlint:deprecation")
    }
    processResources {
        val props = mapOf("version" to project.version, "minecraft" to minecraft)
        inputs.properties(props)
        filesMatching("plugin.yml") { expand(props) }
    }
    test {
        useJUnitPlatform()
    }
    jar {
        archiveFileName = "ServerManagement.jar"
    }
}
