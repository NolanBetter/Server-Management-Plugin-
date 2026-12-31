plugins {
    java
}

group = "dev.nolanbetter"
val minecraft = providers.gradleProperty("minecraft").get()

repositories {
    maven("https://repo.papermc.io/repository/maven-public/")
    mavenCentral()
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.2.build.135-stable")
    compileOnly("io.netty:netty-transport:4.2.15.Final") // part of the server already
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
