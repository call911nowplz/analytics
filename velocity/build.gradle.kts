plugins {
    id("com.gradleup.shadow")
}

dependencies {
    implementation(project(":common"))
    compileOnly("com.velocitypowered:velocity-api:3.4.0-SNAPSHOT")
    annotationProcessor("com.velocitypowered:velocity-api:3.4.0-SNAPSHOT")
    compileOnly("org.jetbrains:annotations:24.1.0")
}

tasks {
    shadowJar {
        archiveClassifier.set("")
        archiveBaseName.set("Analytics-Velocity")
        // Do NOT relocate org.sqlite: sqlite-jdbc's native library calls
        // FindClass("org/sqlite/core/NativeDB") from JNI, so the package name
        // must match what the .dll/.so/.dylib was compiled against.
        // Velocity isolates plugin classloaders, so leaving the original
        // package does not collide with anything.
        minimize {
            exclude(dependency("org.xerial:sqlite-jdbc:.*"))
        }
    }

    build {
        dependsOn(shadowJar)
    }
}
