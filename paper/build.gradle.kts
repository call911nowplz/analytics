plugins {
    id("com.gradleup.shadow")
}

dependencies {
    implementation(project(":common"))
    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    compileOnly("org.jetbrains:annotations:24.1.0")
}

tasks {
    processResources {
        val props = mapOf("version" to project.version)
        inputs.properties(props)
        filesMatching("plugin.yml") { expand(props) }
    }

    shadowJar {
        archiveClassifier.set("")
        archiveBaseName.set("Analytics-Paper")
        // Do NOT relocate org.sqlite: sqlite-jdbc's native library calls
        // FindClass("org/sqlite/core/NativeDB") from JNI, so the package name
        // must match what the .dll/.so/.dylib was compiled against.
        // Plugin classloaders are isolated on Paper, so leaving the original
        // package does not collide with anything.
        minimize {
            exclude(dependency("org.xerial:sqlite-jdbc:.*"))
        }
    }

    build {
        dependsOn(shadowJar)
    }
}
